package com.deckknob.app.data.model

import android.net.Uri
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date
import java.util.UUID

enum class StoryAudienceType(val wireValue: String, val label: String) {
    EVERYONE("everyone", "Everyone"),
    FOLLOWERS("followers", "Followers"),
    CLOSE_FRIENDS("close_friends", "Close Friends")
}

enum class StoryMentionPermission(val wireValue: String, val label: String) {
    EVERYONE("everyone", "Everyone"),
    FOLLOWING("following", "People I Follow"),
    NOBODY("nobody", "Nobody")
}

enum class StoryReplyPermission(val wireValue: String, val label: String) {
    EVERYONE("everyone", "Everyone"),
    FOLLOWERS("followers", "Followers"),
    OFF("off", "Off")
}

@IgnoreExtraProperties
data class StoryPoint(
    val x: Float = 0f,
    val y: Float = 0f
)

@IgnoreExtraProperties
data class StoryDrawingPath(
    val id: String = UUID.randomUUID().toString(),
    val points: List<StoryPoint> = emptyList(),
    val colorHex: String = "#DFE104",
    val strokeWidth: Float = 8f,
    val isHighlighter: Boolean = false,
    val isEraser: Boolean = false
)

@IgnoreExtraProperties
data class StoryTextLayer(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    val fontFamily: String = "default", // default, serif, mono, display
    val fontSizeSp: Float = 24f,
    val colorHex: String = "#FFFFFF",
    val backgroundHex: String = "#000000",
    val highlightStyle: String = "translucent", // none, solid, translucent, outline
    val alignment: String = "center", // start, center, end
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val hasShadow: Boolean = true,
    val animationPreset: String = "none", // none, fade, pulse, slide
    val offsetX: Float = 0.5f,
    val offsetY: Float = 0.45f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f
)

enum class StoryStickerType(val wireValue: String, val label: String) {
    MENTION("mention", "@Mention"),
    POLL("poll", "Poll"),
    QUIZ("quiz", "Quiz"),
    QUESTION("question", "Questions"),
    EMOJI_SLIDER("emoji_slider", "Emoji Slider"),
    COUNTDOWN("countdown", "Countdown"),
    ADD_YOURS("add_yours", "Add Yours"),
    LINK("link", "Link"),
    LOCATION("location", "Location"),
    HASHTAG("hashtag", "#Hashtag"),
    TIME("time", "Time"),
    DATE("date", "Date"),
    GIF("gif", "GIF"),
    EMOJI("emoji", "Emoji"),
    MUSIC("music", "Music"),
    CUSTOM_IMAGE("custom_image", "Photo Sticker")
}

@IgnoreExtraProperties
data class StorySticker(
    val id: String = UUID.randomUUID().toString(),
    val type: String = StoryStickerType.EMOJI.wireValue,
    val offsetX: Float = 0.5f,
    val offsetY: Float = 0.5f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val label: String = "",
    val secondaryText: String = "",
    val accentColorHex: String = "#DFE104",
    val mentionedUserId: String = "",
    val mentionedUsername: String = "",
    val mentionedDisplayName: String = "",
    val mentionedAvatar: String = "",
    val questionPrompt: String = "",
    val options: List<String> = emptyList(),
    val correctOptionIndex: Int = 0,
    val emoji: String = "🔥",
    val targetTimestampMs: Long = 0L,
    val linkUrl: String = "",
    val gifUrl: String = "",
    val customImageUrl: String = ""
)

@IgnoreExtraProperties
data class StoryMentionRecord(
    val mentionId: String = "",
    val storyId: String = "",
    val authorId: String = "",
    val mentionedUserId: String = "",
    val usernameSnapshot: String = "",
    val displayNameSnapshot: String = "",
    val stickerId: String = "",
    val offsetX: Float = 0.5f,
    val offsetY: Float = 0.5f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    @ServerTimestamp val createdAt: Date? = null
)

@IgnoreExtraProperties
data class StoryStickerResponse(
    val id: String = "",
    val storyId: String = "",
    val stickerId: String = "",
    val stickerType: String = "",
    val responderUid: String = "",
    val responderUsername: String = "",
    val responderAvatar: String = "",
    val selectedOptionIndex: Int = -1,
    val textResponse: String = "",
    val sliderValue: Float = 0f,
    @ServerTimestamp val createdAt: Date? = null
)

@IgnoreExtraProperties
data class StoryViewerRecord(
    val uid: String = "",
    val username: String = "",
    val displayName: String = "",
    val avatar: String = "",
    val liked: Boolean = false,
    val reactionEmoji: String = "",
    @ServerTimestamp val viewedAt: Date? = null
)

@IgnoreExtraProperties
data class StoryHighlightDto(
    val id: String = "",
    val ownerId: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val storyIds: List<String> = emptyList(),
    val orderIndex: Int = 0,
    @ServerTimestamp val createdAt: Date? = null,
    @ServerTimestamp val updatedAt: Date? = null
)

data class StoryUserGroup(
    val authorId: String,
    val authorUsername: String,
    val authorAvatar: String,
    val stories: List<StoryDto>,
    val hasUnseen: Boolean,
    val hasCloseFriends: Boolean,
    val latestTimestampMs: Long
)

data class StoryInsightsSummary(
    val totalViews: Int = 0,
    val uniqueViewers: Int = 0,
    val likesCount: Int = 0,
    val reactionsCount: Int = 0,
    val repliesCount: Int = 0,
    val stickerResponseCount: Int = 0,
    val viewers: List<StoryViewerRecord> = emptyList(),
    val responsesBySticker: Map<String, List<StoryStickerResponse>> = emptyMap()
)

data class StorySlideDraft(
    val id: String = UUID.randomUUID().toString(),
    @get:Exclude val mediaUri: Uri? = null,
    val mediaType: String = "image",
    val filterName: String = "normal",
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val cropZoom: Float = 1f,
    val cropOffsetX: Float = 0f,
    val cropOffsetY: Float = 0f,
    val rotationDeg: Float = 0f,
    val fitMode: String = "crop", // crop, fit
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 15000L,
    val backgroundHex: String = "#09090B",
    val textLayers: List<StoryTextLayer> = emptyList(),
    val drawingPaths: List<StoryDrawingPath> = emptyList(),
    val stickers: List<StorySticker> = emptyList(),
    val music: MusicDto? = null,
    val musicStartMs: Long = 0L,
    val musicEndMs: Long = 15000L,
    val musicVolume: Float = 0.8f,
    val originalAudioVolume: Float = 1.0f,
    val caption: String = "",
    val isBoomerang: Boolean = false
)
