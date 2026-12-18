package com.deckknob.app.data.repository

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.deckknob.app.BuildConfig
import com.deckknob.app.data.model.DemoTrackDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DJTrackRepository @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    companion object {
        const val MAX_UPLOAD_BYTES = 25L * 1024L * 1024L
        val SUPPORTED_EXTENSIONS = setOf("mp3", "wav", "m4a", "aac", "flac", "ogg")
    }

    private fun baseUrl(): String {
        val raw = BuildConfig.BASE_URL.trim()
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    fun streamUrl(trackId: String): String = "${baseUrl()}api/users/dj-tracks/$trackId/stream/"

    suspend fun listTracks(owner: String): Result<List<DemoTrackDto>> = withContext(Dispatchers.IO) {
        try {
            val encoded = java.net.URLEncoder.encode(owner, "UTF-8")
            val req = Request.Builder()
                .url("${baseUrl()}api/users/dj-tracks/?owner=$encoded")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception(parseError(body, "Failed to load DJ tracks (${resp.code})")))
                }
                val arr = JSONObject(body).optJSONArray("tracks")
                val out = mutableListOf<DemoTrackDto>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        out.add(parseTrackJson(arr.getJSONObject(i)))
                    }
                }
                Result.success(out)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadTrack(
        context: Context,
        uri: Uri,
        title: String,
        genre: String = "",
        bpm: Int? = null,
        allowDownload: Boolean = false,
        isPublic: Boolean = true
    ): Result<DemoTrackDto> = withContext(Dispatchers.IO) {
        try {
            val (displayName, sizeBytes) = queryFileMeta(context, uri)
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext.isNotEmpty() && ext !in SUPPORTED_EXTENSIONS) {
                return@withContext Result.failure(IllegalArgumentException("Unsupported audio format '.$ext'"))
            }
            if (sizeBytes > MAX_UPLOAD_BYTES) {
                return@withContext Result.failure(IllegalArgumentException("Audio exceeds 25 MB limit"))
            }
            val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Could not read selected audio file"))
            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Selected audio file is empty"))
            }

            val bodyBuilder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("title", title.trim())
                .addFormDataPart("genre", genre.trim())
                .addFormDataPart("allow_download", allowDownload.toString())
                .addFormDataPart("is_public", isPublic.toString())
                .addFormDataPart(
                    "audio",
                    displayName.ifBlank { "track.mp3" },
                    bytes.toRequestBody(mime.toMediaTypeOrNull())
                )
            if (bpm != null) {
                bodyBuilder.addFormDataPart("bpm", bpm.toString())
            }

            val req = Request.Builder()
                .url("${baseUrl()}api/users/dj-tracks/")
                .post(bodyBuilder.build())
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception(parseError(respBody, "Upload failed (${resp.code})")))
                }
                Result.success(parseTrackJson(JSONObject(respBody)))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updatePermissions(
        trackId: String,
        allowDownload: Boolean? = null,
        isPublic: Boolean? = null
    ): Result<DemoTrackDto> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject()
            if (allowDownload != null) json.put("allow_download", allowDownload)
            if (isPublic != null) json.put("is_public", isPublic)

            val req = Request.Builder()
                .url("${baseUrl()}api/users/dj-tracks/$trackId/")
                .patch(json.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception(parseError(body, "Permission update failed (${resp.code})")))
                }
                Result.success(parseTrackJson(JSONObject(body)))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadTrack(
        context: Context,
        trackId: String,
        title: String,
        format: String = "mp3"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("${baseUrl()}api/users/dj-tracks/$trackId/download/")
                .get()
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    return@withContext Result.failure(Exception(parseError(err, "Download denied (${resp.code})")))
                }
                val bytes = resp.body?.bytes()
                    ?: return@withContext Result.failure(IllegalStateException("Empty download response"))
                val safeTitle = title.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "deckknob_track" }
                val ext = format.ifBlank { "mp3" }
                val fileName = "$safeTitle.$ext"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, "audio/mpeg")
                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/DECKKNOB")
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("Could not create download entry")
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IllegalStateException("Could not write downloaded file")
                } else {
                    val dir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir,
                        "DECKKNOB"
                    ).apply { mkdirs() }
                    File(dir, fileName).writeBytes(bytes)
                }
                Result.success(fileName)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseTrackJson(obj: JSONObject): DemoTrackDto {
        val id = obj.optString("id")
        val fileName = obj.optString("file_name", "track.mp3")
        val ext = fileName.substringAfterLast('.', "mp3").lowercase().ifBlank { "mp3" }
        return DemoTrackDto(
            id = id,
            title = obj.optString("title", "Untitled"),
            audioUrl = streamUrl(id),
            duration = obj.optDouble("duration_sec", 0.0).toInt().coerceAtLeast(1),
            format = ext,
            size = obj.optLong("file_size_bytes", 0L),
            bpm = if (obj.isNull("bpm")) null else obj.optInt("bpm"),
            key = obj.optString("genre").ifBlank { null },
            allowDownload = obj.optBoolean("allow_download", false),
            isProxyTrack = true
        )
    }

    private fun queryFileMeta(context: Context, uri: Uri): Pair<String, Long> {
        var name = "track.mp3"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nIdx >= 0) name = c.getString(nIdx) ?: name
                if (sIdx >= 0) size = c.getLong(sIdx)
            }
        }
        return name to size
    }

    private fun parseError(body: String?, fallback: String): String {
        if (body.isNullOrBlank()) return fallback
        return try {
            val obj = JSONObject(body)
            obj.optString("error").ifBlank { obj.optString("detail", fallback) }
        } catch (_: Exception) {
            fallback
        }
    }
}
