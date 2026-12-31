package io.asqio.sdk.model

import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * メッセージに添付された画像
 *
 * @property url 画像の URL。 [expiresAt] を過ぎると使えないので、保存せず、メッセージを取得し直してください。
 *               取得のたびに変わるので、同じ画像かどうかは [id] で見分けます。
 */
@Serializable
public data class Attachment(
    val id: String,
    val url: String,
    @SerialName("expires_at") val expiresAt: Instant,
    @SerialName("content_type") val contentType: String,
    @SerialName("byte_size") val byteSize: Long,
    val filename: String,
    val width: Int,
    val height: Int,
)
