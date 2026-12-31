package io.asqio.sdk.image

import io.asqio.sdk.model.Attachment
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException

class AttachmentLoaderTest {

    private lateinit var server: MockWebServer
    private val loader = AttachmentLoader(OkHttpClient(), maxCachedByteSize = 50)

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
    fun `does not send credentials to the storage`() = runTest {
        server.enqueue(MockResponse().setBody("image"))

        assertEquals("image", loader.load(attachment("a")).decodeToString())

        val request = server.takeRequest()
        assertNull(request.getHeader("Authorization"))
        assertNull(request.getHeader("X-Tenant-Key"))
    }

    @Test
    fun `remembers images by id even when the URL changes`() = runTest {
        server.enqueue(MockResponse().setBody("image"))
        loader.load(attachment("a", path = "/first"))

        assertEquals("image", loader.load(attachment("a", path = "/second")).decodeToString())
        assertEquals(1, server.requestCount)

        loader.clear()
        server.enqueue(MockResponse().setBody("again"))
        assertEquals("again", loader.load(attachment("a")).decodeToString())
    }

    @Test
    fun `drops the least recently used images when the cache is full`() = runTest {
        val large = ByteArray(20)
        loader.store("a", large)
        loader.store("b", large)
        loader.load(attachment("a"))
        loader.store("c", large)

        loader.load(attachment("a"))
        loader.load(attachment("c"))
        assertEquals(0, server.requestCount)

        server.enqueue(MockResponse().setBody("downloaded"))
        assertEquals("downloaded", loader.load(attachment("b")).decodeToString())
    }

    @Test
    fun `tells expired URLs apart from other failures`() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        try {
            loader.load(attachment("a"))
            fail("Expected UrlExpiredException")
        } catch (_: AttachmentLoader.UrlExpiredException) {
        }

        server.enqueue(MockResponse().setResponseCode(500))
        try {
            loader.load(attachment("a"))
            fail("Expected IOException")
        } catch (e: IOException) {
            assertEquals(false, e is AttachmentLoader.UrlExpiredException)
        }
    }

    private fun attachment(id: String, path: String = "/image") = Attachment(
        id = id,
        url = server.url(path).toString(),
        expiresAt = Instant.parse("2026-01-01T00:15:00Z"),
        contentType = "image/jpeg",
        byteSize = 5,
        filename = "image-1.jpg",
        width = 3,
        height = 2,
    )
}
