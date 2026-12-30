package io.asqio.sdk.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object BitmapDecoder {
    /** 一度に展開する画素数の上限（1 画素 4 バイトで 64 MB） */
    private const val MAX_DECODED_PIXELS = 16_000_000L

    /** メモリが足りないときに、これより小さくしてまでは読まない */
    private const val MIN_PIXEL_SIZE = 200

    /**
     * 長い辺が [maxPixelSize] に収まる大きさで画像を読みます（小さい画像は、そのままの大きさ）。
     *
     * 撮影の向きは画素に反映し、透過のある画像は白い背景に重ねます。
     * メモリが足りなければ、大きさを半分にしてやり直します。
     * 重い処理なので、メインスレッドの外で呼んでください。
     *
     * @return 画像として読めないデータなら null
     */
    fun decode(data: ByteArray, maxPixelSize: Int): Bitmap? {
        var pixelSize = maxPixelSize
        while (pixelSize >= MIN_PIXEL_SIZE) {
            try {
                return decodeOnce(data, pixelSize)
            } catch (_: OutOfMemoryError) {
                pixelSize /= 2
            }
        }
        return null
    }

    private fun decodeOnce(data: ByteArray, maxPixelSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxPixelSize)
        }
        val source = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: return null
        return redraw(source, orientation(data), maxPixelSize)
    }

    /** 仕上がりの大きさを下回らない範囲で、展開する画素を間引く。それでも大きすぎれば、さらに間引く */
    fun sampleSize(width: Int, height: Int, maxPixelSize: Int): Int {
        var size = 1
        while (max(width, height) / (size * 2) >= maxPixelSize ||
            width.toLong() * height / (size.toLong() * size) > MAX_DECODED_PIXELS
        ) {
            size *= 2
        }
        return size
    }

    /** 新しい画像に描き直す。画素だけを引き継ぐ */
    private fun redraw(source: Bitmap, orientation: Int, maxPixelSize: Int): Bitmap {
        val scale = min(1f, maxPixelSize.toFloat() / max(source.width, source.height))
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postOrientation(orientation)
        }
        val rect = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat()).also(matrix::mapRect)
        matrix.postTranslate(-rect.left, -rect.top)

        val result = Bitmap.createBitmap(
            max(rect.width().roundToInt(), 1),
            max(rect.height().roundToInt(), 1),
            Bitmap.Config.ARGB_8888,
        )
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        source.recycle()
        return result
    }

    private fun orientation(data: ByteArray): Int = try {
        ExifInterface(ByteArrayInputStream(data))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun Matrix.postOrientation(orientation: Int) {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> postRotate(270f)
        }
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL,
            ExifInterface.ORIENTATION_FLIP_VERTICAL,
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_TRANSVERSE,
            -> postScale(-1f, 1f)
        }
    }
}
