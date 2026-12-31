package io.asqio.sdk.ui

import io.asqio.sdk.model.Ticket
import io.asqio.sdk.service.TicketService
import io.asqio.sdk.support.TICKET_JSON
import io.asqio.sdk.support.apiClient
import io.asqio.sdk.support.jsonResponse
import io.asqio.sdk.support.respond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.Instant
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TicketListViewModelTest {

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
    fun `shows a created ticket once even when the list already has it`() = runBlocking {
        server.respond {
            jsonResponse(
                """
                {"tickets":[${TICKET_JSON.replace("t1", "t0")},$TICKET_JSON],
                 "meta":{"current_page":1,"total_pages":1,"total_count":2,"per_page":20}}
                """.trimIndent(),
            )
        }
        val viewModel = TicketListViewModel(TicketService(server.apiClient()))
        withTimeout(10_000) { viewModel.state.first { it.tickets.size == 2 } }

        val now = Instant.parse("2026-01-01T00:00:00Z")
        viewModel.prependTicket(Ticket(id = "t1", unread = false, createdAt = now, updatedAt = now))

        assertEquals(listOf("t1", "t0"), viewModel.state.value.tickets.map { it.id })
    }
}
