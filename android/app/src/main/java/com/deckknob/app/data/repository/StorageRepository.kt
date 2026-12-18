package com.deckknob.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.deckknob.app.util.DeckKnobLogger
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class MediaFileInfo(
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val extension: String
)

data class MediaUploadResult(
    val mediaUrl: String,
    val thumbnailUrl: String = "",
    val storagePath: String = "",
    val mimeType: String = "",
    val fileSizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L
)

@Singleton
class StorageRepository @Inject constructor(
    private val storage: FirebaseStorage,
    @ApplicationContext private val context: Context
) {
    companion object {
        const val MAX_AUDIO_SIZE_BYTES = 25L * 1024L * 1024L // 25 MB
        const val MAX_IMAGE_SIZE_BYTES = 15L * 1024L * 1024L // 15 MB
        const val MAX_VIDEO_SIZE_BYTES = 100L * 1024L * 1024L // 100 MB

        private const val CLOUDINARY_CLOUD_NAME = "mmdsfe3u"
        private const val CLOUDINARY_UPLOAD_PRESET = "deckknob_uploads"
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Resolves human-readable name, accurate MIME type, file size, and extension for a given Uri.
     */
    fun getMediaFileInfo(uri: Uri, isAudioHint: Boolean = false): MediaFileInfo {
        val contentResolver = context.contentResolver
        var displayName = ""
        var sizeBytes = 0L

        // 1. Query ContentResolver for OpenableColumns
        if (uri.scheme == "content") {
            try {
                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIndex != -1) displayName = cursor.getString(nameIndex) ?: ""
                        if (sizeIndex != -1) sizeBytes = cursor.getLong(sizeIndex)
                    }
                }
            } catch (e: Exception) {
                DeckKnobLogger.w(DeckKnobLogger.Tag.MEDIA, "Could not query OpenableColumns: ${e.message}")
            }
        }

        if (displayName.isBlank()) {
            displayName = uri.lastPathSegment ?: "media_${System.currentTimeMillis()}"
        }

        // If size is still 0, attempt to probe via inputStream
        if (sizeBytes <= 0L) {
            try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    sizeBytes = stream.available().toLong()
                }
            } catch (_: Exception) {}
        }

        // 2. Determine MIME type
        var resolvedMime: String? = contentResolver.getType(uri)
        if (resolvedMime == "application/octet-stream" || resolvedMime.isNullOrBlank()) {
            resolvedMime = null
        }

        // 3. Fallback to extension check from displayName or URI
        val lowerName = displayName.lowercase()
        val extFromName = lowerName.substringAfterLast('.', "")
        if (resolvedMime == null && extFromName.isNotBlank()) {
            resolvedMime = when (extFromName) {
                "mp3" -> "audio/mpeg"
                "wav" -> "audio/wav"
                "m4a" -> "audio/mp4"
                "aac" -> "audio/aac"
                "ogg" -> "audio/ogg"
                "flac" -> "audio/flac"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "mp4" -> "video/mp4"
                "mov" -> "video/quicktime"
                else -> null
            }
        }

        // 4. Magic byte inspection if still undetermined
        if (resolvedMime == null) {
            resolvedMime = probeMagicBytes(uri)
        }

        // 5. Contextual fallback if still undetermined
        val finalMime = resolvedMime ?: when {
            isAudioHint || lowerName.endsWith(".mp3") -> "audio/mpeg"
            lowerName.endsWith(".wav") -> "audio/wav"
            lowerName.endsWith(".png") -> "image/png"
            lowerName.endsWith(".mp4") -> "video/mp4"
            else -> if (isAudioHint) "audio/mpeg" else "image/jpeg"
        }

        // 6. Determine canonical extension
        val finalExt = when {
            finalMime.contains("mpeg") || finalMime.contains("mp3") -> "mp3"
            finalMime.contains("wav") -> "wav"
            finalMime.contains("aac") -> "aac"
            finalMime.contains("ogg") -> "ogg"
            finalMime.contains("flac") -> "flac"
            finalMime.contains("audio/mp4") || finalMime.contains("m4a") -> "m4a"
            finalMime.contains("video") || finalMime.contains("mp4") -> "mp4"
            finalMime.contains("png") -> "png"
            finalMime.contains("gif") -> "gif"
            finalMime.contains("webp") -> "webp"
            extFromName.isNotBlank() && extFromName.length in 2..4 -> extFromName
            else -> if (isAudioHint) "mp3" else "jpg"
        }

        return MediaFileInfo(
            displayName = displayName,
            sizeBytes = sizeBytes,
            mimeType = finalMime,
            extension = finalExt
        )
    }

    private fun probeMagicBytes(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(12)
                val read = stream.read(header)
                if (read >= 4) {
                    when {
                        // ID3 for MP3: 'I', 'D', '3'
                        header[0] == 0x49.toByte() && header[1] == 0x44.toByte() && header[2] == 0x33.toByte() -> "audio/mpeg"
                        // MP3 Sync Word: 0xFF 0xFB or 0xFF 0xF3 or 0xFF 0xF2
                        header[0] == 0xFF.toByte() && ((header[1].toInt() and 0xE0) == 0xE0) -> "audio/mpeg"
                        // RIFF....WAVE for WAV
                        header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                                header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() -> "audio/wav"
                        // OggS
                        header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() &&
                                header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte() -> "audio/ogg"
                        // fLaC
                        header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                                header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte() -> "audio/flac"
                        // PNG
                        header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
                                header[2] == 0x4E.toByte() && header[3] == 0x47.toByte() -> "image/png"
                        // JPEG: 0xFF 0xD8 0xFF
                        header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte() -> "image/jpeg"
                        // MP4/M4A: ....ftyp
                        read >= 8 && header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                                header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte() -> "audio/mp4"
                        else -> null
                    }
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun uploadToCloudinary(
        uri: Uri,
        pathFolder: String,
        fileInfo: MediaFileInfo
    ): String = withContext(Dispatchers.IO) {
        val endpoint = "https://api.cloudinary.com/v1_1/$CLOUDINARY_CLOUD_NAME/auto/upload"

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Cannot open stream for $uri")
        val bytes = inputStream.use { it.readBytes() }

        val mediaType = fileInfo.mimeType.toMediaTypeOrNull() ?: "application/octet-stream".toMediaTypeOrNull()
        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("upload_preset", CLOUDINARY_UPLOAD_PRESET)
            .addFormDataPart("folder", "deckknob/$pathFolder")
            .addFormDataPart(
                "file",
                fileInfo.displayName.ifBlank { "upload.${fileInfo.extension}" },
                bytes.toRequestBody(mediaType)
            )
            .build()

        val request = Request.Builder()
            .url(endpoint)
            .post(requestBody)
            .build()

        val response = httpClient.newCall(request).execute()
        val responseBody = response.body?.string() ?: ""
        if (!response.isSuccessful) {
            throw IOException("Cloudinary upload failed (HTTP ${response.code}): $responseBody")
        }

        val json = JSONObject(responseBody)
        if (json.has("secure_url")) {
            json.getString("secure_url")
        } else {
            throw IOException("Cloudinary response missing secure_url: $responseBody")
        }
    }

    suspend fun uploadFile(
        uri: Uri,
        pathFolder: String,
        filePrefix: String = "media"
    ): Result<String> {
        return try {
            val scheme = uri.scheme?.lowercase() ?: ""
            // Guard: If URI is already an absolute HTTP/HTTPS remote URL, reuse it directly
            if (scheme == "http" || scheme == "https") {
                return Result.success(uri.toString())
            }

            val isAudioHint = pathFolder.contains("demos") || filePrefix.contains("demo") || filePrefix.contains("audio")
            val fileInfo = getMediaFileInfo(uri, isAudioHint)

            // Validate file size for audio demos
            if (isAudioHint && fileInfo.sizeBytes > MAX_AUDIO_SIZE_BYTES) {
                val sizeMb = String.format(java.util.Locale.US, "%.1f", fileInfo.sizeBytes.toDouble() / (1024 * 1024))
                throw IllegalArgumentException("Audio file size (${sizeMb}MB) exceeds 25MB limit.")
            }

            val filename = "${filePrefix}_${UUID.randomUUID()}.${fileInfo.extension}"
            val fullPath = "$pathFolder/$filename"
            val storageRef = storage.reference.child(fullPath)

            val metadata = StorageMetadata.Builder()
                .setContentType(fileInfo.mimeType)
                .setCustomMetadata("originalName", fileInfo.displayName)
                .setCustomMetadata("uploadedAt", System.currentTimeMillis().toString())
                .build()

            // Try Firebase Storage first, fallback to Cloudinary when unprovisioned / 404
            try {
                try {
                    storageRef.putFile(uri, metadata).await()
                } catch (_: Exception) {
                    val inputStream = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalArgumentException("Cannot open content stream for $uri")
                    inputStream.use { stream ->
                        storageRef.putStream(stream, metadata).await()
                    }
                }
                val downloadUrl = storageRef.downloadUrl.await().toString()
                DeckKnobLogger.d(DeckKnobLogger.Tag.MEDIA, "Storage upload completed via Firebase: $fullPath (mime=${fileInfo.mimeType})")
                Result.success(downloadUrl)
            } catch (firebaseErr: Exception) {
                DeckKnobLogger.w(DeckKnobLogger.Tag.MEDIA, "Firebase Storage upload failed (${firebaseErr.message}), falling back to media storage...")
                try {
                    val cloudinaryUrl = uploadToCloudinary(uri, pathFolder, fileInfo)
                    DeckKnobLogger.i(DeckKnobLogger.Tag.MEDIA, "Storage upload completed via Cloudinary fallback (mime=${fileInfo.mimeType})")
                    Result.success(cloudinaryUrl)
                } catch (fallbackErr: Exception) {
                    DeckKnobLogger.e(DeckKnobLogger.Tag.MEDIA, "All storage upload attempts failed", fallbackErr)
                    Result.failure(firebaseErr)
                }
            }
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.MEDIA, "Storage upload failed for $pathFolder/$filePrefix: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Streaming RequestBody that reports upload percentage without buffering large videos in RAM.
     */
    private class StreamingProgressRequestBody(
        private val context: Context,
        private val uri: Uri,
        private val contentType: MediaType?,
        private val totalBytes: Long,
        private val onProgress: (Int) -> Unit
    ) : RequestBody() {
        override fun contentType(): MediaType? = contentType
        override fun contentLength(): Long = if (totalBytes > 0L) totalBytes else -1L

        override fun writeTo(sink: BufferedSink) {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Cannot open stream for $uri")
            stream.source().use { source ->
                var uploaded = 0L
                val buffer = okio.Buffer()
                var readCount: Long
                while (source.read(buffer, 8192L).also { readCount = it } != -1L) {
                    sink.write(buffer, readCount)
                    uploaded += readCount
                    if (totalBytes > 0L) {
                        val pct = ((uploaded * 100L) / totalBytes).toInt().coerceIn(0, 99)
                        onProgress(pct)
                    }
                }
            }
        }
    }

    /**
     * Uploads an image or video for group chat with size/format validation,
     * thumbnail generation, streaming progress callbacks, and cancellation support.
     */
    suspend fun uploadGroupMediaWithProgress(
        uri: Uri,
        groupId: String,
        isVideo: Boolean,
        onProgress: (Int) -> Unit = {},
        onCallCreated: (Call) -> Unit = {}
    ): Result<MediaUploadResult> = withContext(Dispatchers.IO) {
        var tempThumbFile: File? = null
        try {
            val fileInfo = getMediaFileInfo(uri, isAudioHint = false)
            val mimeLower = fileInfo.mimeType.lowercase()

            if (isVideo) {
                if (!mimeLower.startsWith("video/")) {
                    throw IllegalArgumentException("Unsupported video format: ${fileInfo.mimeType}")
                }
                if (fileInfo.sizeBytes > MAX_VIDEO_SIZE_BYTES) {
                    val mb = String.format(java.util.Locale.US, "%.1f", fileInfo.sizeBytes / (1024.0 * 1024.0))
                    throw IllegalArgumentException("Video size (${mb}MB) exceeds 100MB limit.")
                }
            } else {
                if (!mimeLower.startsWith("image/")) {
                    throw IllegalArgumentException("Unsupported image format: ${fileInfo.mimeType}")
                }
                if (fileInfo.sizeBytes > MAX_IMAGE_SIZE_BYTES) {
                    val mb = String.format(java.util.Locale.US, "%.1f", fileInfo.sizeBytes / (1024.0 * 1024.0))
                    throw IllegalArgumentException("Image size (${mb}MB) exceeds 15MB limit.")
                }
            }

            var width = 0
            var height = 0
            var durationMs = 0L
            var thumbnailUrl = ""

            if (isVideo) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (frame != null) {
                        tempThumbFile = File.createTempFile("grp_thumb_", ".jpg", context.cacheDir)
                        FileOutputStream(tempThumbFile).use { out ->
                            frame.compress(Bitmap.CompressFormat.JPEG, 78, out)
                        }
                        frame.recycle()
                    }
                } catch (e: Exception) {
                    DeckKnobLogger.w(DeckKnobLogger.Tag.MEDIA, "Video metadata extraction partial failure: ${e.message}")
                } finally {
                    runCatching { retriever.release() }
                }

                if (tempThumbFile != null && tempThumbFile.exists()) {
                    val thumbUpload = uploadFile(
                        uri = Uri.fromFile(tempThumbFile),
                        pathFolder = "group_media/$groupId/thumbs",
                        filePrefix = "thumb"
                    )
                    thumbnailUrl = thumbUpload.getOrDefault("")
                }
            } else {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                    width = opts.outWidth.coerceAtLeast(0)
                    height = opts.outHeight.coerceAtLeast(0)
                }
            }

            onProgress(5)
            val pathFolder = "group_media/$groupId"
            val filePrefix = if (isVideo) "vid" else "img"
            val filename = "${filePrefix}_${UUID.randomUUID()}.${fileInfo.extension}"
            val fullPath = "$pathFolder/$filename"
            val storageRef = storage.reference.child(fullPath)

            val metadata = StorageMetadata.Builder()
                .setContentType(fileInfo.mimeType)
                .setCustomMetadata("originalName", fileInfo.displayName)
                .build()

            val mediaUrl = try {
                val stream = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalArgumentException("Cannot open stream for $uri")
                stream.use { input ->
                    storageRef.putStream(input, metadata).await()
                }
                onProgress(100)
                storageRef.downloadUrl.await().toString()
            } catch (_: Exception) {
                val endpoint = "https://api.cloudinary.com/v1_1/$CLOUDINARY_CLOUD_NAME/auto/upload"
                val mediaType = fileInfo.mimeType.toMediaTypeOrNull() ?: "application/octet-stream".toMediaTypeOrNull()
                val progressBody = StreamingProgressRequestBody(
                    context = context,
                    uri = uri,
                    contentType = mediaType,
                    totalBytes = fileInfo.sizeBytes,
                    onProgress = { pct -> onProgress(pct.coerceIn(5, 95)) }
                )
                val requestBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("upload_preset", CLOUDINARY_UPLOAD_PRESET)
                    .addFormDataPart("folder", "deckknob/$pathFolder")
                    .addFormDataPart("file", fileInfo.displayName.ifBlank { filename }, progressBody)
                    .build()
                val request = Request.Builder().url(endpoint).post(requestBody).build()
                val call = httpClient.newCall(request)
                onCallCreated(call)
                val response = call.execute()
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    throw IOException("Media upload failed (HTTP ${response.code})")
                }
                val json = JSONObject(body)
                onProgress(100)
                json.getString("secure_url")
            }

            Result.success(
                MediaUploadResult(
                    mediaUrl = mediaUrl,
                    thumbnailUrl = if (thumbnailUrl.isNotBlank()) thumbnailUrl else if (!isVideo) mediaUrl else "",
                    storagePath = fullPath,
                    mimeType = fileInfo.mimeType,
                    fileSizeBytes = fileInfo.sizeBytes,
                    width = width,
                    height = height,
                    durationMs = durationMs
                )
            )
        } catch (e: Exception) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.MEDIA, "uploadGroupMediaWithProgress failed: ${e.message}", e)
            Result.failure(e)
        } finally {
            runCatching { tempThumbFile?.delete() }
        }
    }
}

