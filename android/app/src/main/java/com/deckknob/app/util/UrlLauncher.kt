package com.deckknob.app.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object UrlLauncher {

    object Platform {
        const val GENERIC = "generic"
        const val INSTAGRAM = "instagram"
        const val SOUNDCLOUD = "soundcloud"
        const val SPOTIFY = "spotify"
        const val YOUTUBE = "youtube"
        const val FACEBOOK = "facebook"
        const val TWITTER = "twitter"
    }

    private val ALLOWED_SCHEMES = setOf("http", "https")
    private val REJECTED_SCHEMES = setOf(
        "javascript", "file", "data", "content", "intent", "about", "vbscript", "tel", "sms"
    )

    private fun encodeHandleSegment(handle: String): String {
        return URLEncoder.encode(handle, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%40", "@")
    }

    /**
     * Normalizes a raw URL or handle into a safe, valid HTTPS/HTTP URL.
     * Supports:
     * - "https://example.com"
     * - "http://example.com"
     * - "www.example.com" -> "https://www.example.com"
     * - "@handle" or "handle" (with platform context) -> canonical profile URL
     */
    fun normalizeUrl(rawInput: String?, platformContext: String? = null): String? {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val lower = trimmed.lowercase()

        // Block dangerous / untrusted schemes
        for (scheme in REJECTED_SCHEMES) {
            if (lower.startsWith("$scheme:")) return null
        }

        // Reject any other non-http(s) explicit scheme (e.g., custom://)
        val schemeMatch = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            if (scheme !in ALLOWED_SCHEMES) return null
        }

        // Handle platform handles e.g. "@username" or "username"
        if (platformContext != null && platformContext != Platform.GENERIC &&
            !trimmed.contains("://") && !trimmed.contains(".")
        ) {
            val handle = trimmed.removePrefix("@").trim().trim('/')
            if (handle.isEmpty() || handle.contains(" ") || handle.contains("..")) return null
            val encoded = encodeHandleSegment(handle)
            return when (platformContext.lowercase()) {
                Platform.INSTAGRAM -> "https://instagram.com/$encoded"
                Platform.SOUNDCLOUD -> "https://soundcloud.com/$encoded"
                Platform.SPOTIFY -> "https://open.spotify.com/artist/$encoded"
                Platform.YOUTUBE -> "https://youtube.com/@$encoded"
                Platform.FACEBOOK -> "https://facebook.com/$encoded"
                Platform.TWITTER, "x" -> "https://x.com/$encoded"
                else -> null
            }
        }

        // Standardize protocol for domain-style inputs (e.g., "example.com" or "instagram.com/dj")
        val withScheme = if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            "https://$trimmed"
        } else {
            trimmed
        }

        if (withScheme.contains(" ")) return null

        return try {
            val javaUri = URI(withScheme)
            val scheme = javaUri.scheme?.lowercase()
            val host = javaUri.host
            if (scheme in ALLOWED_SCHEMES && !host.isNullOrBlank() && host.contains(".")) {
                withScheme
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun preferredPackageForUrl(url: String, platformContext: String?): String? {
        val lower = url.lowercase()
        return when {
            platformContext == Platform.INSTAGRAM || lower.contains("instagram.com") -> "com.instagram.android"
            platformContext == Platform.YOUTUBE || lower.contains("youtube.com") || lower.contains("youtu.be") -> "com.google.android.youtube"
            platformContext == Platform.SOUNDCLOUD || lower.contains("soundcloud.com") -> "com.soundcloud.android"
            platformContext == Platform.SPOTIFY || lower.contains("spotify.com") -> "com.spotify.music"
            else -> null
        }
    }

    /**
     * Safely opens a normalized URL using Android Intent.
     * Tries the relevant installed app first when available, falling back to the default browser.
     */
    fun openUrl(
        context: Context,
        rawUrl: String?,
        platformContext: String? = null,
        launcher: ((Intent) -> Unit)? = null
    ): Boolean {
        val safeUrl = normalizeUrl(rawUrl, platformContext)
        if (safeUrl == null) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.UI, "Blocked opening invalid or unsafe URL")
            if (launcher == null) {
                Toast.makeText(context, "Invalid or unsupported link.", Toast.LENGTH_SHORT).show()
            }
            return false
        }

        val uri = Uri.parse(safeUrl)
        val dispatch: (Intent) -> Unit = launcher ?: { intent -> context.startActivity(intent) }

        val preferredPkg = preferredPackageForUrl(safeUrl, platformContext)
        if (preferredPkg != null) {
            val appIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(preferredPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                dispatch(appIntent)
                DeckKnobLogger.i(DeckKnobLogger.Tag.UI, "Opened URL in target app: $preferredPkg")
                return true
            } catch (_: ActivityNotFoundException) {
                // Target app not installed — fall back to browser below
            } catch (_: Exception) {
                // Fall back to browser below
            }
        }

        return try {
            val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            dispatch(browserIntent)
            DeckKnobLogger.i(DeckKnobLogger.Tag.UI, "Opened URL in browser fallback")
            true
        } catch (_: ActivityNotFoundException) {
            DeckKnobLogger.w(DeckKnobLogger.Tag.UI, "No browser or app found to open URL")
            if (launcher == null) {
                Toast.makeText(context, "No browser or app available to open this link.", Toast.LENGTH_SHORT).show()
            }
            false
        } catch (e: Exception) {
            DeckKnobLogger.e(DeckKnobLogger.Tag.UI, "Unexpected error launching URL: ${e.message}", e)
            if (launcher == null) {
                Toast.makeText(context, "Unable to open link.", Toast.LENGTH_SHORT).show()
            }
            false
        }
    }
}
