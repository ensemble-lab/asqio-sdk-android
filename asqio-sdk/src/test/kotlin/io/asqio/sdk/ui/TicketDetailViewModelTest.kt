package io.asqio.sdk.ui

import io.asqio.sdk.model.Ticket
import io.asqio.sdk.service.MessageService
import io.asqio.sdk.service.TicketService
import io.asqio.sdk.support.TICKET_JSON
import io.asqio.sdk.support.apiClient
import io.asqio.sdk.support.attachmentJson
import io.asqio.sdk.support.jsonResponse
import io.asqio.sdk.support.messageJson
import io.asqio.sdk.support.outgoingImage
import io.asqio.sdk.support.respond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.Instant
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class TicketDetailViewModelTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun `keeps the text and images when sending fails, and clears them once sent`() = runTest {
        var accepts = false
        server.respond { request ->
            when {
                request.method == "GET" -> page()
                request.path!!.endsWith("/read") -> MockResponse().setResponseCode(204)
                accepts -> jsonResponse(messageJson("m1", attachmentJson("a1", server.url("/none").toString())))
                else -> jsonResponse("""{"error":"Attachments are not enabled","code":"ATTACHMENTS_DISABLED"}""", 403)
            }
        }
        val viewModel = loadedViewModel()
        viewModel.updateDraftText("本文 ")
        viewModel.imageDraft.add(listOf("one")) { outgoingImage(it) }

        viewModel.sendMessage()
        val failed = viewModel.state.first { it.error != null }
        assertEquals("現在、画像は送信できません。画像を外して送信してください", failed.error?.displayMessage)
        assertEquals("本文 ", viewModel.draftText.value)
        assertTrue(failed.canSend(viewModel.draftText.value, viewModel.imageDraft.state.value))
        assertEquals(1, viewModel.imageDraft.state.value.images.size)

        accepts = true
        viewModel.sendMessage()
        val sent = viewModel.state.first { it.messages.isNotEmpty() && !it.isSending }
        assertEquals("", viewModel.draftText.value)
        assertTrue(viewModel.imageDraft.state.value.isEmpty)
        assertNull(sent.error)

        // 送ったばかりの画像は、ダウンロードしない (/none は 404 ではなく、ここまで来たら上の 403 になる)
        assertEquals("one", viewModel.imageData(sent.messages.single().attachments.single()).decodeToString())
    }

    @Test
    fun `refreshes expired URLs once for all images`() = runTest {
        val refreshes = AtomicInteger()
        server.respond { request ->
            val path = request.path!!
            when {
                path.endsWith("/read") -> MockResponse().setResponseCode(204)
                path.startsWith("/old") -> MockResponse().setResponseCode(403)
                path.startsWith("/new") -> MockResponse().setBody(path)
                path.contains("/messages?") -> page(message("m2", "old"), message("m1", "old"))
                else -> {
                    refreshes.incrementAndGet()
                    // 画面を開いたあとに、新しいメッセージ m3 が届いている
                    val messages = listOf(message("m1", "new"), message("m2", "new"), message("m3", "new"))
                    jsonResponse(TICKET_JSON.dropLast(1) + ""","messages":$messages}""")
                }
            }
        }
        val viewModel = loadedViewModel()
        val messages = viewModel.state.value.messages
        assertEquals(listOf("m1", "m2"), messages.map { it.id })

        val images = messages.flatMap { it.attachments }.map { async(Dispatchers.IO) { viewModel.imageData(it) } }.awaitAll()

        assertEquals(listOf("/new/m1", "/new/m2"), images.map { it.decodeToString() })
        assertEquals(1, refreshes.get())
        // 取り直すのは添付だけで、一覧には足さない
        assertEquals(listOf("m1", "m2"), viewModel.state.value.messages.map { it.id })
    }

    private fun message(id: String, age: String) =
        messageJson(id, attachmentJson("attachment-$id", server.url("/$age/$id").toString()))

    private fun page(vararg messages: String) = jsonResponse(
        """
        {"messages":[${messages.joinToString(",")}],
         "meta":{"current_page":1,"total_pages":1,"total_count":${messages.size},"per_page":50}}
        """.trimIndent(),
    )

    private suspend fun loadedViewModel(): TicketDetailViewModel {
        val client = server.apiClient()
        val now = Instant.parse("2026-01-01T00:00:00Z")
        val ticket = Ticket(id = "t1", unread = false, createdAt = now, updatedAt = now)
        return TicketDetailViewModel(ticket, TicketService(client), MessageService(client), onMarkedAsRead = {})
            .also { viewModel -> viewModel.state.first { !it.isLoading } }
    }

    /** 本物の HTTP を待つので、仮想の時間は使わない */
    private fun runTest(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = runBlocking {
        withTimeout(10_000) { block() }
    }
}
