package com.deckknob.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.deckknob.app.BuildConfig
import com.deckknob.app.data.model.update.DownloadState
import com.deckknob.app.data.model.update.RemoteAppConfig
import com.deckknob.app.ui.components.DeckKnobLogo
import com.deckknob.app.ui.components.LogoVariant
import com.deckknob.app.ui.theme.DeckKnobBlack
import com.deckknob.app.ui.theme.DeckKnobYellow
import com.deckknob.app.util.ApkSecurityVerifier

/**
 * Full-screen non-dismissible mandatory update gate shown before any protected
 * navigation when installedVersionCode < minSupportedVersionCode and forceUpdate=true.
 */
@Composable
fun MandatoryUpdateScreen(
    config: RemoteAppConfig,
    onRecheckPolicy: () -> Unit,
    isPreviewMode: Boolean = false,
    onExitPreview: () -> Unit = {},
    viewModel: UpdateCenterViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val installedVersionCode = remember(context) { ApkSecurityVerifier.getInstalledVersionCode(context) }
    val installedVersionName = remember(context) { ApkSecurityVerifier.getInstalledVersionName(context) }
    val updateInfo by viewModel.updateInfo.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()

    val resolvedApkUrl = updateInfo?.apkUrl?.takeIf { it.startsWith("https://", ignoreCase = true) }
        ?: config.updateUrl.trim().takeIf { it.startsWith("https://", ignoreCase = true) }
        ?: ""

    val releaseNotes = config.releaseNotes.ifEmpty {
        updateInfo?.newFeatures.orEmpty().ifEmpty {
            listOf("Security enhancements", "Performance improvements", "Stability & bug fixes")
        }
    }

    val err = viewModel.errorMessage
        ?: downloadProgress.errorMessage
        ?: if (config.mandatoryUpdate && resolvedApkUrl.isBlank()) {
            "Official HTTPS update URL is missing or invalid. Please tap Check Again or try later."
        } else {
            null
        }

    MandatoryUpdateContent(
        config = config,
        installedVersionCode = installedVersionCode,
        installedVersionName = installedVersionName,
        releaseNotes = releaseNotes,
        resolvedApkUrl = resolvedApkUrl,
        downloadState = downloadProgress.state,
        downloadPercentage = downloadProgress.percentage,
        errorMessage = err,
        isChecking = viewModel.isChecking,
        showPermissionRationale = viewModel.showPermissionRationaleDialog,
        isPreviewMode = isPreviewMode,
        onPrimaryAction = {
            when {
                viewModel.showPermissionRationaleDialog -> viewModel.requestInstallPermission(context)
                downloadProgress.state == DownloadState.READY_TO_INSTALL -> viewModel.confirmAndInstall(context)
                resolvedApkUrl.isNotBlank() -> viewModel.startDownload(
                    fallbackApkUrl = resolvedApkUrl,
                    fallbackVersionCode = config.latestVersionCode,
                    fallbackSha256 = config.updateSha256
                )
                else -> {
                    viewModel.checkForUpdates()
                    onRecheckPolicy()
                }
            }
        },
        onCheckAgain = {
            viewModel.checkForUpdates()
            onRecheckPolicy()
        },
        onExitPreview = onExitPreview
    )
}

@Composable
fun MandatoryUpdateContent(
    config: RemoteAppConfig,
    installedVersionCode: Int = BuildConfig.VERSION_CODE,
    installedVersionName: String = BuildConfig.VERSION_NAME,
    releaseNotes: List<String>,
    resolvedApkUrl: String,
    downloadState: DownloadState,
    downloadPercentage: Int,
    errorMessage: String?,
    isChecking: Boolean,
    showPermissionRationale: Boolean,
    isPreviewMode: Boolean = false,
    onPrimaryAction: () -> Unit,
    onCheckAgain: () -> Unit,
    onExitPreview: () -> Unit = {}
) {
    // Prevent hardware/gesture Back from bypassing mandatory update
    BackHandler(enabled = !isPreviewMode) {}

    val pulseTransition = rememberInfiniteTransition(label = "UpdateIconPulse")
    val iconScale by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "UpdatePulseScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A0A0C), Color(0xFF121218), DeckKnobBlack)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DeckKnobLogo(variant = LogoVariant.Header)

            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF16161C).copy(alpha = 0.95f),
                border = BorderStroke(1.dp, DeckKnobYellow.copy(alpha = 0.38f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .scale(iconScale)
                            .clip(CircleShape)
                            .background(DeckKnobYellow.copy(alpha = 0.16f))
                            .border(1.5.dp, DeckKnobYellow.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = "Mandatory update required",
                            tint = DeckKnobYellow,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(DeckKnobYellow.copy(alpha = 0.15f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isPreviewMode) "MANDATORY UPDATE PREVIEW" else "REQUIRED UPDATE",
                            color = DeckKnobYellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = config.updateTitle,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = config.updateMessage,
                        color = Color(0xFFB4B4BE),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Version comparison box
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("INSTALLED", color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "v$installedVersionName ($installedVersionCode)",
                                color = Color(0xFFFF6B6B),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("REQUIRED", color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "v${config.latestVersionName} (${config.minSupportedVersionCode}+)",
                                color = DeckKnobYellow,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    if (releaseNotes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "WHAT'S IN THIS UPDATE",
                                color = DeckKnobYellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.8.sp
                            )
                            releaseNotes.take(6).forEach { note ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = DeckKnobYellow,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = note,
                                        color = Color.White.copy(alpha = 0.9f),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }

                    if (downloadState == DownloadState.DOWNLOADING || downloadState == DownloadState.VERIFYING) {
                        Spacer(modifier = Modifier.height(16.dp))
                        LinearProgressIndicator(
                            progress = { (downloadPercentage / 100f).coerceIn(0f, 1f) },
                            color = DeckKnobYellow,
                            trackColor = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (downloadState == DownloadState.VERIFYING) {
                                "Verifying package signature & SHA-256..."
                            } else {
                                "Downloading official update ($downloadPercentage%)..."
                            },
                            color = DeckKnobYellow,
                            fontSize = 12.sp
                        )
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF3F1D1D))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = errorMessage, color = Color(0xFFFFB4B4), fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    val isBusy = downloadState == DownloadState.DOWNLOADING ||
                        downloadState == DownloadState.VERIFYING ||
                        isChecking

                    Button(
                        onClick = onPrimaryAction,
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DeckKnobYellow,
                            contentColor = DeckKnobBlack
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = DeckKnobBlack, strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = when {
                                    showPermissionRationale -> "ALLOW INSTALL PERMISSION"
                                    downloadState == DownloadState.READY_TO_INSTALL -> "INSTALL UPDATE NOW"
                                    resolvedApkUrl.isNotBlank() -> "UPDATE NOW"
                                    else -> "CHECK FOR OFFICIAL UPDATE"
                                },
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = onCheckAgain,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Check Again", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }

                    if (isPreviewMode) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onExitPreview,
                            border = BorderStroke(1.dp, DeckKnobYellow.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Exit Preview", color = DeckKnobYellow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
