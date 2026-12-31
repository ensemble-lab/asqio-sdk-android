package io.asqio.sdk.image

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * これから送る画像
 *
 * 選ばれた画像を縮めて、新しい JPEG として書き出したもの。画素だけを引き継ぐので、
 * 位置情報や撮影日時、元のファイル名は残りません。
 */
internal class OutgoingImage(val data: ByteArray, val thumbnail: ImageBitmap) {

    companion object {
        /** 1 通に付けられる枚数 */
        const val MAX_COUNT = 4

        /** 1 枚の大きさの上限（サーバーの上限と同じ） */
        private const val MAX_BYTE_SIZE = 5 * 1024 * 1024

        /** 長い辺の大きさ。文字が読めなくなるので、最後のものより小さくしてまでは送らない */
        private val PIXEL_SIZES = intArrayOf(3_000, 1_500)

        private const val THUMBNAIL_PIXEL_SIZE = 240

        /** 選ばれた画像を読みます。画像として読めなければ null */
        suspend fun load(resolver: ContentResolver, uri: Uri): OutgoingImage? = withContext(Dispatchers.IO) {
            try {
                resolver.openInputStream(uri)?.use { it.readBytes() }?.let(::from)
            } catch (_: Exception) {
                // 画像を渡すアプリによって、投げる例外が違う
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        }

        fun from(source: ByteArray): OutgoingImage? {
            val data = jpeg(source) ?: return null
            val thumbnail = BitmapDecoder.decode(data, THUMBNAIL_PIXEL_SIZE) ?: return null
            return OutgoingImage(data, thumbnail.asImageBitmap())
        }

        /** 上限に収まるまで、画質、大きさの順に落とす */
        private fun jpeg(source: ByteArray): ByteArray? {
            for (maxPixelSize in PIXEL_SIZES) {
                val bitmap = BitmapDecoder.decode(source, maxPixelSize, minPixelSize = PIXEL_SIZES.last()) ?: return null
                try {
                    for (quality in intArrayOf(90, 70, 50)) {
                        val output = ByteArrayOutputStream()
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) return null
                        if (output.size() <= MAX_BYTE_SIZE) return output.toByteArray()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            return null
        }
    }
}
