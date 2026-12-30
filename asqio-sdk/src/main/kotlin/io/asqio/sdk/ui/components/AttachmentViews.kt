package io.asqio.sdk.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import io.asqio.sdk.image.BitmapDecoder
import io.asqio.sdk.model.Attachment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** メッセージに付いた画像の一覧。吹き出しの下に、2 枚ずつ並べる */
@Suppress("UnusedReceiverParameter")
@Composable
internal fun ColumnScope.AttachmentRows(
    attachments: List<Attachment>,
    load: suspend (Attachment) -> ByteArray,
    onSelect: (Attachment) -> Unit,
) {
    attachments.chunked(2).forEach { row ->
        Row(
            modifier = Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            row.forEach { AttachmentThumbnail(it, load, onSelect = { onSelect(it) }) }
        }
    }
}

@Composable
private fun AttachmentThumbnail(
    attachment: Attachment,
    load: suspend (Attachment) -> ByteArray,
    onSelect: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            // 読み込む前から場所を取り、あとで一覧がずれないようにする
            .size(thumbnailSize(attachment))
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    ) {
        AttachmentImage(attachment, maxPixelSize = 600, load = load) { image ->
            Image(
                bitmap = image,
                contentDescription = "添付画像",
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClickLabel = "拡大", role = Role.Button, onClick = onSelect),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** 画像の全体が見える大きさ。極端に細長い画像でも、押せる大きさにする */
private fun thumbnailSize(attachment: Attachment): DpSize {
    val width = attachment.width.coerceAtLeast(1).toFloat()
    val height = attachment.height.coerceAtLeast(1).toFloat()
    val scale = minOf(130f / width, 200f / height)
    return DpSize((width * scale).coerceAtLeast(48f).dp, (height * scale).coerceAtLeast(48f).dp)
}

/** 添付画像を読み込んで表示する。読み込めなかったら、やり直すボタンを出す */
@Composable
private fun AttachmentImage(
    attachment: Attachment,
    maxPixelSize: Int,
    load: suspend (Attachment) -> ByteArray,
    content: @Composable (ImageBitmap) -> Unit,
) {
    var image by remember(attachment.id) { mutableStateOf<ImageBitmap?>(null) }
    var hasFailed by remember(attachment.id) { mutableStateOf(false) }

    val loaded = image
    when {
        loaded != null -> content(loaded)
        hasFailed -> Box(
            modifier = Modifier.fillMaxSize().clickable(role = Role.Button) { hasFailed = false },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "画像をもう一度読み込む",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> {
            LaunchedEffect(attachment.id) {
                val decoded = try {
                    withContext(Dispatchers.Default) { BitmapDecoder.decode(load(attachment), maxPixelSize) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } catch (_: OutOfMemoryError) {
                    // 組み込み先のアプリを落とさない
                    null
                }
                image = decoded?.asImageBitmap()
                hasFailed = decoded == null
            }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
    }
}

/** 添付画像を、画面いっぱいに表示する */
@Composable
internal fun AttachmentViewer(
    attachment: Attachment,
    load: suspend (Attachment) -> ByteArray,
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Dialog はステータスバーなどの下まで広がらない。後ろの画面を真っ暗にして、端まで黒く見せる
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(1f) }

        Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "閉じる", tint = Color.White)
            }
            Box(modifier = Modifier.weight(1f).clipToBounds()) {
                AttachmentImage(attachment, maxPixelSize = 3_000, load = load) { ZoomableImage(it) }
            }
        }
    }
}

/** 画面に収めて表示し、つまむ操作か 2 回のタップで拡大できる画像 */
@Composable
private fun ZoomableImage(image: ImageBitmap) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    /** 指の位置 [centroid] にある点が動かないように、拡大の率を変える */
    fun zoom(target: Float, centroid: Offset, pan: Offset = Offset.Zero) {
        val next = target.coerceIn(1f, 5f)
        val focus = centroid - Offset(size.width / 2f, size.height / 2f)
        val moved = focus + (offset - focus) * (next / scale) + pan
        // 画面の外まで動かさない
        val limitX = size.width * (next - 1) / 2
        val limitY = size.height * (next - 1) / 2
        offset = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
        scale = next
    }

    Image(
        bitmap = image,
        contentDescription = "添付画像",
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged {
                size = it
                scale = 1f
                offset = Offset.Zero
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { zoom(if (scale > 1f) 1f else 2.5f, it) })
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ -> zoom(scale * zoom, centroid, pan) }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}
