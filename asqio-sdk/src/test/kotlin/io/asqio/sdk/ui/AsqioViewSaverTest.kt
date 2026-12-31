package io.asqio.sdk.ui

import androidx.compose.runtime.saveable.SaverScope
import io.asqio.sdk.model.Message
import io.asqio.sdk.model.SenderType
import io.asqio.sdk.model.Ticket
import io.asqio.sdk.model.Topic
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class AsqioViewSaverTest {

    private val now = Instant.parse("2026-01-01T00:00:00Z")
    private val ticket = Ticket(
        id = "t1",
        title = "件名",
        topic = Topic("topic-1", "使い方"),
        context = mapOf("source" to "settings"),
        unread = true,
        createdAt = now,
        updatedAt = now,
    )

    @Test
    fun `restores the open view without its messages`() {
        val message = Message("m1", SenderType.USER, "user-1", "本文", now)

        assertEquals(AsqioView.List, restored(AsqioView.List))
        assertEquals(AsqioView.NewTicket, restored(AsqioView.NewTicket))
        assertEquals(AsqioView.Detail(ticket), restored(AsqioView.Detail(ticket.copy(messages = listOf(message)))))
    }

    private fun restored(view: AsqioView): AsqioView? =
        with(AsqioViewSaver) { SaverScope { true }.save(view) }?.let(AsqioViewSaver::restore)
}
