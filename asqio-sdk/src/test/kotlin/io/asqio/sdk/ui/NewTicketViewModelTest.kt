package io.asqio.sdk.ui

import io.asqio.sdk.service.TicketService
import io.asqio.sdk.support.TICKET_JSON
import io.asqio.sdk.support.apiClient
import io.asqio.sdk.support.deviceInfo
import io.asqio.sdk.support.jsonResponse
import io.asqio.sdk.support.outgoingImage
import io.asqio.sdk.support.respond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class NewTicketViewModelTest {

    private lateinit var server: MockWebServer
    private lateinit var viewModel: NewTicketViewModel
    private val created = CopyOnWriteArrayList<String>()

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
    fun `starts empty again after a ticket is created`() = runBlocking {
        fillIn { jsonResponse(TICKET_JSON, code = 201) }

        assertEquals("t1", viewModel.submit()?.id)
        assertEquals(listOf("t1"), created)

        assertEquals(NewTicketUiState(topics = viewModel.state.value.topics), viewModel.state.value)
        assertEquals(1, viewModel.state.value.topics.size)
        assertTrue(viewModel.imageDraft.state.value.isEmpty)
    }

    @Test
    fun `finishes sending after leaving the screen`() = runBlocking {
        val canRespond = CountDownLatch(1)
        fillIn {
            canRespond.await(10, TimeUnit.SECONDS)
            jsonResponse(TICKET_JSON, code = 201)
        }

        val screen = launch(Dispatchers.Default) { viewModel.submit() }
        withTimeout(10_000) { viewModel.state.first { it.isSubmitting } }
        screen.cancelAndJoin()
        assertTrue(viewModel.state.value.isSubmitting)
        canRespond.countDown()

        withTimeout(10_000) { viewModel.state.first { !it.isSubmitting } }
        assertEquals("", viewModel.state.value.message)
        withTimeout(10_000) { while (created.isEmpty()) delay(10) }
        assertEquals(listOf("t1"), created)
    }

    @Test
    fun `keeps the text and images when sending fails`() = runBlocking {
        fillIn { MockResponse().setResponseCode(503) }

        assertNull(viewModel.submit())

        assertTrue(viewModel.state.value.canSubmit(viewModel.imageDraft.state.value))
        assertEquals("本文", viewModel.state.value.message)
        assertEquals(1, viewModel.imageDraft.state.value.images.size)
        assertEquals(emptyList<String>(), created)
    }

    private suspend fun fillIn(onCreate: () -> MockResponse) {
        server.respond { request ->
            if (request.method == "GET") jsonResponse("""{"topics":[{"id":"topic-1","name":"使い方"}]}""") else onCreate()
        }
        viewModel = NewTicketViewModel(TicketService(server.apiClient()), deviceInfo, context = null) { created += it.id }
        withTimeout(10_000) { viewModel.state.first { it.topics.isNotEmpty() } }
        viewModel.updateTitle("件名")
        viewModel.updateMessage("本文")
        viewModel.imageDraft.add(listOf("one")) { outgoingImage(it) }
    }
}
