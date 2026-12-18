package com.deckknob.app.ui.studio

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.deckknob.app.data.model.AudioStemType
import com.deckknob.app.data.model.MusicStudioJobDto
import com.deckknob.app.data.model.formatStudioBytes
import com.deckknob.app.data.model.formatStudioDuration
import com.deckknob.app.data.model.formatStudioDurationMs
import com.deckknob.app.ui.theme.DeckKnobBlack
import com.deckknob.app.ui.theme.DeckKnobYellow
import kotlin.math.roundToInt

@Composable
fun MusicStudioScreen(
    viewModel: MusicStudioViewModel = hiltViewModel(),
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.pauseOnBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.uploadAudio(context, uri)
        }
    }

    MusicStudioContent(
        jobs = viewModel.jobs,
        activeJob = viewModel.activeJob,
        isLoadingJobs = viewModel.isLoadingJobs,
        isUploading = viewModel.isUploading,
        uploadProgress = viewModel.uploadProgress,
        canRetryUpload = viewModel.canRetryUpload,
        statusMessage = viewModel.statusMessage,
        errorMessage = viewModel.errorMessage,
        activeStem = viewModel.activeStem,
        isPlaying = viewModel.isPlaying,
        isPreparingAudio = viewModel.isPreparingAudio,
        currentPositionMs = viewModel.currentPositionMs,
        playerDurationMs = viewModel.playerDurationMs,
        volume = viewModel.volume,
        isRepeatEnabled = viewModel.isRepeatEnabled,
        onBack = {
            viewModel.stopPlayback()
            onBack()
        },
        onRefresh = { viewModel.refreshJobs() },
        onUploadClick = {
            try {
                audioPicker.launch(arrayOf("audio/*"))
            } catch (_: ActivityNotFoundException) {
                viewModel.errorMessage = "No file picker app available on this device"
            }
        },
        onRetryUpload = { viewModel.retryLastUpload(context) },
        onSelectJob = { viewModel.selectJob(it) },
        onDeleteJob = { viewModel.deleteJob(it) },
        onExtractVocals = { viewModel.extractVocals() },
        onExtractInstrumental = { viewModel.extractInstrumental() },
        onCancelProcessing = { viewModel.cancelActiveJob() },
        onRetryProcessing = { viewModel.retryActiveJob() },
        onSelectStem = { viewModel.playOrSwitchStem(it) },
        onTogglePlayPause = { viewModel.togglePlayPause() },
        onSeekTo = { viewModel.seekTo(it) },
        onVolumeChange = { viewModel.updateVolume(it) },
        onToggleRepeat = { viewModel.toggleRepeat() },
        onSaveStem = { viewModel.saveStemToDevice(context, it) },
        onShareStem = { viewModel.shareStem(context, it) }
    )
}

