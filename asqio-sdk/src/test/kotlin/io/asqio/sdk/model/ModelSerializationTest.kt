package io.asqio.sdk.model

import io.asqio.sdk.network.asqioJson
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelSerializationTest {

    @Test
    fun `Ticket decodes ISO8601 dates as Instant`() {
        val json = """
            {
              "id": "t-1",
              "title": "Hello",
              "topic": {"id":"top-1","name":"Billing"},
              "context": {"screen":"payment"},
              "unread": false,
              "created_at": "2026-01-01T12:00:00Z",
              "updated_at": "2026-01-02T12:00:00Z"
            }
        """.trimIndent()

        val ticket = asqioJson.decodeFromString(Ticket.serializer(), json)

        assertEquals("t-1", ticket.id)
        assertEquals("Hello", ticket.title)
        assertEquals("Billing", ticket.topic?.name)
        assertEquals("payment", ticket.context?.get("screen"))
        assertEquals(false, ticket.unread)
        assertEquals(Instant.parse("2026-01-01T12:00:00Z"), ticket.createdAt)
        assertEquals(Instant.parse("2026-01-02T12:00:00Z"), ticket.updatedAt)
    }

    @Test
    fun `Message decodes sender_type enum`() {
        val json = """
            {
              "id": "m-1",
              "sender_type": "operator",
              "sender_id": "op-1",
              "body": "返信です",
              "created_at": "2026-01-01T12:00:00Z"
            }
        """.trimIndent()

        val message = asqioJson.decodeFromString(Message.serializer(), json)

        assertEquals(SenderType.OPERATOR, message.senderType)
        assertEquals("op-1", message.senderId)
        assertEquals("返信です", message.body)
        // 画像の添付に対応していないサーバーは attachments を返さない
        assertEquals(emptyList<Attachment>(), message.attachments)
    }

    @Test
    fun `Message decodes attachments`() {
        val json = """
            {
              "id": "m-1",
              "sender_type": "user",
              "sender_id": "u-1",
              "body": "画像です",
              "created_at": "2026-01-01T12:00:00Z",
              "attachments": [
                {
                  "id": "a-1",
                  "url": "https://storage.example.com/a-1?signature=abc",
                  "expires_at": "2026-01-01T12:15:00Z",
                  "content_type": "image/jpeg",
                  "byte_size": 123456,
                  "filename": "image-1.jpg",
                  "width": 1080,
                  "height": 2400
                }
              ]
            }
        """.trimIndent()

        val attachment = asqioJson.decodeFromString(Message.serializer(), json).attachments.single()

        assertEquals(
            Attachment(
                id = "a-1",
                url = "https://storage.example.com/a-1?signature=abc",
                expiresAt = Instant.parse("2026-01-01T12:15:00Z"),
                contentType = "image/jpeg",
                byteSize = 123_456,
                filename = "image-1.jpg",
                width = 1080,
                height = 2400,
            ),
            attachment,
        )
    }

    @Test
    fun `optional fields default to null when absent`() {
        val json = """
            {
              "id": "t-2",
              "unread": true,
              "created_at": "2026-01-01T00:00:00Z",
              "updated_at": "2026-01-01T00:00:00Z"
            }
        """.trimIndent()

        val ticket = asqioJson.decodeFromString(Ticket.serializer(), json)

        assertNull(ticket.title)
        assertNull(ticket.topic)
        assertNull(ticket.context)
        assertNull(ticket.deviceInfo)
        assertNull(ticket.messages)
    }
}
