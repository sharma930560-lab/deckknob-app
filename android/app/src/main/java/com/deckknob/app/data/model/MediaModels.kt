package com.deckknob.app.data.model

import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@IgnoreExtraProperties
data class PostDto(
    val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorAvatar: String = "",
    val authorRole: String = "dj",
    @get:PropertyName("media_url") @set:PropertyName("media_url") var media_url: String = "",
    @get:PropertyName("mediaUrl") @set:PropertyName("mediaUrl") var mediaUrl: String = "",
    @get:PropertyName("media_type") @set:PropertyName("media_type") var media_type: String = "image",
    @get:PropertyName("mediaType") @set:PropertyName("mediaType") var mediaType: String = "image",
    val caption: String = "",
    @get:PropertyName("likes_count") @set:PropertyName("likes_count") var likesCount: Int = 0,
    @get:PropertyName("comments_count") @set:PropertyName("comments_count") var commentsCount: Int = 0,
    val taggedUsers: List<String> = emptyList(),
    val mentionedUsernames: List<String> = emptyList(),
    val music: MusicDto? = null,
    @get:Exclude @set:Exclude var isLiked: Boolean = false,
    @get:Exclude @set:Exclude var isBookmarked: Boolean = false,
    @ServerTimestamp val createdAt: Date? = null,
    @ServerTimestamp val updatedAt: Date? = null
) {
    val displayMediaUrl: String get() = mediaUrl.ifEmpty { media_url }
    val displayMediaType: String get() = mediaType.ifEmpty { media_type }
}

data class MusicDto(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    @get:PropertyName("audio_url") @set:PropertyName("audio_url") var audio_url: String = "",
    @get:PropertyName("audioUrl") @set:PropertyName("audioUrl") var audioUrl: String = "",
    @get:PropertyName("preview_url") @set:PropertyName("preview_url") var preview_url: String = "",
    @get:PropertyName("previewUrl") @set:PropertyName("previewUrl") var previewUrl: String = "",
    @get:PropertyName("start_time") @set:PropertyName("start_time") var start_time: Double = 0.0,
    @get:PropertyName("startTime") @set:PropertyName("startTime") var startTime: Double = 0.0,
    val duration: Double = 15.0,
    val attribution: String = ""
) {
    val displayAudioUrl: String get() = audioUrl.ifEmpty { audio_url.ifEmpty { previewUrl.ifEmpty { preview_url } } }
    val displayTitle: String get() = title.ifEmpty { "Original Sound" }
    val displayArtist: String get() = artist
}

data class ReelCommentDto(
    val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorAvatar: String = "",
    val text: String = "",
    val gifUrl: String = "",
    @ServerTimestamp val createdAt: Date? = null
)

@IgnoreExtraProperties
data class ReelDto(
    val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorAvatar: String = "",
    val authorRole: String = "dj",
    @get:PropertyName("media_url") @set:PropertyName("media_url") var media_url: String = "",
    @get:PropertyName("mediaUrl") @set:PropertyName("mediaUrl") var mediaUrl: String = "",
    @get:PropertyName("media_type") @set:PropertyName("media_type") var media_type: String = "video",
    @get:PropertyName("mediaType") @set:PropertyName("mediaType") var mediaType: String = "video",
    val poster: String = "",
    val caption: String = "",
    @get:PropertyName("duration_seconds") @set:PropertyName("duration_seconds") var durationSeconds: Int = 0,
    @get:PropertyName("likes_count") @set:PropertyName("likes_count") var likesCount: Int = 0,
    @get:PropertyName("comments_count") @set:PropertyName("comments_count") var commentsCount: Int = 0,
    val music: MusicDto? = null,
    @get:Exclude @set:Exclude var isLiked: Boolean = false,
    @get:Exclude @set:Exclude var isBookmarked: Boolean = false,
    @ServerTimestamp val createdAt: Date? = null
) {
    val displayMediaUrl: String get() = mediaUrl.ifEmpty { media_url }
    val displayPoster: String get() = poster.ifEmpty { displayMediaUrl }
}

