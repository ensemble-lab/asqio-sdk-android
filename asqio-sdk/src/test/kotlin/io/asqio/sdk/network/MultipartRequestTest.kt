package io.asqio.sdk.network

import io.asqio.sdk.service.MessageService
import io.asqio.sdk.service.TicketService
import io.asqio.sdk.support.TICKET_JSON
import io.asqio.sdk.support.apiClient
import io.asqio.sdk.support.deviceInfo
import io.asqio.sdk.support.jsonResponse
import io.asqio.sdk.support.messageJson
import io.asqio.sdk.support.outgoingImage
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartReader
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MultipartRequestTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `a reply with images is sent as multipart form data`() = runTest {
        server.enqueue(jsonResponse(messageJson("m1")))

        MessageService(server.apiClient())
            .postMessage("t1", "こんにちは", listOf(outgoingImage("one"), outgoingImage("two")))

        val request = server.takeRequest()
        assertEquals("/api/v1/tickets/t1/messages", request.path)
        assertEquals("Bearer test-jwt", request.getHeader("Authorization"))
        assertEquals(
            listOf(
                Part("form-data; name=\"message[body]\"", null, "こんにちは"),
                Part("form-data; name=\"message[attachments][]\"; filename=\"image-1.jpg\"", "image/jpeg", "one"),
                Part("form-data; name=\"message[attachments][]\"; filename=\"image-2.jpg\"", "image/jpeg", "two"),
            ),
            request.parts(),
        )
    }

    @Test
    fun `a new ticket with images sends the context as one JSON string`() = runTest {
        server.enqueue(jsonResponse(TICKET_JSON, code = 201))
        val context = mapOf("source" to "settings", "a[b] \"c\"" to "日本語")

        TicketService(server.apiClient())
            .createTicket("本文", "件名", "topic-1", context, deviceInfo, listOf(outgoingImage("one")))

        val values = server.takeRequest().parts().associate { it.name to it.body }
        assertEquals("本文", values["message[body]"])
        assertEquals("件名", values["title"])
        assertEquals("topic-1", values["topic_id"])
        assertEquals("android", values["platform"])
        assertEquals("one", values["message[attachments][]"])
        assertEquals(
            Json.parseToJsonElement("""{"source":"settings","a[b] \"c\"":"日本語"}"""),
            Json.parseToJsonElement(values.getValue("context")),
        )
        assertTrue("message" !in values)
    }

    @Test
    fun `requests without images stay JSON`() = runTest {
        server.enqueue(jsonResponse(messageJson("m1")))
        server.enqueue(jsonResponse(TICKET_JSON, code = 201))

        MessageService(server.apiClient()).postMessage("t1", "本文")
        TicketService(server.apiClient()).createTicket(message = "本文", deviceInfo = deviceInfo)

        val reply = server.takeRequest()
        assertEquals("application/json; charset=utf-8", reply.getHeader("Content-Type"))
        assertEquals("""{"message":{"body":"本文"}}""", reply.body.readUtf8())

        val ticket = server.takeRequest()
        assertEquals("application/json; charset=utf-8", ticket.getHeader("Content-Type"))
        // 画像の添付に対応していないサーバーも受け取れるよう、 message は文字列のまま送る
        val body = Json.parseToJsonElement(ticket.body.readUtf8()).jsonObject
        assertEquals("\"本文\"", body["message"].toString())
    }

    private data class Part(val disposition: String?, val contentType: String?, val body: String) {
        val name: String? get() = disposition?.substringAfter("name=\"")?.substringBefore("\"")
    }

    private fun RecordedRequest.parts(): List<Part> {
        val contentType = getHeader("Content-Type").orEmpty().toMediaType()
        assertEquals("multipart/form-data", "${contentType.type}/${contentType.subtype}")
        return MultipartReader(body, contentType.parameter("boundary").orEmpty()).use { reader ->
            generateSequence { reader.nextPart() }
                .map { Part(it.headers["Content-Disposition"], it.headers["Content-Type"], it.body.readUtf8()) }
                .toList()
        }
    }
}
