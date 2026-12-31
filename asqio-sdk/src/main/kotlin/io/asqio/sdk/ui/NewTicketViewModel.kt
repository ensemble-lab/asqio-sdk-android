package io.asqio.sdk.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.asqio.sdk.error.AsqioError
import io.asqio.sdk.image.ImageDraft
import io.asqio.sdk.image.ImageDraftHolder
import io.asqio.sdk.model.DeviceInfo
import io.asqio.sdk.model.Ticket
import io.asqio.sdk.model.Topic
import io.asqio.sdk.service.TicketService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class NewTicketUiState(
    val title: String = "",
    val message: String = "",
    val selectedTopicId: String? = null,
    val topics: List<Topic> = emptyList(),
    val isSubmitting: Boolean = false,
    val error: AsqioError? = null,
) {
    fun canSubmit(images: ImageDraft): Boolean = message.isNotBlank() && !isSubmitting && !images.isLoading
}

internal class NewTicketViewModel(
    private val ticketService: TicketService,
    private val deviceInfo: DeviceInfo,
    private val context: Map<String, String>?,
    private val onCreated: (Ticket) -> Unit,
) : ViewModel() {

    private val _state = MutableStateFlow(NewTicketUiState())
    val state: StateFlow<NewTicketUiState> = _state.asStateFlow()

    /** 作成できたことの知らせ。そのときに新規作成の画面が開いていなければ、捨てる */
    private val _created = MutableSharedFlow<Ticket>(extraBufferCapacity = 1)
    val created: SharedFlow<Ticket> = _created.asSharedFlow()

    val imageDraft = ImageDraftHolder(viewModelScope)

    init {
        loadTopics()
    }

    fun updateTitle(value: String) {
        _state.update { it.copy(title = value) }
    }

    fun updateMessage(value: String) {
        _state.update { it.copy(message = value) }
    }

    fun selectTopic(topicId: String?) {
        _state.update { it.copy(selectedTopicId = topicId) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    private fun loadTopics() {
        viewModelScope.launch {
            try {
                val topics = ticketService.listTopics()
                _state.update { it.copy(topics = topics) }
            } catch (_: AsqioError) {
                // トピック取得失敗時はトピック選択 UI を出さないだけで続行可能
            }
        }
    }

    /**
     * チケットを作成します。できたら [created] で知らせます。
     *
     * 送信中に画面を離れても、最後まで送ります。途中でやめると、サーバーには届いているのに
     * 送り直せてしまい、同じ問い合わせが二重にできるためです。
     */
    fun submit() {
        val current = _state.value
        val draft = imageDraft.state.value
        if (!current.canSubmit(draft)) return

        _state.update { it.copy(isSubmitting = true, error = null) }
        viewModelScope.launch {
            try {
                val ticket = ticketService.createTicket(
                    message = current.message.trim(),
                    title = current.title.trim().ifEmpty { null },
                    topicId = current.selectedTopicId,
                    context = context,
                    deviceInfo = deviceInfo,
                    images = draft.images.map { it.data },
                )
                // この ViewModel は次に新規作成の画面を開いたときも使われるので、送った内容を残さない
                _state.update { NewTicketUiState(topics = it.topics) }
                imageDraft.clear()
                onCreated(ticket)
                _created.tryEmit(ticket)
            } catch (e: AsqioError) {
                _state.update { it.copy(error = e, isSubmitting = false) }
            }
        }
    }

    class Factory(
        private val ticketService: TicketService,
        private val deviceInfo: DeviceInfo,
        private val context: Map<String, String>?,
        private val onCreated: (Ticket) -> Unit,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NewTicketViewModel(ticketService, deviceInfo, context, onCreated) as T
        }
    }
}
