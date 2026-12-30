package io.asqio.sdk.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import io.asqio.sdk.model.DeviceInfo
import io.asqio.sdk.model.Ticket
import io.asqio.sdk.network.asqioJson
import io.asqio.sdk.service.MessageService
import io.asqio.sdk.service.TicketService

internal sealed class AsqioView {
    data object List : AsqioView()
    data class Detail(val ticket: Ticket) : AsqioView()
    data object NewTicket : AsqioView()
}

/**
 * 内部実装。 外部からは [io.asqio.sdk.AsqioSupport.AsqioSupportScreen] を呼ぶことを想定。
 *
 * スレッド一覧 / 詳細 / 新規作成の 3 ビューを単一の Composable 内で切替えます。
 */
@Composable
internal fun AsqioSupportInternalScreen(
    ticketService: TicketService,
    messageService: MessageService,
    deviceInfo: DeviceInfo,
    context: Map<String, String>?,
    allowsImageAttachments: Boolean,
    modifier: Modifier = Modifier,
) {
    // 読み込んだ添付画像は、サポートの画面を閉じたら手放す
    DisposableEffect(messageService) {
        onDispose { messageService.attachmentLoader.clear() }
    }

    var view by rememberSaveable(stateSaver = AsqioViewSaver) {
        mutableStateOf<AsqioView>(AsqioView.List)
    }

    // リスト VM をこのレベルで保持することで、Detail / NewTicket の操作結果
    // （新規作成 / 既読化）を一覧へ即時反映する。
    val listViewModel: TicketListViewModel = viewModel(
        factory = TicketListViewModel.Factory(ticketService),
    )

    when (val current = view) {
        AsqioView.List -> TicketListScreen(
            viewModel = listViewModel,
            onTicketSelected = { view = AsqioView.Detail(it) },
            onNewTicket = { view = AsqioView.NewTicket },
            modifier = modifier.fillMaxSize(),
        )

        is AsqioView.Detail -> TicketDetailScreen(
            ticket = current.ticket,
            ticketService = ticketService,
            messageService = messageService,
            onMarkedAsRead = { ticketId -> listViewModel.markAsReadLocally(ticketId) },
            onBack = { view = AsqioView.List },
            allowsImageAttachments = allowsImageAttachments,
            modifier = modifier.fillMaxSize(),
        )

        AsqioView.NewTicket -> NewTicketScreen(
            ticketService = ticketService,
            deviceInfo = deviceInfo,
            context = context,
            onCreated = { listViewModel.prependTicket(it) },
            onNavigateToTicket = { view = AsqioView.Detail(it) },
            onBack = { view = AsqioView.List },
            allowsImageAttachments = allowsImageAttachments,
            modifier = modifier.fillMaxSize(),
        )
    }
}

/**
 * 開いている画面を、Activity が作り直されても保つ。
 *
 * 写真を選んでいるあいだに作り直されることがあり、一覧に戻してしまうと、選んだ画像を受け取れない。
 */
internal val AsqioViewSaver: Saver<AsqioView, String> = Saver(
    save = { view ->
        when (view) {
            AsqioView.List -> "list"
            AsqioView.NewTicket -> "new"
            // メッセージは開いたときに読み直す。保存できる大きさには限りがあるので、含めない
            is AsqioView.Detail -> asqioJson.encodeToString(Ticket.serializer(), view.ticket.copy(messages = null))
        }
    },
    restore = { saved ->
        when (saved) {
            "list" -> AsqioView.List
            "new" -> AsqioView.NewTicket
            else -> AsqioView.Detail(asqioJson.decodeFromString(Ticket.serializer(), saved))
        }
    },
)
