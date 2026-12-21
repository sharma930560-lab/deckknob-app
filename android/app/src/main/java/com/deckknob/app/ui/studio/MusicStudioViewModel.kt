package com.deckknob.app.ui.studio

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.deckknob.app.data.model.AudioStemType
import com.deckknob.app.data.model.MusicStudioJobDto
import com.deckknob.app.data.repository.MusicStudioRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MusicStudioViewModel @Inject constructor(
    private val repository: MusicStudioRepository,
    @ApplicationContext private val appContext: Context,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    var jobs by mutableStateOf<List<MusicStudioJobDto>>(emptyList())
    var activeJob by mutableStateOf<MusicStudioJobDto?>(null)
    var isLoadingJobs by mutableStateOf(false)
    var isUploading by mutableStateOf(false)
    var uploadProgress by mutableFloatStateOf(0f)
    var statusMessage by mutableStateOf<String?>(null)
    var errorMessage by mutableStateOf<String?>(null)

    // Last selected URI for upload retry
    private var lastUploadUri: Uri? = null
    var canRetryUpload by mutableStateOf(false)

    // Audio Player state (Media3 single-session)
    var activeStem by mutableStateOf(
        AudioStemType.entries.firstOrNull { it.wireValue == savedStateHandle.get<String>("active_stem") }
            ?: AudioStemType.ORIGINAL
    )
    var isPlaying by mutableStateOf(false)
    var currentPositionMs by mutableLongStateOf(0L)
    var playerDurationMs by mutableLongStateOf(0L)
    var volume by mutableFloatStateOf(1f)
    var isRepeatEnabled by mutableStateOf(false)
    var isPreparingAudio by mutableStateOf(false)

    private var exoPlayer: ExoPlayer? = null
    private var pollJob: Job? = null
    private var progressTickJob: Job? = null

    init {
        refreshJobs()
    }

    fun refreshJobs() {
        viewModelScope.launch {
            isLoadingJobs = true
            errorMessage = null
            repository.listJobs().onSuccess { list ->
                jobs = list
                val savedId = savedStateHandle.get<String>("active_job_id")
                if (activeJob == null && list.isNotEmpty()) {
                    activeJob = list.firstOrNull { it.id == savedId } ?: list.first()
                } else if (activeJob != null) {
                    activeJob = list.firstOrNull { it.id == activeJob?.id } ?: activeJob
                }
                activeJob?.let { savedStateHandle["active_job_id"] = it.id }
                val current = activeJob
                if (current != null && current.isProcessing) {
                    startPolling(current.id)
                }
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to connect to Music Studio server"
            }
            isLoadingJobs = false
        }
    }

    fun selectJob(job: MusicStudioJobDto) {
        stopPlayback()
        activeJob = job
        activeStem = AudioStemType.ORIGINAL
        savedStateHandle["active_job_id"] = job.id
        savedStateHandle["active_stem"] = AudioStemType.ORIGINAL.wireValue
        errorMessage = null
        if (job.isProcessing) {
            startPolling(job.id)
        } else {
            pollJob?.cancel()
        }
    }

    fun uploadAudio(context: Context, uri: Uri, actionMode: String = "analyze") {
        if (isUploading) return
        lastUploadUri = uri
        canRetryUpload = true
        viewModelScope.launch {
            isUploading = true
            uploadProgress = 0f
            errorMessage = null
            statusMessage = "Uploading audio..."
            repository.uploadAudio(context, uri, actionMode) { pct ->
                uploadProgress = pct
            }.onSuccess { created ->
                canRetryUpload = false
                upsertJob(created)
                activeJob = created
                activeStem = AudioStemType.ORIGINAL
                savedStateHandle["active_job_id"] = created.id
                savedStateHandle["active_stem"] = AudioStemType.ORIGINAL.wireValue
                statusMessage = if (created.deduplicated) "Reopened existing analysis for this track" else "Upload complete. Processing..."
                if (created.isProcessing) {
                    startPolling(created.id)
                }
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Upload failed"
                statusMessage = null
            }
            isUploading = false
        }
    }

    fun retryLastUpload(context: Context) {
        val uri = lastUploadUri ?: return
        uploadAudio(context, uri)
    }

    fun extractVocals() {
        val job = activeJob ?: return
        startSeparation(job.id, "vocals")
    }

    fun extractInstrumental() {
        val job = activeJob ?: return
        startSeparation(job.id, "instrumental")
    }

    private fun startSeparation(jobId: String, mode: String) {
        viewModelScope.launch {
            errorMessage = null
            statusMessage = "Starting $mode extraction..."
            repository.startSeparation(jobId, mode).onSuccess { updated ->
                upsertJob(updated)
                activeJob = updated
                if (updated.isProcessing) {
                    startPolling(updated.id)
                } else {
                    statusMessage = "$mode ready"
                }
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Could not start separation"
                statusMessage = null
            }
        }
    }

    fun cancelActiveJob() {
        val job = activeJob ?: return
        viewModelScope.launch {
            repository.cancelJob(job.id).onSuccess { updated ->
                upsertJob(updated)
                activeJob = updated
                if (!updated.isProcessing) {
                    pollJob?.cancel()
                }
                statusMessage = when {
                    updated.status == "cancelled" -> "Processing cancelled"
                    updated.isCompleted -> updated.stageMessage
                    else -> updated.stageMessage.ifBlank { "Cancelling..." }
                }
            }.onFailure { err ->
                errorMessage = err.localizedMessage
            }
        }
    }

    fun retryActiveJob() {
        val job = activeJob ?: return
        viewModelScope.launch {
            errorMessage = null
            repository.retryJob(job.id).onSuccess { updated ->
                upsertJob(updated)
                activeJob = updated
                startPolling(updated.id)
            }.onFailure { err ->
                errorMessage = err.localizedMessage
            }
        }
    }

    fun deleteJob(job: MusicStudioJobDto) {
        viewModelScope.launch {
            if (activeJob?.id == job.id) {
                stopPlayback()
            }
            repository.deleteJob(job.id).onSuccess {
                jobs = jobs.filterNot { it.id == job.id }
                if (activeJob?.id == job.id) {
                    activeJob = jobs.firstOrNull()
                }
                statusMessage = "Deleted ${job.fileName}"
            }.onFailure { err ->
                errorMessage = err.localizedMessage
            }
        }
    }

    private fun startPolling(jobId: String) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            var delayMs = 700L
            var consecutiveErrors = 0
            while (isActive) {
                delay(delayMs)
                val res = repository.getJob(jobId)
                res.onSuccess { updated ->
                    consecutiveErrors = 0
                    delayMs = (delayMs * 3L / 2L).coerceAtMost(3000L)
                    upsertJob(updated)
                    if (activeJob?.id == updated.id) {
                        activeJob = updated
                    }
                    if (!updated.isProcessing) {
                        statusMessage = if (updated.isCompleted) updated.stageMessage else null
                        if (updated.status == "failed" && updated.errorMessage.isNotBlank()) {
                            errorMessage = updated.errorMessage
                        }
                        pollJob?.cancel()
                    }
                }.onFailure { err ->
                    consecutiveErrors++
                    if (consecutiveErrors >= 3) {
                        errorMessage = err.localizedMessage ?: "Lost connection while polling job"
                        pollJob?.cancel()
                    } else {
                        delayMs = (delayMs * 2L).coerceAtMost(5000L)
                    }
                }
            }
        }
    }

    private fun upsertJob(job: MusicStudioJobDto) {
        val idx = jobs.indexOfFirst { it.id == job.id }
        jobs = if (idx >= 0) {
            jobs.toMutableList().apply { set(idx, job) }
        } else {
            listOf(job) + jobs
        }
    }

    // ── Single-session Media3 Audio Player ─────────────────────────────────

    private fun ensurePlayer(): ExoPlayer {
        val existing = exoPlayer
        if (existing != null) return existing
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        return ExoPlayer.Builder(appContext)
            .setAudioAttributes(audioAttrs, true)
            .build().also { player ->
            player.volume = volume
            player.repeatMode = if (isRepeatEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            player.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        playerDurationMs = player.duration.coerceAtLeast(0L)
                    } else if (playbackState == Player.STATE_ENDED && !isRepeatEnabled) {
                        isPlaying = false
                        currentPositionMs = 0L
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    isPlaying = false
                    isPreparingAudio = false
                    errorMessage = error.localizedMessage ?: "Audio playback error on this device"
                }
            })
            exoPlayer = player
        }
    }

    fun playOrSwitchStem(stem: AudioStemType) {
        val job = activeJob ?: return
        if (stem == AudioStemType.VOCALS && !job.vocalsReady) return
        if (stem == AudioStemType.INSTRUMENTAL && !job.instrumentalReady) return

        val resumePos = if (activeStem != stem) currentPositionMs else 0L
        activeStem = stem
        savedStateHandle["active_stem"] = stem.wireValue
        viewModelScope.launch {
            isPreparingAudio = true
            repository.downloadStemToCache(appContext, job.id, stem, job.fileName).onSuccess { file ->
                val player = ensurePlayer()
                player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                player.prepare()
                if (resumePos > 0L) player.seekTo(resumePos)
                player.playWhenReady = true
                startProgressTicker()
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Audio playback failed"
            }
            isPreparingAudio = false
        }
    }

    fun togglePlayPause() {
        val player = exoPlayer
        if (player == null || player.mediaItemCount == 0) {
            playOrSwitchStem(activeStem)
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
            startProgressTicker()
        }
    }

    fun seekTo(positionMs: Long) {
        exoPlayer?.seekTo(positionMs.coerceAtLeast(0L))
        currentPositionMs = positionMs.coerceAtLeast(0L)
    }

    fun updateVolume(newVol: Float) {
        val clamped = newVol.coerceIn(0f, 1f)
        volume = clamped
        exoPlayer?.volume = clamped
    }

    fun toggleRepeat() {
        isRepeatEnabled = !isRepeatEnabled
        exoPlayer?.repeatMode = if (isRepeatEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun pauseOnBackground() {
        exoPlayer?.pause()
    }

    fun stopPlayback() {
        progressTickJob?.cancel()
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        isPlaying = false
        currentPositionMs = 0L
        playerDurationMs = 0L
    }

    private fun startProgressTicker() {
        progressTickJob?.cancel()
        progressTickJob = viewModelScope.launch {
            while (isActive) {
                exoPlayer?.let { p ->
                    currentPositionMs = p.currentPosition.coerceAtLeast(0L)
                    if (p.duration > 0L) playerDurationMs = p.duration
                }
                delay(250L)
            }
        }
    }

    fun saveStemToDevice(context: Context, stem: AudioStemType) {
        val job = activeJob ?: return
        viewModelScope.launch {
            repository.saveStemToDevice(context, job.id, stem, job.fileName).onSuccess { msg ->
                statusMessage = msg
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Save failed"
            }
        }
    }

    fun shareStem(context: Context, stem: AudioStemType) {
        val job = activeJob ?: return
        viewModelScope.launch {
            repository.downloadStemToCache(context, job.id, stem, job.fileName).onSuccess { file ->
                try {
                    val intent = repository.buildShareIntent(context, file, "${job.fileName} (${stem.label})")
                    val chooser = Intent.createChooser(intent, "Share ${stem.label}")
                    if (context !is Activity) {
                        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                } catch (e: Exception) {
                    errorMessage = e.localizedMessage ?: "No app available to share audio on this device"
                }
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Share failed"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        pollJob?.cancel()
        progressTickJob?.cancel()
        exoPlayer?.release()
        exoPlayer = null
    }
}