@IgnoreExtraProperties
data class StoryDto(
    val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorAvatar: String = "",
    @get:PropertyName("media_url") @set:PropertyName("media_url") var media_url: String = "",
    @get:PropertyName("mediaUrl") @set:PropertyName("mediaUrl") var mediaUrl: String = "",
    @get:PropertyName("media_type") @set:PropertyName("media_type") var media_type: String = "image",
    @get:PropertyName("mediaType") @set:PropertyName("mediaType") var mediaType: String = "image",
    val caption: String = "",
    val viewers: List<String> = emptyList(),
    val music: MusicDto? = null,
    val filterName: String = "normal",
    val textOverlay: String = "",
    @ServerTimestamp val createdAt: Date? = null,
    val expiresAt: Date? = null,
    val isArchived: Boolean = false,
    val audience: String = "everyone",
    val hiddenFrom: List<String> = emptyList(),
    val replyPermission: String = "everyone",
    val allowSharing: Boolean = true,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val cropZoom: Float = 1f,
    val cropOffsetX: Float = 0f,
    val cropOffsetY: Float = 0f,
    val rotationDeg: Float = 0f,
    val fitMode: String = "crop",
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val backgroundHex: String = "#09090B",
    val textLayers: List<StoryTextLayer> = emptyList(),
    val drawingPaths: List<StoryDrawingPath> = emptyList(),
    val stickers: List<StorySticker> = emptyList(),
    val likedBy: List<String> = emptyList(),
    val mentionedUserIds: List<String> = emptyList(),
    val isBoomerang: Boolean = false,
    val musicStartMs: Long = 0L,
    val musicEndMs: Long = 15000L,
    val musicVolume: Float = 0.8f,
    val originalAudioVolume: Float = 1.0f,
    val slideGroupId: String = "",
    val slideIndex: Int = 0
) {
    val displayMediaUrl: String get() = mediaUrl.ifEmpty { media_url }
    val displayMediaType: String get() = mediaType.ifEmpty { media_type }
}

@IgnoreExtraProperties
data class EventDto(
    val id: String = "",
    val authorId: String = "",
    val username: String = "",
    val title: String = "",
    val venue: String = "",
    val city: String = "",
    val date: String = "",
    val time: String = "",
    val dateTimeIso: String = "",
    val image: String = "",
    @get:PropertyName("media_url") @set:PropertyName("media_url") var media_url: String = "",
    val description: String = "",
    val url: String = "",
    val ticketUrl: String = "",
    val venueWebsite: String = "",
    val lineup: List<String> = emptyList(),
    val performingDJs: List<String> = emptyList(),
    val attendees: List<String> = emptyList(),
    val status: String = "scheduled",
    @ServerTimestamp val createdAt: Date? = null
) {
    @get:Exclude val bannerImage: String get() = image.ifEmpty { media_url }

    @get:Exclude
    val isExpiredEvent: Boolean
        get() = isExpired()

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (status.equals("expired", ignoreCase = true) || status.equals("trashed", ignoreCase = true)) {
            return true
        }
        val endMillis = parseEventEndMillis(date, time) ?: return false
        return nowMillis > endMillis
    }

    companion object {
        private val DATE_PATTERNS = listOf(
            "MMM dd, yyyy",
            "MMM d, yyyy",
            "MMMM dd, yyyy",
            "MMMM d, yyyy",
            "yyyy-MM-dd",
            "dd/MM/yyyy",
            "MM/dd/yyyy",
            "dd MMM yyyy"
        )
        private val TIME_PATTERNS = listOf(
            "hh:mm a",
            "h:mm a",
            "HH:mm",
            "H:mm"
        )

        fun parseEventEndMillis(dateStr: String, timeStr: String = ""): Long? {
            val trimmedDate = dateStr.trim()
            if (trimmedDate.isEmpty()) return null

            var parsedDate: Date? = null
            for (pattern in DATE_PATTERNS) {
                try {
                    val sdf = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                    parsedDate = sdf.parse(trimmedDate)
                    if (parsedDate != null) break
                } catch (_: Exception) {
                }
            }
            if (parsedDate == null) return null

            val cal = Calendar.getInstance().apply {
                time = parsedDate
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            }

            val trimmedTime = timeStr.trim()
            if (trimmedTime.isNotEmpty()) {
                for (pattern in TIME_PATTERNS) {
                    try {
                        val tf = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                        val parsedTime = tf.parse(trimmedTime)
                        if (parsedTime != null) {
                            val timeCal = Calendar.getInstance().apply { time = parsedTime }
                            cal.set(Calendar.HOUR_OF_DAY, timeCal.get(Calendar.HOUR_OF_DAY))
                            cal.set(Calendar.MINUTE, timeCal.get(Calendar.MINUTE))
                            cal.set(Calendar.SECOND, 59)
                            cal.set(Calendar.MILLISECOND, 999)
                            break
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            return cal.timeInMillis
        }
    }
}
