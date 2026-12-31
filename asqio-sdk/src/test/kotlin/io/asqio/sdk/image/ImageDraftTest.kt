package io.asqio.sdk.image

import io.asqio.sdk.support.outgoingImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImageDraftTest {

    private val holder = ImageDraftHolder(TestScope(UnconfinedTestDispatcher()))
    private val draft get() = holder.state.value
    private val names get() = draft.images.map { it.data.decodeToString() }

    @Test
    fun `adds images in the picked order up to the limit`() {
        holder.add(listOf("1", "2", "3")) { outgoingImage(it) }
        assertEquals(1, draft.remainingCount)
        assertNull(draft.error)

        holder.add(listOf("4", "5")) { outgoingImage(it) }
        assertEquals(listOf("1", "2", "3", "4"), names)
        assertEquals("画像は 4 枚まで送れます", draft.error)
        assertFalse(draft.canAdd)
    }

    @Test
    fun `keeps readable images when another one cannot be read`() {
        holder.add(listOf("1", "broken", "3")) { source -> outgoingImage(source).takeIf { source != "broken" } }

        assertEquals(listOf("1", "3"), names)
        assertEquals("読み込めない画像がありました", draft.error)
        assertFalse(draft.isLoading)

        holder.dismissError()
        assertNull(draft.error)
    }

    @Test
    fun `cancelling keeps the images that were already read`() {
        val slow = CompletableDeferred<Unit>()
        holder.add(listOf("1", "slow")) { source ->
            if (source == "slow") slow.await()
            outgoingImage(source)
        }
        assertTrue(draft.isLoading)

        holder.cancelLoading()
        slow.complete(Unit)

        assertEquals(listOf("1"), names)
        assertFalse(draft.isLoading)

        holder.add(listOf("2")) { outgoingImage(it) }
        holder.remove(draft.images.first())
        assertEquals(listOf("2"), names)
    }

    @Test
    fun `samples large photos before decoding them`() {
        assertEquals(1, BitmapDecoder.sampleSize(1080, 2400, maxPixelSize = 3_000))
        assertEquals(1, BitmapDecoder.sampleSize(4000, 3000, maxPixelSize = 3_000))
        assertEquals(2, BitmapDecoder.sampleSize(8160, 6120, maxPixelSize = 3_000))
        assertEquals(4, BitmapDecoder.sampleSize(12000, 9000, maxPixelSize = 3_000))
        // 展開すると大きすぎるときは、仕上がりが小さくなっても間引く
        assertEquals(2, BitmapDecoder.sampleSize(5712, 4284, maxPixelSize = 3_000))
        // 画像として読めないとき
        assertEquals(1, BitmapDecoder.sampleSize(-1, -1, maxPixelSize = 3_000))
    }
}
