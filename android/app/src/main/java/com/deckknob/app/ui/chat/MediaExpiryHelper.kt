package com.deckknob.app.ui.chat

import com.deckknob.app.data.model.ChatMessageDto
import com.deckknob.app.data.model.GroupMediaDto

enum class ExpiryOption(
    val wireMode: String,
    val durationSeconds: Long,
    val label: String,
    val shortLabel: String,
    val requiresTrustedBackend: Boolean
) {
    NONE("none", 0L, "Normal", "Normal", false),
    VIEW_ONCE("view_once", 0L, "View once", "1x", true),
    AFTER_OPEN_10S("after_open", 10L, "10s after opening", "10s", true),
    AFTER_OPEN_30S("after_open", 30L, "30s after opening", "30s", true),
    AFTER_OPEN_60S("after_open", 60L, "1m after opening", "1m", true),
    AFTER_SEND_1H("after_send", 3600L, "1 hour after sending", "1h", false),
    AFTER_SEND_24H("after_send", 86400L, "24 hours after sending", "24h", false),
    AFTER_SEND_7D("after_send", 604800L, "7 days after sending", "7d", false)
}

object MediaExpiryHelper {

    fun isMessageExpired(message: ChatMessageDto, nowMs: Long = System.currentTimeMillis()): Boolean {
        return when (message.expiryMode) {
            "view_once" -> message.consumed
            "after_open" -> {
                val explicitExpiry = message.expiresAt?.toDate()?.time
                if (explicitExpiry != null) {
                    nowMs >= explicitExpiry
                } else {
                    val openedMs = message.firstOpenedAt?.toDate()?.time
                    openedMs != null && message.expiryDurationSeconds > 0 &&
                        nowMs >= openedMs + message.expiryDurationSeconds * 1000L
                }
            }
            "after_send" -> {
                val explicitExpiry = message.expiresAt?.toDate()?.time
                if (explicitExpiry != null) {
                    nowMs >= explicitExpiry
                } else {
                    val createdMs = message.createdAt?.toDate()?.time
                    createdMs != null && message.expiryDurationSeconds > 0 &&
                        nowMs >= createdMs + message.expiryDurationSeconds * 1000L
                }
            }
            else -> false
        }
    }

    fun isMediaDocExpired(media: GroupMediaDto, nowMs: Long = System.currentTimeMillis()): Boolean {
        return when (media.expiryMode) {
            "view_once" -> media.consumed
            "after_open" -> {
                val explicitExpiry = media.expiresAt?.toDate()?.time
                if (explicitExpiry != null) {
                    nowMs >= explicitExpiry
                } else {
                    val openedMs = media.firstOpenedAt?.toDate()?.time
                    openedMs != null && media.expiryDurationSeconds > 0 &&
                        nowMs >= openedMs + media.expiryDurationSeconds * 1000L
                }
            }
            "after_send" -> {
                val explicitExpiry = media.expiresAt?.toDate()?.time
                if (explicitExpiry != null) {
                    nowMs >= explicitExpiry
                } else {
                    val createdMs = media.createdAt?.toDate()?.time
                    createdMs != null && media.expiryDurationSeconds > 0 &&
                        nowMs >= createdMs + media.expiryDurationSeconds * 1000L
                }
            }
            else -> false
        }
    }

    fun computeExpiryLabel(message: ChatMessageDto, nowMs: Long = System.currentTimeMillis()): String? {
        if (!message.isDisappearing) return null
        if (isMessageExpired(message, nowMs)) {
            return if (message.expiryMode == "view_once") "Opened" else "Expired"
        }
        return when (message.expiryMode) {
            "view_once" -> "View once"
            "after_open" -> {
                val openedMs = message.firstOpenedAt?.toDate()?.time
                if (openedMs == null) {
                    "Disappears ${formatDuration(message.expiryDurationSeconds)} after open"
                } else {
                    val remainingSec = (((message.expiresAt?.toDate()?.time
                        ?: (openedMs + message.expiryDurationSeconds * 1000L)) - nowMs) / 1000L)
                        .coerceAtLeast(0L)
                    "${formatDuration(remainingSec)} left"
                }
            }
            "after_send" -> {
                val targetMs = message.expiresAt?.toDate()?.time
                    ?: message.createdAt?.toDate()?.time?.plus(message.expiryDurationSeconds * 1000L)
                    ?: return "Expiring"
                val remainingSec = ((targetMs - nowMs) / 1000L).coerceAtLeast(0L)
                "${formatDuration(remainingSec)} left"
            }
            else -> null
        }
    }

    fun formatDuration(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        return when {
            s >= 86400L -> "${s / 86400L}d"
            s >= 3600L -> "${s / 3600L}h"
            s >= 60L -> "${s / 60L}m"
            else -> "${s}s"
        }
    }

    fun previewTextForMessageType(messageType: String, expiryMode: String, caption: String): String {
        val isDisappearing = expiryMode == "view_once" || expiryMode == "after_open" || expiryMode == "after_send"
        return when (messageType) {
            "image" -> if (isDisappearing) "Sent a disappearing photo" else if (caption.isNotBlank()) "📷 $caption" else "📷 Photo"
            "video" -> if (isDisappearing) "Sent a disappearing video" else if (caption.isNotBlank()) "🎥 $caption" else "🎥 Video"
            "gif" -> if (caption.isNotBlank()) "GIF • $caption" else "Sent a GIF"
            else -> caption
        }
    }
}
