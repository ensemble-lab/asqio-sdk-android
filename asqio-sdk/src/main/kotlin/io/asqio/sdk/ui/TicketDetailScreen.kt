package io.asqio.sdk.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.asqio.sdk.model.Attachment
import io.asqio.sdk.model.Ticket
import io.asqio.sdk.service.MessageService
import io.asqio.sdk.service.TicketService
import io.asqio.sdk.ui.components.AttachmentGrid
import io.asqio.sdk.ui.components.AttachmentViewer
import io.asqio.sdk.ui.components.ImageDraftErrorDialog
import io.asqio.sdk.ui.components.ImageDraftStrip
import io.asqio.sdk.ui.components.MessageBubble
import io.asqio.sdk.ui.components.MessageInputRow
import io.asqio.sdk.ui.components.rememberImagePicker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TicketDetailScreen(
    ticket: Ticket,
    ticketService: TicketService,
    messageService: MessageService,
    onMarkedAsRead: (String) -> Unit,
    onBack: () -> Unit,
    allowsImageAttachments: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel: TicketDetailViewModel = viewModel(
        key = "TicketDetail-${ticket.id}",
        factory = TicketDetailViewModel.Factory(ticket, ticketService, messageService, onMarkedAsRead),
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    var viewedAttachment by remember { mutableStateOf<Attachment?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.size - 1)
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = state.ticket.title ?: "お問い合わせ") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    state.isLoading && state.messages.isEmpty() -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
                    ) {
                        if (state.hasMore) {
                            item {
                                TextButton(
                                    onClick = { viewModel.loadMore() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                ) {
                                    Text("以前のメッセージを読み込む")
                                }
                            }
                        }
                        items(state.messages, key = { it.id }) { message ->
                            MessageBubble(message = message) { alignment ->
                                if (message.attachments.isNotEmpty()) {
                                    AttachmentGrid(
                                        attachments = message.attachments,
                                        horizontalAlignment = alignment,
                                        load = viewModel::imageData,
                                        onSelect = { viewedAttachment = it },
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider()
            ReplyInput(viewModel, state, allowsImageAttachments)
        }
    }

    viewedAttachment?.let { attachment ->
        AttachmentViewer(
            attachment = attachment,
            load = viewModel::imageData,
            onClose = { viewedAttachment = null },
        )
    }

    state.error?.let { error ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissError() },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissError() }) { Text("OK") }
            },
            title = { Text("エラー") },
            text = { Text(error.displayMessage) },
        )
    }
}

/** 返信欄。 [allowsImageAttachments] が true なら、画像を付けるボタンと選んだ画像も出す */
@Composable
private fun ReplyInput(
    viewModel: TicketDetailViewModel,
    state: TicketDetailUiState,
    allowsImageAttachments: Boolean,
) {
    val draft by viewModel.imageDraft.state.collectAsStateWithLifecycle()

    Column(modifier = Modifier.padding(8.dp)) {
        if (!draft.isEmpty) {
            ImageDraftStrip(draft, viewModel.imageDraft, enabled = !state.isSending)
        }
        MessageInputRow(
            text = state.draftText,
            onTextChange = viewModel::updateDraftText,
            onSend = viewModel::sendMessage,
            isSending = state.isSending,
            canSend = state.canSend && !draft.isLoading,
            leading = {
                if (allowsImageAttachments) {
                    val pickImages = rememberImagePicker(viewModel.imageDraft, draft.remainingCount)
                    IconButton(
                        onClick = pickImages,
                        enabled = draft.canAdd && !state.isSending,
                        // 入力欄が 1 行のときに、高さの中央にそろえる
                        modifier = Modifier.padding(bottom = 4.dp),
                    ) {
                        Icon(Icons.Outlined.Image, contentDescription = "画像を追加")
                    }
                }
            },
        )
    }
    ImageDraftErrorDialog(draft, viewModel.imageDraft)
}
