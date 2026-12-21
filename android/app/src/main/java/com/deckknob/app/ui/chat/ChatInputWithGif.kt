package com.deckknob.app.ui.chat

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import com.deckknob.app.ui.components.copyImeMediaToCache

/**
 * Chat message text field backed by AppCompatEditText + ViewCompat.setOnReceiveContentListener
 * so Google Keyboard (Gboard) GIFs, stickers, and rich images work natively in 1:1 DMs and Group Chats.
 */
@Composable
fun ChatInputWithGifField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onImeGifSelected: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    var lastSetText by remember { mutableStateOf(value) }
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .heightIn(min = 44.dp, max = 120.dp)
            .clip(shape)
            .background(Color(0xFF27272A))
            .border(1.dp, Color(0xFF3F3F46).copy(alpha = 0.6f), shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        AndroidView(
            factory = { ctx ->
                AppCompatEditText(ctx).apply {
                    background = null
                    setTextColor(AndroidColor.WHITE)
                    setHintTextColor(AndroidColor.parseColor("#71717A"))
                    hint = placeholder
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    maxLines = 4
                    gravity = Gravity.CENTER_VERTICAL
                    imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
                    setPadding(0, 0, 0, 0)
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                    setText(value)

                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                        override fun afterTextChanged(s: Editable?) {
                            val updated = s?.toString().orEmpty()
                            if (updated != lastSetText) {
                                lastSetText = updated
                                onValueChange(updated)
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
                                    onImeGifSelected(cachedUri)
                                }
                            }
                        }
                        split.second
                    }
                }
            },
            update = { editText ->
                if (editText.hint?.toString() != placeholder) {
                    editText.hint = placeholder
                }
                if (editText.text?.toString() != value) {
                    lastSetText = value
                    editText.setText(value)
                    editText.setSelection(value.length)
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
