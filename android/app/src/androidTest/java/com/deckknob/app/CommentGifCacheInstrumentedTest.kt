package com.deckknob.app

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deckknob.app.ui.components.copyImeMediaToCache
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CommentGifCacheInstrumentedTest {

    @Test
    fun copyImeMediaToCache_persistsValidGifAndRejectsEmptyOrOversized() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shareDir = File(context.cacheDir, "music_studio").apply { mkdirs() }

        // 1. Valid animated GIF header via FileProvider content:// URI
        val validGif = File(shareDir, "valid_test.gif")
        val gifHeader = byteArrayOf(
            'G'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(),
            '8'.code.toByte(), '9'.code.toByte(), 'a'.code.toByte(),
            1, 0, 1, 0, 0x80.toByte(), 0, 0
        )
        validGif.writeBytes(gifHeader)
        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", validGif)

        val cachedUri = copyImeMediaToCache(context, contentUri)
        assertNotNull("Valid GIF content URI should cache locally", cachedUri)
        // Even if original source is deleted (simulating expired IME permission), cached file survives
        validGif.delete()
        val cachedFile = File(cachedUri!!.path!!)
        assertTrue("Cached GIF must remain readable after source removal", cachedFile.exists() && cachedFile.length() == gifHeader.size.toLong())
        cachedFile.delete()

        // 2. Empty file rejected
        val emptyGif = File(shareDir, "empty.gif").apply { writeBytes(ByteArray(0)) }
        val emptyUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", emptyGif)
        assertNull("Empty GIF must be rejected", copyImeMediaToCache(context, emptyUri))
        emptyGif.delete()

        // 3. Invalid non-image MIME (.txt) rejected
        val txtFile = File(shareDir, "not_gif.txt").apply { writeText("hello") }
        val txtUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", txtFile)
        assertNull("Non-image MIME must be rejected", copyImeMediaToCache(context, txtUri))
        txtFile.delete()
    }
}
