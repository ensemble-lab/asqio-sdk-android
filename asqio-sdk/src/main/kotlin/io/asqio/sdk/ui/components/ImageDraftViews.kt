package io.asqio.sdk.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.asqio.sdk.image.ImageDraft
import io.asqio.sdk.image.ImageDraftHolder
import io.asqio.sdk.image.OutgoingImage

/**
 * 写真を選ぶ画面を開く関数を返します。
 *
 * OS の選択画面を使うので、アプリは選ばれた画像だけを受け取り、写真へのアクセスの許可は要りません。
 */
@Composable
internal fun rememberImagePicker(holder: ImageDraftHolder, remainingCount: Int): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val add by rememberUpdatedState { uris: List<Uri> ->
        holder.add(uris) { OutgoingImage.load(resolver, it) }
    }
    // 複数を選ぶ画面は、上限を 1 枚にできない
    val multiple = rememberLauncherForActivityResult(
        remember(remainingCount) { PickMultipleVisualMedia(maxOf(remainingCount, 2)) },
    ) { add(it) }
    val single = rememberLauncherForActivityResult(remember { PickVisualMedia() }) { add(listOfNotNull(it)) }

    return {
        val request = PickVisualMediaRequest(PickVisualMedia.ImageOnly)
        if (remainingCount > 1) multiple.launch(request) else single.launch(request)
    }
}

/** 選んだ画像の一覧。 1 枚ずつ外せる */
@Composable
internal fun ImageDraftStrip(
    draft: ImageDraft,
    holder: ImageDraftHolder,
    enabled: Boolean,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        draft.images.forEach { image ->
            DraftItem(removeLabel = "画像を外す", enabled = enabled, onRemove = { holder.remove(image) }) {
                Image(
                    bitmap = image.thumbnail,
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        if (draft.isLoading) {
            DraftItem(removeLabel = "画像の読み込みをやめる", enabled = enabled, onRemove = holder::cancelLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp)
            }
        }
    }
}

/** 選んだ画像を足せなかったときの知らせ */
@Composable
internal fun ImageDraftErrorDialog(draft: ImageDraft, holder: ImageDraftHolder) {
    val error = draft.error ?: return
    AlertDialog(
        onDismissRequest = holder::dismissError,
        confirmButton = { TextButton(onClick = holder::dismissError) { Text("OK") } },
        title = { Text("エラー") },
        text = { Text(error) },
    )
}

@Composable
private fun DraftItem(
    removeLabel: String,
    enabled: Boolean,
    onRemove: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(modifier = Modifier.size(76.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .size(64.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, shape),
            content = content,
        )
        IconButton(
            onClick = onRemove,
            enabled = enabled,
            modifier = Modifier.align(Alignment.TopEnd).size(40.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = removeLabel,
                tint = Color.White,
                modifier = Modifier
                    .size(20.dp)
                    .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                    .padding(3.dp),
            )
        }
    }
}
