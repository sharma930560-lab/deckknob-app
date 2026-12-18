package com.deckknob.app.ui.components

import android.graphics.Color as AndroidColor
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import androidx.appcompat.widget.AppCompatEditText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GifBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import coil.compose.AsyncImage
import com.deckknob.app.ui.theme.DeckKnobBlack
import com.deckknob.app.ui.theme.DeckKnobYellow

/**
 * Comment input bar supporting Gboard / Android IME rich-content GIFs & stickers
 * via ViewCompat.setOnReceiveContentListener, compatible with API 24–36.
 */
@Composable
fun CommentInputWithGifBar(
    text: String,
    onTextChange: (String) -> Unit,
    selectedGifUri: Uri?,
    onGifSelected: (Uri?) -> Unit,
    isSubmitting: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Add a comment or Gboard GIF..."
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (selectedGifUri != null) {
            Box(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .size(width = 140.dp, height = 100.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF18181B))
                    .border(1.dp, DeckKnobYellow.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            ) {
                AsyncImage(
                    model = selectedGifUri,
                    contentDescription = "Selected GIF",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                IconButton(
                    onClick = { onGifSelected(null) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.7f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove GIF",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF18181B))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.GifBox,
                    contentDescription = "GIF supported via keyboard",
                    tint = DeckKnobYellow.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))

                var lastSetText by remember { mutableStateOf(text) }
                AndroidView(
                    factory = { ctx ->
                        AppCompatEditText(ctx).apply {
                            background = null
                            setTextColor(AndroidColor.WHITE)
                            setHintTextColor(AndroidColor.parseColor("#9CA3AF"))
                            hint = placeholder
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                            maxLines = 3
                            gravity = Gravity.CENTER_VERTICAL
                            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
                            layoutParams = FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.WRAP_CONTENT
                            )
                            setText(text)

                            addTextChangedListener(object : TextWatcher {
                                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                                override fun afterTextChanged(s: Editable?) {
                                    val updated = s?.toString().orEmpty()
                                    if (updated != lastSetText) {
                                        lastSetText = updated
                                        onTextChange(updated)
                                    }
                                }
                            })

                            ViewCompat.setOnReceiveContentListener(
                                this,
                                arrayOf("image/gif", "image/webp", "image/png", "image/jpeg", "image/*")
                            ) { _, payload ->
                                val split = payload.partition { item -> item.uri != null }
                                val uriContent = split.first
                                if (uriContent != null && uriContent.clip.itemCount > 0) {
                                    val rawUri = uriContent.clip.getItemAt(0).uri
                                    if (rawUri != null) {
                                        val cachedUri = copyImeMediaToCache(ctx, rawUri)
                                        if (cachedUri != null) {
                                            onGifSelected(cachedUri)
                                        }
                                    }
                                }
                                split.second
                            }
                        }
                    },
                    update = { editText ->
                        if (editText.text?.toString() != text) {
                            lastSetText = text
                            editText.setText(text)
                            editText.setSelection(text.length)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            val canSend = !isSubmitting && (text.isNotBlank() || selectedGifUri != null)
            IconButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (canSend) DeckKnobYellow else Color.White.copy(alpha = 0.1f))
                    .instaBounceClickable(enabled = canSend, onClick = onSend)
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = DeckKnobBlack)
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send comment",
                        tint = if (canSend) DeckKnobBlack else Color.Gray,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CommentGifAttachment(gifUrl: String, modifier: Modifier = Modifier) {
    if (gifUrl.isBlank()) return
    Spacer(modifier = Modifier.height(6.dp))
    AsyncImage(
        model = gifUrl,
        contentDescription = "Comment GIF",
        modifier = modifier
            .size(width = 180.dp, height = 128.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF18181B)),
        contentScale = ContentScale.Crop
    )
}

private const val MAX_COMMENT_GIF_BYTES = 10 * 1024 * 1024L

internal fun copyImeMediaToCache(context: android.content.Context, sourceUri: Uri): Uri? {
    return try {
        val mime = context.contentResolver.getType(sourceUri)?.lowercase().orEmpty()
        if (mime.isNotEmpty() && !mime.startsWith("image/")) {
            return null
        }
        val ext = when {
            mime.contains("gif") -> "gif"
            mime.contains("webp") -> "webp"
            mime.contains("png") -> "png"
            else -> "gif"
        }
        val cacheDir = java.io.File(context.cacheDir, "comment_gifs").apply { mkdirs() }
        val outFile = java.io.File(cacheDir, "ime_${System.currentTimeMillis()}.$ext")
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            var total = 0L
            outFile.outputStream().use { output ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_COMMENT_GIF_BYTES) {
                        outFile.delete()
                        return null
                    }
                    output.write(buf, 0, n)
                }
            }
            if (total == 0L) {
                outFile.delete()
                return null
            }
        } ?: return null
        Uri.fromFile(outFile)
    } catch (_: Exception) {
        null
    }
}
