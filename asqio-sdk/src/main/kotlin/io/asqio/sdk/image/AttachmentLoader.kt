package io.asqio.sdk.image

import io.asqio.sdk.model.Attachment
import io.asqio.sdk.network.await
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** 添付画像を読み込み、サポートの画面を開いているあいだ覚えておきます。端末のディスクには残しません */
internal class AttachmentLoader(
    httpClient: OkHttpClient,
    private val maxCachedByteSize: Long = minOf(50L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8),
) {

    /** URL の期限が切れている。メッセージを取り直すと、新しい URL を受け取れます */
    class UrlExpiredException : IOException("Attachment URL has expired")

    // 大きな画像を一度に読み込んで、メモリを使いすぎないようにする
    private val httpClient = httpClient.newBuilder()
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 2 })
        .build()

    // URL は取得のたびに変わるので、添付の id で覚える。使った順に並ぶ
    private val cache = LinkedHashMap<String, ByteArray>(16, 0.75f, true)
    private var cachedByteSize = 0L

    /** @throws UrlExpiredException URL の期限が切れているとき */
    suspend fun load(attachment: Attachment): ByteArray {
        cached(attachment.id)?.let { return it }

        // URL に署名が含まれている。保存先は asqio のサーバーではないので、JWT は付けない
        val request = Request.Builder().url(attachment.url).build()
        val data = httpClient.newCall(request).await { response ->
            when {
                response.isSuccessful -> response.body?.bytes() ?: ByteArray(0)
                response.code == 403 -> throw UrlExpiredException()
                else -> throw IOException("Failed to load attachment (${response.code})")
            }
        }
        store(attachment.id, data)
        return data
    }

    /** 手元にある画像を覚えておき、ダウンロードを省きます。長く使っていないものから捨てます */
    @Synchronized
    fun store(id: String, data: ByteArray) {
        cachedByteSize += data.size - (cache.put(id, data)?.size ?: 0)

        val oldest = cache.values.iterator()
        while (cachedByteSize > maxCachedByteSize && oldest.hasNext()) {
            cachedByteSize -= oldest.next().size
            oldest.remove()
        }
    }

    @Synchronized
    fun clear() {
        cache.clear()
        cachedByteSize = 0
    }

    @Synchronized
    private fun cached(id: String): ByteArray? = cache[id]
}
