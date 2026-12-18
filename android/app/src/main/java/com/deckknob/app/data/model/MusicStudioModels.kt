package com.deckknob.app.data.model

import com.google.gson.annotations.SerializedName

enum class AudioStemType(val wireValue: String, val label: String) {
    ORIGINAL("original", "Original"),
    VOCALS("vocals", "Vocals Only"),
    INSTRUMENTAL("instrumental", "Instrumental Only")
}

data class MusicStudioJobDto(
    val id: String = "",
    @SerializedName("file_name") val fileName: String = "",
    @SerializedName("file_size_bytes") val fileSizeBytes: Long = 0L,
    @SerializedName("mime_type") val mimeType: String = "",
    @SerializedName("content_sha256") val contentSha256: String = "",
    val status: String = "queued",
    val progress: Int = 0,
    @SerializedName("stage_message") val stageMessage: String = "",
    @SerializedName("error_message") val errorMessage: String = "",
    @SerializedName("action_mode") val actionMode: String = "analyze",
    @SerializedName("vocals_ready") val vocalsReady: Boolean = false,
    @SerializedName("vocals_size_bytes") val vocalsSizeBytes: Long = 0L,
    @SerializedName("instrumental_ready") val instrumentalReady: Boolean = false,
    @SerializedName("instrumental_size_bytes") val instrumentalSizeBytes: Long = 0L,
    @SerializedName("duration_sec") val durationSec: Double = 0.0,
    @SerializedName("sample_rate") val sampleRate: Int = 0,
    val channels: Int = 0,
    @SerializedName("detected_key") val detectedKey: String = "",
    @SerializedName("root_note") val rootNote: String = "",
    @SerializedName("scale_type") val scaleType: String = "",
    @SerializedName("key_confidence") val keyConfidence: Double = 0.0,
    @SerializedName("key_status") val keyStatus: String = "unavailable",
    @SerializedName("key_notes") val keyNotes: String = "",
    val bpm: Double = 0.0,
    @SerializedName("bpm_confidence") val bpmConfidence: Double = 0.0,
    @SerializedName("time_signature") val timeSignature: String = "Uncertain",
    @SerializedName("chord_progression") val chordProgression: List<String> = emptyList(),
    @SerializedName("waveform_peaks") val waveformPeaks: List<Float> = emptyList(),
    @SerializedName("analysis_duration_ms") val analysisDurationMs: Int = 0,
    @SerializedName("separation_duration_ms") val separationDurationMs: Int = 0,
    @SerializedName("peak_memory_mb") val peakMemoryMb: Double = 0.0,
    @SerializedName("created_at") val createdAt: String = "",
    @SerializedName("updated_at") val updatedAt: String = "",
    val deduplicated: Boolean = false
) {
    val isProcessing: Boolean
        get() = status in setOf("queued", "analyzing", "separating_vocals", "separating_instrumental")

    val isCompleted: Boolean
        get() = status == "completed"

    val isFailedOrCancelled: Boolean
        get() = status == "failed" || status == "cancelled"
}

data class MusicStudioJobListResponse(
    val jobs: List<MusicStudioJobDto> = emptyList()
)

data class MusicStudioSeparateRequest(
    val mode: String
)

fun formatStudioDuration(durationSec: Double): String {
    val totalSec = durationSec.toInt().coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return "%d:%02d".format(mins, secs)
}

fun formatStudioDurationMs(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).toInt().coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return "%d:%02d".format(mins, secs)
}

fun formatStudioBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    return "%.2f MB".format(mb)
}