@Composable
fun MusicStudioContent(
    jobs: List<MusicStudioJobDto>,
    activeJob: MusicStudioJobDto?,
    isLoadingJobs: Boolean,
    isUploading: Boolean,
    uploadProgress: Float,
    canRetryUpload: Boolean = false,
    statusMessage: String?,
    errorMessage: String?,
    activeStem: AudioStemType,
    isPlaying: Boolean,
    isPreparingAudio: Boolean,
    currentPositionMs: Long,
    playerDurationMs: Long,
    volume: Float,
    isRepeatEnabled: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onUploadClick: () -> Unit,
    onRetryUpload: () -> Unit,
    onSelectJob: (MusicStudioJobDto) -> Unit,
    onDeleteJob: (MusicStudioJobDto) -> Unit,
    onExtractVocals: () -> Unit,
    onExtractInstrumental: () -> Unit,
    onCancelProcessing: () -> Unit,
    onRetryProcessing: () -> Unit,
    onSelectStem: (AudioStemType) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleRepeat: () -> Unit,
    onSaveStem: (AudioStemType) -> Unit,
    onShareStem: (AudioStemType) -> Unit
) {
    Scaffold(
        containerColor = Color(0xFF0A0A0C),
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column {
                        Text("Music Studio", color = Color.White, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        Text("Local Key, BPM & Demucs Stems", color = DeckKnobYellow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(color = Color(0xFF18181B), shape = RoundedCornerShape(10.dp)) {
                        Text("₹0 Local", color = Color(0xFF22C55E), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
            // Upload Music CTA
            item {
                Button(
                    onClick = onUploadClick,
                    enabled = !isUploading,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = DeckKnobBlack)
                ) {
                    Icon(Icons.Default.AudioFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Upload Music (MP3, WAV, M4A, FLAC, OGG)", fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
            }

            // Upload progress
            if (isUploading) {
                item {
                    Surface(color = Color(0xFF141418), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Uploading audio... ${(uploadProgress * 100).roundToInt()}%", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            LinearProgressIndicator(
                                progress = { uploadProgress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = DeckKnobYellow,
                                trackColor = Color(0xFF27272A)
                            )
                        }
                    }
                }
            }

            // Status & Error banners
            if (!statusMessage.isNullOrBlank()) {
                item {
                    Surface(color = Color(0xFF1A2E1A), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(statusMessage, color = Color(0xFF86EFAC), fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                item {
                    Surface(color = Color(0xFF2E1414), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(errorMessage, color = Color(0xFFFCA5A5), fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                if (activeJob?.isFailedOrCancelled == true) onRetryProcessing()
                                else if (canRetryUpload) onRetryUpload()
                                else onRefresh()
                            }) {
                                Text("Retry", color = DeckKnobYellow, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Active Track Section
            if (activeJob != null) {
                item {
                    ActiveTrackPlayerCard(
                        job = activeJob,
                        activeStem = activeStem,
                        isPlaying = isPlaying,
                        isPreparingAudio = isPreparingAudio,
                        currentPositionMs = currentPositionMs,
                        playerDurationMs = playerDurationMs,
                        volume = volume,
                        isRepeatEnabled = isRepeatEnabled,
                        onSelectStem = onSelectStem,
                        onTogglePlayPause = onTogglePlayPause,
                        onSeekTo = onSeekTo,
                        onVolumeChange = onVolumeChange,
                        onToggleRepeat = onToggleRepeat,
                        onCancelProcessing = onCancelProcessing,
                        onRetryProcessing = onRetryProcessing
                    )
                }

                // Musical Analysis Results
                item {
                    MusicalAnalysisCard(job = activeJob)
                }

                // Vocal Separation — Two Independent Options
                item {
                    VocalSeparationCard(
                        job = activeJob,
                        onExtractVocals = onExtractVocals,
                        onExtractInstrumental = onExtractInstrumental,
                        onCancel = onCancelProcessing,
                        onPlayStem = onSelectStem,
                        onSaveStem = onSaveStem,
                        onShareStem = onShareStem
                    )
                }
            } else if (!isLoadingJobs) {
                item {
                    Surface(color = Color(0xFF141418), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = DeckKnobYellow, modifier = Modifier.size(40.dp))
                            Text("No Tracks Analyzed Yet", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                "Upload an MP3, WAV, M4A, FLAC, or OGG file to detect its musical key, scale, BPM, and separate Vocals or Instrumental locally.",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Recently Processed Tracks
            if (jobs.isNotEmpty()) {
                item {
                    Text("Recently Processed Tracks", color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
                }
                items(jobs, key = { it.id }) { job ->
                    val isSelected = job.id == activeJob?.id
                    Surface(
                        color = if (isSelected) Color(0xFF1E1E26) else Color(0xFF141418),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, if (isSelected) DeckKnobYellow else Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                            .clickable { onSelectJob(job) }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF27272A)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = DeckKnobYellow)
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(job.fileName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${formatStudioDuration(job.durationSec)} • ${formatStudioBytes(job.fileSizeBytes)} • ${job.detectedKey.ifBlank { job.status }}",
                                        color = Color.Gray,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            IconButton(onClick = { onDeleteJob(job) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Track", tint = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ActiveTrackPlayerCard(
    job: MusicStudioJobDto,
    activeStem: AudioStemType,
    isPlaying: Boolean,
    isPreparingAudio: Boolean,
    currentPositionMs: Long,
    playerDurationMs: Long,
    volume: Float,
    isRepeatEnabled: Boolean,
    onSelectStem: (AudioStemType) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleRepeat: () -> Unit,
    onCancelProcessing: () -> Unit,
    onRetryProcessing: () -> Unit
) {
    val effectiveDurationMs = if (playerDurationMs > 0L) playerDurationMs else (job.durationSec * 1000.0).toLong().coerceAtLeast(1L)
    val progressFrac = (currentPositionMs.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)

    Surface(color = Color(0xFF141418), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(job.fileName, color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${formatStudioDuration(job.durationSec)} • ${formatStudioBytes(job.fileSizeBytes)} • ${job.sampleRate} Hz", color = Color.Gray, fontSize = 11.sp)
                }
                Surface(color = Color(0xFF27272A), shape = RoundedCornerShape(8.dp)) {
                    Text(job.status.uppercase(), color = DeckKnobYellow, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }

            if (job.isProcessing) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${job.stageMessage} (${job.progress}%)", color = DeckKnobYellow, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = onCancelProcessing) {
                            Text("Cancel", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (job.progress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = DeckKnobYellow,
                        trackColor = Color(0xFF27272A)
                    )
                }
            } else if (job.isFailedOrCancelled) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(job.errorMessage.ifBlank { job.stageMessage }, color = Color(0xFFFCA5A5), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetryProcessing) {
                        Text("Retry", color = DeckKnobYellow, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Stem Switcher: Original / Vocals Only / Instrumental Only
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    StemSwitchChip("Original", activeStem == AudioStemType.ORIGINAL, true) { onSelectStem(AudioStemType.ORIGINAL) }
                }
                item {
                    StemSwitchChip("Vocals Only", activeStem == AudioStemType.VOCALS, job.vocalsReady) { onSelectStem(AudioStemType.VOCALS) }
                }
                item {
                    StemSwitchChip("Instrumental Only", activeStem == AudioStemType.INSTRUMENTAL, job.instrumentalReady) { onSelectStem(AudioStemType.INSTRUMENTAL) }
                }
            }

            // Waveform Canvas
            val peaks = if (job.waveformPeaks.isNotEmpty()) job.waveformPeaks else List(40) { 0.35f }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0E0E12))
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                val barCount = peaks.size.coerceAtLeast(1)
                val step = size.width / barCount
                val barW = (step * 0.65f).coerceAtLeast(2f)
                peaks.forEachIndexed { idx, amp ->
                    val frac = idx.toFloat() / barCount.toFloat()
                    val h = (amp.coerceIn(0.08f, 1f) * size.height)
                    val top = (size.height - h) / 2f
                    drawRoundRect(
                        color = if (frac <= progressFrac) DeckKnobYellow else Color(0xFF3F3F46),
                        topLeft = Offset(idx * step, top),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(3f, 3f)
                    )
                }
            }

            // Seek Slider & Times
            Slider(
                value = progressFrac,
                onValueChange = { frac -> onSeekTo((frac * effectiveDurationMs).toLong()) },
                colors = SliderDefaults.colors(thumbColor = DeckKnobYellow, activeTrackColor = DeckKnobYellow, inactiveTrackColor = Color(0xFF27272A))
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatStudioDurationMs(currentPositionMs), color = Color.Gray, fontSize = 11.sp)
                Text(formatStudioDurationMs(effectiveDurationMs), color = Color.Gray, fontSize = 11.sp)
            }

            // Play/Pause, Repeat & Volume Controls
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(46.dp).clip(CircleShape).background(DeckKnobYellow)
                    ) {
                        if (isPreparingAudio) {
                            CircularProgressIndicator(color = DeckKnobBlack, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = if (isPlaying) "Pause" else "Play", tint = DeckKnobBlack)
                        }
                    }
                    IconButton(onClick = onToggleRepeat) {
                        Icon(Icons.Default.Repeat, contentDescription = "Repeat", tint = if (isRepeatEnabled) DeckKnobYellow else Color.Gray)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(150.dp)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Volume", tint = Color.Gray, modifier = Modifier.size(18.dp))
                    Slider(
                        value = volume,
                        onValueChange = onVolumeChange,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White)
                    )
                }
            }
        }
    }
}

@Composable
private fun StemSwitchChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = DeckKnobYellow,
            selectedLabelColor = DeckKnobBlack,
            containerColor = Color(0xFF27272A),
            labelColor = Color.White
        )
    )
}

@Composable
private fun MusicalAnalysisCard(job: MusicStudioJobDto) {
    Surface(color = Color(0xFF141418), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Musical Analysis", color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
                val confPct = (job.keyConfidence * 100).roundToInt()
                Surface(
                    color = if (job.keyStatus == "verified_estimate") Color(0xFF1A2E1A) else Color(0xFF2E2614),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (job.detectedKey.isBlank()) "Pending" else "Confidence $confPct%",
                        color = if (job.keyStatus == "verified_estimate") Color(0xFF86EFAC) else DeckKnobYellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnalysisMetricBox("Musical Key", job.detectedKey.ifBlank { "Analyzing..." }, Modifier.weight(1f))
                AnalysisMetricBox("BPM", if (job.bpm > 0) "${job.bpm.roundToInt()} BPM" else "--", Modifier.weight(1f))
                AnalysisMetricBox("Time Sig", job.timeSignature.ifBlank { "Uncertain" }, Modifier.weight(1f))
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnalysisMetricBox("Root Note", job.rootNote.ifBlank { "--" }, Modifier.weight(1f))
                AnalysisMetricBox("Scale Type", job.scaleType.ifBlank { "--" }, Modifier.weight(1f))
                AnalysisMetricBox("Duration", formatStudioDuration(job.durationSec), Modifier.weight(1f))
            }

            if (job.chordProgression.isNotEmpty()) {
                Text("Detected Chord Progression (Estimate)", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(job.chordProgression) { chord ->
                        Surface(color = Color(0xFF27272A), shape = RoundedCornerShape(8.dp)) {
                            Text(chord, color = DeckKnobYellow, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                }
            }

            if (job.keyNotes.isNotBlank()) {
                Text(job.keyNotes, color = Color.Gray, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun AnalysisMetricBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(color = Color(0xFF1C1C22), shape = RoundedCornerShape(10.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, color = Color.Gray, fontSize = 10.sp)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun VocalSeparationCard(
    job: MusicStudioJobDto,
    onExtractVocals: () -> Unit,
    onExtractInstrumental: () -> Unit,
    onCancel: () -> Unit,
    onPlayStem: (AudioStemType) -> Unit,
    onSaveStem: (AudioStemType) -> Unit,
    onShareStem: (AudioStemType) -> Unit
) {
    Surface(color = Color(0xFF141418), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Vocal & Instrumental Separation", color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
            Text("Powered by local Demucs (htdemucs). Original track remains unchanged.", color = Color.Gray, fontSize = 11.sp)

            // Option A: Extract Vocals
            SeparationOptionRow(
                title = "Option A: Extract Vocals",
                subtitle = if (job.vocalsReady) "Vocals Only ready (${formatStudioBytes(job.vocalsSizeBytes)})" else "Isolate the singer's voice into a Vocals Only track",
                isReady = job.vocalsReady,
                isProcessing = job.isProcessing,
                onExtract = onExtractVocals,
                onCancel = onCancel,
                onPlay = { onPlayStem(AudioStemType.VOCALS) },
                onSave = { onSaveStem(AudioStemType.VOCALS) },
                onShare = { onShareStem(AudioStemType.VOCALS) }
            )

            // Option B: Extract Instrumental
            SeparationOptionRow(
                title = "Option B: Extract Instrumental",
                subtitle = if (job.instrumentalReady) "Instrumental Only ready (${formatStudioBytes(job.instrumentalSizeBytes)})" else "Remove vocals and retain instruments/beats",
                isReady = job.instrumentalReady,
                isProcessing = job.isProcessing,
                onExtract = onExtractInstrumental,
                onCancel = onCancel,
                onPlay = { onPlayStem(AudioStemType.INSTRUMENTAL) },
                onSave = { onSaveStem(AudioStemType.INSTRUMENTAL) },
                onShare = { onShareStem(AudioStemType.INSTRUMENTAL) }
            )
        }
    }
}

@Composable
private fun SeparationOptionRow(
    title: String,
    subtitle: String,
    isReady: Boolean,
    isProcessing: Boolean,
    onExtract: () -> Unit,
    onCancel: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    Surface(color = Color(0xFF1C1C22), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(subtitle, color = if (isReady) Color(0xFF86EFAC) else Color.Gray, fontSize = 11.sp)
                }
                if (!isReady) {
                    if (isProcessing) {
                        OutlinedButton(onClick = onCancel) {
                            Text("Cancel", color = Color(0xFFEF4444), fontSize = 12.sp)
                        }
                    } else {
                        Button(
                            onClick = onExtract,
                            colors = ButtonDefaults.buttonColors(containerColor = DeckKnobYellow, contentColor = DeckKnobBlack),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Extract", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (isReady) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPlay,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp), tint = DeckKnobYellow)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Play", color = Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onSave,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = DeckKnobYellow)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save", color = Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = DeckKnobYellow)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Share", color = Color.White, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
