package io.asqio.sdk.support

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import io.asqio.sdk.AsqioConfiguration
import io.asqio.sdk.image.OutgoingImage
import io.asqio.sdk.model.DeviceInfo
import io.asqio.sdk.network.ApiClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

internal fun MockWebServer.apiClient(): ApiClient = ApiClient(
    AsqioConfiguration(
        tenantKey = "test-tenant",
        jwtProvider = { "test-jwt" },
        baseUrl = url("/").toString().trimEnd('/'),
    ),
)

internal fun MockWebServer.respond(handler: (RecordedRequest) -> MockResponse) {
    dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = handler(request)
    }
}

internal fun jsonResponse(body: String, code: Int = 200): MockResponse =
    MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

internal const val TICKET_JSON: String =
    """{"id":"t1","unread":false,"created_at":"2026-01-01T00:00:00Z","updated_at":"2026-01-01T00:00:00Z"}"""

internal val deviceInfo: DeviceInfo = DeviceInfo(
    osVersion = "15",
    appVersion = "1.0",
    deviceModel = "Test",
    locale = "ja-JP",
    timezone = "Asia/Tokyo",
)

internal fun attachmentJson(id: String, url: String): String =
    """
    {"id":"$id","url":"$url","expires_at":"2026-01-01T00:15:00Z","content_type":"image/jpeg",
     "byte_size":4,"filename":"image-1.jpg","width":3,"height":2}
    """.trimIndent()

internal fun messageJson(id: String, vararg attachments: String): String =
    """
    {"id":"$id","sender_type":"user","sender_id":"user-1","body":"本文","created_at":"2026-01-01T00:00:00Z",
     "attachments":[${attachments.joinToString(",")}]}
    """.trimIndent()

/** 画像の中身は見ないテストで使う */
internal fun outgoingImage(data: String): OutgoingImage = OutgoingImage(data.toByteArray(), EmptyBitmap)

/** 実機の Bitmap は、JVM のテストでは作れない */
private object EmptyBitmap : ImageBitmap {
    override val width = 1
    override val height = 1
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha = false
    override val config = ImageBitmapConfig.Argb8888
    override fun prepareToDraw() = Unit
    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit
}
