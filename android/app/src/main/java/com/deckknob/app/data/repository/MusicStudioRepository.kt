package com.deckknob.app.data.repository

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.deckknob.app.BuildConfig
import com.deckknob.app.data.model.AudioStemType
import com.deckknob.app.data.model.MusicStudioJobDto
import com.deckknob.app.data.model.MusicStudioSeparateRequest
import com.deckknob.app.network.MusicStudioApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicStudioRepository @Inject constructor(
    private val api: MusicStudioApi,
    private val okHttpClient: OkHttpClient
) {
    companion object {
        const val MAX_UPLOAD_BYTES = 50L * 1024L * 1024L
        val SUPPORTED_EXTENSIONS = setOf("mp3", "wav", "m4a", "aac", "flac", "ogg")

        fun friendlyNetworkError(e: Throwable, fallback: String): Exception {
            return when (e) {
                is UnknownHostException -> Exception(
                    "Music Studio server is unreachable (DNS lookup failed). Check your internet connection or local backend configuration.",
                    e
                )
                is ConnectException -> Exception(
                    "Could not connect to Music Studio server. Ensure the backend is running and reachable.",
                    e
                )
                is SocketTimeoutException -> Exception(
                    "Music Studio request timed out. Please retry.",
                    e
                )
                else -> if (e is Exception) e else Exception(fallback, e)
            }
        }
    }

    private suspend fun <T> withIdempotentRetry(
        maxAttempts: Int = 2,
        initialDelayMs: Long = 400L,
        block: suspend () -> T
    ): T {
        var delayMs = initialDelayMs
        var lastError: IOException? = null
        repeat(maxAttempts) { attempt ->
            try {
                return block()
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts - 1) {
                    delay(delayMs)
                    delayMs *= 2
                }
            }
        }
        throw lastError!!
    }

    suspend fun listJobs(): Result<List<MusicStudioJobDto>> = withContext(Dispatchers.IO) {
        try {
            val resp = withIdempotentRetry { api.listJobs() }
            if (resp.isSuccessful) {
                Result.success(resp.body()?.jobs.orEmpty())
            } else {
                Result.failure(Exception(parseError(resp.errorBody()?.string(), "Failed to load Music Studio jobs (${resp.code()})")))
            }
        } catch (e: Exception) {
            Result.failure(friendlyNetworkError(e, "Failed to load Music Studio jobs"))
        }
    }

    suspend fun getJob(jobId: String): Result<MusicStudioJobDto> = withContext(Dispatchers.IO) {
        try {
            val resp = withIdempotentRetry { api.getJob(jobId) }
            if (resp.isSuccessful && resp.body() != null) {
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception(parseError(resp.errorBody()?.string(), "Failed to fetch job (${resp.code()})")))
            }
        } catch (e: Exception) {
            Result.failure(friendlyNetworkError(e, "Failed to fetch job"))
        }
    }

    suspend fun uploadAudio(
        context: Context,
        uri: Uri,
        actionMode: String = "analyze",
        onProgress: (Float) -> Unit
    ): Result<MusicStudioJobDto> = withContext(Dispatchers.IO) {
        try {
            val (displayName, sizeBytes) = queryFileMeta(context, uri)
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext !in SUPPORTED_EXTENSIONS) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported format '.$ext'. Supported: MP3, WAV, M4A, AAC, FLAC, OGG")
                )
            }
            if (sizeBytes > MAX_UPLOAD_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("File exceeds the 50 MB Music Studio limit")
                )
            }

            val mimeType = context.contentResolver.getType(uri) ?: "audio/mpeg"
            val tempFile = File(context.cacheDir, "upload_${System.currentTimeMillis()}.$ext")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Could not read selected audio file"))

                if (tempFile.length() <= 0L) {
                    return@withContext Result.failure(IllegalArgumentException("Selected audio file is empty"))
                }
                if (tempFile.length() > MAX_UPLOAD_BYTES) {
                    return@withContext Result.failure(IllegalArgumentException("File exceeds the 50 MB Music Studio limit"))
                }

                val resp = withIdempotentRetry(maxAttempts = 2, initialDelayMs = 1500L) {
                    val progressBody = ProgressFileRequestBody(
                        file = tempFile,
                        contentType = mimeType.toMediaTypeOrNull(),
                        onProgress = onProgress
                    )
                    val part = MultipartBody.Part.createFormData("audio", displayName, progressBody)
                    val modeBody = actionMode.toRequestBody("text/plain".toMediaTypeOrNull())
                    api.uploadAudio(part, modeBody)
                }
                if (resp.isSuccessful && resp.body() != null) {
                    Result.success(resp.body()!!)
                } else {
                    Result.failure(Exception(parseError(resp.errorBody()?.string(), "Upload failed (${resp.code()})")))
                }
            } finally {
                tempFile.delete()
            }
        } catch (e: Exception) {
            Result.failure(friendlyNetworkError(e, "Upload failed"))
        }
    }

    suspend fun startSeparation(jobId: String, mode: String): Result<MusicStudioJobDto> = withContext(Dispatchers.IO) {
        try {
            val resp = api.startSeparation(jobId, MusicStudioSeparateRequest(mode))
            if (resp.isSuccessful && resp.body() != null) {
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception(parseError(resp.errorBody()?.string(), "Separation failed (${resp.code()})")))
            }
        } catch (e: Exception) {
            Result.failure(friendlyNetworkError(e, "Separation failed"))
        }
    }

    suspend fun cancelJob(jobId: String): Result<MusicStudioJobDto> = withContext(Dispatchers.IO) {
        try {
            val resp = api.cancelJob(jobId)
            if (resp.isSuccessful && resp.body() != null) {
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception(parseError(resp.errorBody()?.string(), "Cancel failed (${resp.code()})")))
            }
        } catch (e: Exception) {
            Result.failure(friendlyNetworkError(e, "Cancel failed"))
        }
    }

    suspend fun retryJob(jobId: String): Result<MusicStudioJobDto> = withContext(Dispatchers.IO) {
        try {
            val resp = api.retryJob(jobId)
            if (resp.isSuccessful && resp.body() != null) {
                Result.success(resp.body()!!)
            } else {
                Result.failure(Exception(parseError(resp.errorBody()?.string(), "Retry failed (${resp.code()})")))
            }
        } catch (e: Exception) {
            Result.failure(friendlyNetworkError(e, "Retry failed"))
        }
    }

    suspend fun deleteJob(jobId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val resp = api.deleteJob(jobId)
            if (resp.isSuccessful) Result.success(Unit)
            else Result.failure(Exception("Delete failed (${resp.code()})"))
        } catch (e: Exception) {
            Result.failure(friendlyNetworkError(e, "Delete failed"))
        }
    }

    /**
     * Downloads the stem into app-private cache using authenticated OkHttpClient
     * so private audio URLs are never exposed without user authorization.
     */
    suspend fun downloadStemToCache(
        context: Context,
        jobId: String,
        stem: AudioStemType,
        baseFileName: String
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "music_studio").apply { mkdirs() }
            val safeBase = baseFileName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_")
            val ext = if (stem == AudioStemType.ORIGINAL) {
                baseFileName.substringAfterLast('.', "mp3").lowercase()
            } else "mp3"
            val outFile = File(dir, "${jobId}_${stem.wireValue}_${safeBase}.$ext")
            if (outFile.exists() && outFile.length() > 0L) {
                return@withContext Result.success(outFile)
            }

            val baseUrl = BuildConfig.BASE_URL.trimEnd('/')
            val url = "$baseUrl/api/music-studio/jobs/$jobId/stream/${stem.wireValue}/"
            val req = Request.Builder().url(url).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception("Failed to fetch audio (${resp.code})"))
                }
                val body = resp.body ?: return@withContext Result.failure(Exception("Empty audio stream"))
                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveStemToDevice(
        context: Context,
        jobId: String,
        stem: AudioStemType,
        baseFileName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cached = downloadStemToCache(context, jobId, stem, baseFileName).getOrElse {
            return@withContext Result.failure(it)
        }
        try {
            val outName = "${baseFileName.substringBeforeLast('.')}_${stem.wireValue}.${cached.extension}"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, outName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/DECKKNOB")
                }
                val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(IllegalStateException("MediaStore insert failed"))
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    cached.inputStream().use { it.copyTo(out) }
                }
                Result.success("Saved to Music/DECKKNOB/$outName")
            } else {
                val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                    ?.let { File(it, "DECKKNOB") }
                    ?: File(context.filesDir, "music_studio")
                targetDir.mkdirs()
                val target = File(targetDir, outName)
                cached.copyTo(target, overwrite = true)
                Result.success("Saved to ${target.absolutePath}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildShareIntent(context: Context, file: File, title: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun queryFileMeta(context: Context, uri: Uri): Pair<String, Long> {
        var name = "track.mp3"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    private fun parseError(raw: String?, fallback: String): String {
        if (raw.isNullOrBlank()) return fallback
        return try {
            val json = JSONObject(raw)
            json.optString("error").ifBlank { json.optString("detail").ifBlank { fallback } }
        } catch (_: Exception) {
            fallback
        }
    }
}

private class ProgressFileRequestBody(
    private val file: File,
    private val contentType: MediaType?,
    private val onProgress: (Float) -> Unit
) : RequestBody() {
    override fun contentType(): MediaType? = contentType
    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        val total = file.length().coerceAtLeast(1L)
        val buffer = ByteArray(16 * 1024)
        var uploaded = 0L
        file.inputStream().use { input: InputStream ->
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                sink.write(buffer, 0, read)
                uploaded += read
                onProgress((uploaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
            }
        }
    }
}
