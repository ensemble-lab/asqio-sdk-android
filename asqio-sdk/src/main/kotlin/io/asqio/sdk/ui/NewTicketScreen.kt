package io.asqio.sdk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.asqio.sdk.image.ImageDraft
import io.asqio.sdk.image.ImageDraftHolder
import io.asqio.sdk.image.OutgoingImage
import io.asqio.sdk.model.DeviceInfo
import io.asqio.sdk.model.Ticket
import io.asqio.sdk.service.TicketService
import io.asqio.sdk.ui.components.ImageDraftErrorDialog
import io.asqio.sdk.ui.components.ImageDraftStrip
import io.asqio.sdk.ui.components.rememberImagePicker
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewTicketScreen(
    ticketService: TicketService,
    deviceInfo: DeviceInfo,
    context: Map<String, String>?,
    onCreated: (Ticket) -> Unit,
    onBack: () -> Unit,
    allowsImageAttachments: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel: NewTicketViewModel = viewModel(
        factory = NewTicketViewModel.Factory(ticketService, deviceInfo, context),
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val draft by viewModel.imageDraft.state.collectAsStateWithLifecycle()
    val canSubmit = state.canSubmit && !draft.isLoading
    val coroutineScope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("新規お問い合わせ") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            coroutineScope.launch {
                                val ticket = viewModel.submit()
                                if (ticket != null) onCreated(ticket)
                            }
                        },
                        enabled = canSubmit,
                    ) {
                        Text("送信")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.topics.isNotEmpty()) {
                    TopicDropdown(
                        topics = state.topics.map { it.id to it.name },
                        selectedId = state.selectedTopicId,
                        onSelect = { viewModel.selectTopic(it) },
                        enabled = !state.isSubmitting,
                    )
                }

                OutlinedTextField(
                    value = state.title,
                    onValueChange = viewModel::updateTitle,
                    label = { Text("件名（任意）") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSubmitting,
                )

                OutlinedTextField(
                    value = state.message,
                    onValueChange = viewModel::updateMessage,
                    label = { Text("お問い合わせ内容") },
                    placeholder = { Text("できるだけ詳しくお書きください") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 6,
                    enabled = !state.isSubmitting,
                )

                if (allowsImageAttachments) {
                    ImageField(draft, viewModel.imageDraft, enabled = !state.isSubmitting)
                }

                Button(
                    onClick = {
                        coroutineScope.launch {
                            val ticket = viewModel.submit()
                            if (ticket != null) onCreated(ticket)
                        }
                    },
                    enabled = canSubmit,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (state.isSubmitting) "送信中..." else "送信")
                }
            }

            if (state.isSubmitting) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        }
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
    ImageDraftErrorDialog(draft, viewModel.imageDraft)
}

@Composable
private fun ImageField(draft: ImageDraft, holder: ImageDraftHolder, enabled: Boolean) {
    val pickImages = rememberImagePicker(holder, draft.remainingCount)
    Column {
        if (!draft.isEmpty) {
            ImageDraftStrip(draft, holder, enabled)
        }
        TextButton(onClick = pickImages, enabled = enabled && draft.canAdd) {
            Icon(Icons.Outlined.Image, contentDescription = null)
            Text("画像を追加", modifier = Modifier.padding(start = 8.dp))
        }
        Text(
            text = "スクリーンショットなどを ${OutgoingImage.MAX_COUNT} 枚まで送れます",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TopicDropdown(
    topics: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    enabled: Boolean,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // 先頭の「選択しない」は id が null
    val options = remember(topics) { listOf<Pair<String?, String>>(null to "選択しない") + topics }
    val selectedName = remember(selectedId, options) {
        (options.firstOrNull { it.first == selectedId } ?: options.first()).second
    }
    // メニューの幅を入力欄にそろえる (DropdownMenu は既定で中身の幅になる)
    val density = LocalDensity.current
    var menuWidth by remember { mutableStateOf(0.dp) }

    // ExposedDropdownMenuBox は experimental API で、material3 の版の間でバイナリ互換がない
    // (material3 1.4 で関数の置き場所が変わり、MenuAnchorType も改名されたため、1.3 に対して
    // 作った v0.1.0 は 1.4 のアプリで NoSuchMethodError になった)。この選択欄は安定版の
    // API だけで組む。
    Box(modifier = Modifier.onSizeChanged { menuWidth = with(density) { it.width.toDp() } }) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            label = { Text("トピック") },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                )
            },
            // 読み上げは上に重ねた面にまとめる
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {},
            enabled = enabled,
        )
        // 読み取り専用の入力欄はタップでフォーカスを取るだけなので、上に重ねた面で開閉を受ける
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(enabled = enabled, role = Role.DropdownList) { expanded = true }
                .semantics {
                    contentDescription = "トピック"
                    stateDescription = selectedName
                },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(menuWidth),
        ) {
            options.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        onSelect(id)
                        expanded = false
                    },
                )
            }
        }
    }
}
