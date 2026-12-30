package io.asqio.sdk.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.asqio.sdk.error.AsqioError
import io.asqio.sdk.image.AttachmentLoader
import io.asqio.sdk.image.ImageDraftHolder
import io.asqio.sdk.model.Attachment
import io.asqio.sdk.model.Message
import io.asqio.sdk.model.Ticket
import io.asqio.sdk.service.MessageService
import io.asqio.sdk.service.TicketService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class TicketDetailUiState(
    val ticket: Ticket,
    val messages: List<Message> = emptyList(),
    val draftText: String = "",
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSending: Boolean = false,
    val hasMore: Boolean = false,
    val error: AsqioError? = null,
) {
    val canSend: Boolean get() = draftText.isNotBlank() && !isSending
}

internal class TicketDetailViewModel(
    private val ticket: Ticket,
    private val ticketService: TicketService,
    private val messageService: MessageService,
    private val onMarkedAsRead: (String) -> Unit,
) : ViewModel() {

    private val _state = MutableStateFlow(
        TicketDetailUiState(
            ticket = ticket,
            messages = ticket.messages.orEmpty(),
        )
    )
    val state: StateFlow<TicketDetailUiState> = _state.asStateFlow()

    val imageDraft = ImageDraftHolder(viewModelScope)

    private val attachmentLoader = messageService.attachmentLoader
    private val refreshLock = Mutex()
    private var currentPage = 1
    private val perPage = 50

    init {
        loadMessages()
        markAsRead()
    }

    fun loadMessages() {
        if (_state.value.isLoading) return
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val result = messageService.listMessages(ticket.id, page = 1, perPage = perPage)
                currentPage = 1
                _state.update {
                    it.copy(
                        messages = result.messages.reversed(),
                        hasMore = result.meta.currentPage < result.meta.totalPages,
                        isLoading = false,
                    )
                }
            } catch (e: AsqioError) {
                _state.update { it.copy(error = e, isLoading = false) }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (current.isLoadingMore || !current.hasMore) return
        _state.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            try {
                val nextPage = currentPage + 1
                val result = messageService.listMessages(ticket.id, page = nextPage, perPage = perPage)
                currentPage = nextPage
                _state.update {
                    it.copy(
                        messages = result.messages.reversed() + it.messages,
                        hasMore = result.meta.currentPage < result.meta.totalPages,
                        isLoadingMore = false,
                    )
                }
            } catch (_: AsqioError) {
                _state.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    fun updateDraftText(value: String) {
        _state.update { it.copy(draftText = value) }
    }

    /** 書いた文と選んだ画像を送ります。送れるまで消さず、失敗したらそのまま送り直せるようにします */
    fun sendMessage() {
        val current = _state.value
        if (!current.canSend || imageDraft.state.value.isLoading) return
        val images = imageDraft.state.value.images
        _state.update { it.copy(isSending = true, error = null) }
        viewModelScope.launch {
            try {
                val message = messageService.postMessage(ticket.id, current.draftText.trim(), images)
                // 送ったばかりの画像を、ダウンロードし直さない
                if (message.attachments.size == images.size) {
                    message.attachments.zip(images) { attachment, image ->
                        attachmentLoader.store(attachment.id, image.data)
                    }
                }
                _state.update {
                    it.copy(messages = it.messages + message, draftText = "", isSending = false)
                }
                imageDraft.clear()
            } catch (e: AsqioError) {
                _state.update { it.copy(error = e, isSending = false) }
            }
        }
    }

    /** 添付画像のデータを返します。URL の期限が切れていたら、メッセージを取り直して 1 回だけやり直します */
    suspend fun imageData(attachment: Attachment): ByteArray {
        val known = latest(attachment)
        return try {
            attachmentLoader.load(known)
        } catch (_: AttachmentLoader.UrlExpiredException) {
            // 画像がいくつも並んでいても、取り直すのは 1 回だけにする
            refreshLock.withLock {
                if (latest(attachment).url == known.url) refreshAttachments()
            }
            attachmentLoader.load(latest(attachment))
        }
    }

    private fun latest(attachment: Attachment): Attachment =
        _state.value.messages.firstNotNullOfOrNull { message ->
            message.attachments.firstOrNull { it.id == attachment.id }
        } ?: attachment

    /** 読み込み済みのメッセージの添付を、新しい URL のものに置き換えます */
    private suspend fun refreshAttachments() {
        // あとから届いたメッセージの分だけページがずれるので、いちばん古いメッセージが出てくるまで取り直す
        val oldestId = _state.value.messages.firstOrNull()?.id
        var page = 1
        do {
            val result = try {
                messageService.listMessages(ticket.id, page, perPage)
            } catch (_: AsqioError) {
                return
            }
            val refreshed = result.messages.associate { it.id to it.attachments }
            _state.update { state ->
                state.copy(messages = state.messages.map { it.copy(attachments = refreshed[it.id] ?: it.attachments) })
            }
            page += 1
        } while (page <= result.meta.totalPages && oldestId !in refreshed)
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    private fun markAsRead() {
        viewModelScope.launch {
            try {
                ticketService.markAsRead(ticket.id)
                onMarkedAsRead(ticket.id)
            } catch (_: AsqioError) {
                // 既読化エラーは UI で表面化させない
            }
        }
    }

    class Factory(
        private val ticket: Ticket,
        private val ticketService: TicketService,
        private val messageService: MessageService,
        private val onMarkedAsRead: (String) -> Unit,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TicketDetailViewModel(ticket, ticketService, messageService, onMarkedAsRead) as T
        }
    }
}
