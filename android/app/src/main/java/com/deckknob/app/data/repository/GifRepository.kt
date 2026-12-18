package com.deckknob.app.data.repository

import com.deckknob.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class GifItem(
    val id: String,
    val title: String,
    val previewUrl: String,
    val fullUrl: String,
    val width: Int = 0,
    val height: Int = 0
)

class MissingGifProviderException(message: String) : IllegalStateException(message)

interface GifProvider {
    val isConfigured: Boolean
    val providerName: String
    suspend fun getTrending(limit: Int = 24): Result<List<GifItem>>
    suspend fun search(query: String, limit: Int = 24): Result<List<GifItem>>
}

@Singleton
class GifRepository @Inject constructor() : GifProvider {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val giphyKey: String
        get() = BuildConfig.GIPHY_API_KEY.trim()

    private val tenorKey: String
        get() = BuildConfig.TENOR_API_KEY.trim()

    override val isConfigured: Boolean
        get() = giphyKey.isNotEmpty() || tenorKey.isNotEmpty()

    override val providerName: String
        get() = when {
            giphyKey.isNotEmpty() -> "GIPHY"
            tenorKey.isNotEmpty() -> "Tenor"
            else -> "None"
        }

    override suspend fun getTrending(limit: Int): Result<List<GifItem>> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                MissingGifProviderException("GIF provider API key is not configured. Set GIPHY_API_KEY or TENOR_API_KEY in gradle.properties.")
            )
        }
        try {
            if (giphyKey.isNotEmpty()) {
                val url = "https://api.giphy.com/v1/gifs/trending?api_key=$giphyKey&limit=$limit&rating=pg-13"
                Result.success(fetchGiphy(url))
            } else {
                val url = "https://tenor.googleapis.com/v2/featured?key=$tenorKey&limit=$limit&media_filter=gif,tinygif"
                Result.success(fetchTenor(url))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun search(query: String, limit: Int): Result<List<GifItem>> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext getTrending(limit)
        if (!isConfigured) {
            return@withContext Result.failure(
                MissingGifProviderException("GIF provider API key is not configured. Set GIPHY_API_KEY or TENOR_API_KEY in gradle.properties.")
            )
        }
        try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            if (giphyKey.isNotEmpty()) {
                val url = "https://api.giphy.com/v1/gifs/search?api_key=$giphyKey&q=$encoded&limit=$limit&rating=pg-13"
                Result.success(fetchGiphy(url))
            } else {
                val url = "https://tenor.googleapis.com/v2/search?key=$tenorKey&q=$encoded&limit=$limit&media_filter=gif,tinygif"
                Result.success(fetchTenor(url))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchGiphy(url: String): List<GifItem> {
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("GIPHY HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            return parseGiphyJson(body)
        }
    }

    private fun fetchTenor(url: String): List<GifItem> {
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Tenor HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            return parseTenorJson(body)
        }
    }

    companion object {
        fun parseGiphyJson(raw: String): List<GifItem> {
            if (raw.isBlank()) return emptyList()
            val root = JSONObject(raw)
            val data = root.optJSONArray("data") ?: return emptyList()
            val out = mutableListOf<GifItem>()
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val images = item.optJSONObject("images") ?: continue
                val original = images.optJSONObject("original") ?: continue
                val preview = images.optJSONObject("fixed_width_small") ?: images.optJSONObject("fixed_width") ?: original
                val fullUrl = original.optString("url")
                val previewUrl = preview.optString("url").ifBlank { fullUrl }
                if (fullUrl.isNotBlank()) {
                    out.add(
                        GifItem(
                            id = item.optString("id"),
                            title = item.optString("title"),
                            previewUrl = previewUrl,
                            fullUrl = fullUrl,
                            width = original.optString("width").toIntOrNull() ?: 0,
                            height = original.optString("height").toIntOrNull() ?: 0
                        )
                    )
                }
            }
            return out
        }

        fun parseTenorJson(raw: String): List<GifItem> {
            if (raw.isBlank()) return emptyList()
            val root = JSONObject(raw)
            val results = root.optJSONArray("results") ?: return emptyList()
            val out = mutableListOf<GifItem>()
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val formats = item.optJSONObject("media_formats") ?: continue
                val gif = formats.optJSONObject("gif") ?: continue
                val tiny = formats.optJSONObject("tinygif") ?: gif
                val fullUrl = gif.optString("url")
                val previewUrl = tiny.optString("url").ifBlank { fullUrl }
                val dims = gif.optJSONArray("dims")
                if (fullUrl.isNotBlank()) {
                    out.add(
                        GifItem(
                            id = item.optString("id"),
                            title = item.optString("content_description"),
                            previewUrl = previewUrl,
                            fullUrl = fullUrl,
                            width = dims?.optInt(0) ?: 0,
                            height = dims?.optInt(1) ?: 0
                        )
                    )
                }
            }
            return out
        }
    }
}
