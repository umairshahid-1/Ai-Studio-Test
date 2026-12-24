package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.media.RecorderUiState
import com.example.ui.components.formatTimecodeWithTenths
import com.example.ui.theme.StudioMonoStyles

@Composable
fun LiveRecorderScreen(
    state: RecorderUiState,
    onBack: () -> Unit,
    onStartRecording: () -> Unit,
    onTogglePause: () -> Unit,
    onAddMarker: () -> Unit,
    onToggleWindFilter: (Boolean) -> Unit,
    onStopAndOpenCleaner: () -> Unit,
) {
    val context = LocalContext.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted && !state.isRecording) {
            onStartRecording()
        }
    }

    LaunchedEffect(hasMicPermission) {
        if (hasMicPermission && !state.isRecording && state.elapsedMs == 0L) {
            onStartRecording()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top Contextual App Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_recorder_back"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_home),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    // Live / Paused / Ready Pill Badge
                    val badgeBg = when {
                        state.isRecording && !state.isPaused -> MaterialTheme.colorScheme.secondaryContainer
                        state.isPaused -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val badgeFg = when {
                        state.isRecording && !state.isPaused -> MaterialTheme.colorScheme.onSecondaryContainer
                        state.isPaused -> MaterialTheme.colorScheme.onTertiaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val dotColor = when {
                        state.isRecording && !state.isPaused -> MaterialTheme.colorScheme.secondary
                        state.isPaused -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    }
                    val badgeLabel = when {
                        state.isRecording && !state.isPaused -> stringResource(R.string.recorder_live_badge)
                        state.isPaused -> stringResource(R.string.recorder_paused_badge)
                        else -> stringResource(R.string.recorder_ready_badge)
                    }

                    Surface(
                        shape = CircleShape,
                        color = badgeBg,
                        contentColor = badgeFg,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = stringResource(R.string.recorder_format_badge),
                            style = StudioMonoStyles.small,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }

                // Main Recording Desk
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!hasMicPermission) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = stringResource(R.string.recorder_mic_permission_needed),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Surface(
                                    onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("btn_grant_mic"),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.recorder_grant_mic),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Expressive Timecode & Peak Readout
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Take ${String.format("%02d", state.takeNumber)} • Field Voice Memo",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatTimecodeWithTenths(state.elapsedMs),
                            style = StudioMonoStyles.displayLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("recorder_timer"),
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Peak ${"%.1f".format(state.peakDbfs)} dBFS",
                                    style = StudioMonoStyles.small,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "•",
                                    style = StudioMonoStyles.small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (state.markers.isEmpty()) "16-bit PCM" else "${state.markers.size} flags",
                                    style = StudioMonoStyles.small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // High-Resolution 60-Bar Studio Waveform Well
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.recorder_envelope_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = stringResource(R.string.recorder_nominal_label),
                                    style = StudioMonoStyles.small,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }

                            // 60-Bar Live Waveform Canvas
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                            ) {
                                LiveWaveformCanvas(
                                    bars = state.waveformBars,
                                    activeCount = state.activeBarCount,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            // Calibrated dBFS VU Meter (-48 to 0 dBFS)
                            CalibratedVuMeter(currentDbfs = state.currentDbfs)
                        }
                    }

                    // Tactile Input Chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.recorder_internal_mic),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        Surface(
                            onClick = { onToggleWindFilter(!state.windFilterEnabled) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chip_wind_filter"),
                            shape = CircleShape,
                            color = if (state.windFilterEnabled) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            contentColor = if (state.windFilterEnabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Air,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.recorder_wind_filter),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }

                    state.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                // Bottom Transport & Clean Handoff
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            onClick = onTogglePause,
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("btn_recorder_pause"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = stringResource(R.string.cd_pause_recording),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }

                        // Expressive Squircle Stop / Record Button (80dp, 24dp radius)
                        Surface(
                            onClick = {
                                if (state.isRecording) {
                                    onStopAndOpenCleaner()
                                } else if (hasMicPermission) {
                                    onStartRecording()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier
                                .size(80.dp)
                                .testTag("btn_recorder_stop"),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (state.isRecording) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.onSecondary),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = stringResource(R.string.recorder_start_recording),
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = onAddMarker,
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("btn_recorder_marker"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = stringResource(R.string.cd_add_marker),
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }

                    // Full-Width Primary Handoff Pill CTA
                    Surface(
                        onClick = {
                            if (state.isRecording) {
                                onStopAndOpenCleaner()
                            } else if (hasMicPermission) {
                                onStartRecording()
                            } else {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("btn_stop_open_cleaner"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (state.isRecording) {
                                    stringResource(R.string.recorder_stop_open_cleaner)
                                } else {
                                    stringResource(R.string.recorder_start_recording)
                                },
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveWaveformCanvas(
    bars: List<Float>,
    activeCount: Int,
    modifier: Modifier = Modifier,
) {
    val mint = MaterialTheme.colorScheme.primary
    val amber = MaterialTheme.colorScheme.tertiary
    val coral = MaterialTheme.colorScheme.secondary
    val idleBar = MaterialTheme.colorScheme.surfaceContainerHighest
    val zeroLine = MaterialTheme.colorScheme.surfaceContainerHigh

    Canvas(modifier = modifier) {
        val count = bars.size.coerceAtLeast(1)
        val centerY = size.height / 2f

        // Center zero-crossing reference line
        drawLine(
            color = zeroLine,
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = 1.dp.toPx(),
        )

        val step = size.width / count
        val barWidth = (step * 0.56f).coerceIn(2.dp.toPx(), 4.dp.toPx())
        val effectivePlayheadIdx = activeCount.coerceIn(0, count - 1)

        bars.forEachIndexed { idx, amp ->
            val x = idx * step + (step - barWidth) / 2f
            val isRecorded = idx < activeCount
            val barH = if (isRecorded) {
                (size.height * 0.90f * amp.coerceIn(0.10f, 1.0f)).coerceAtLeast(8.dp.toPx())
            } else {
                8.dp.toPx()
            }
            val barColor = when {
                !isRecorded -> idleBar
                amp > 0.86f -> coral
                amp > 0.72f -> amber
                else -> mint.copy(alpha = (0.45f + 0.55f * (idx.toFloat() / count)).coerceIn(0.45f, 1f))
            }

            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }

        // Live playhead needle + dot
        val needleX = (effectivePlayheadIdx * step + step / 2f).coerceIn(4.dp.toPx(), size.width - 4.dp.toPx())
        drawRoundRect(
            color = coral,
            topLeft = Offset(needleX - 1.dp.toPx(), 4.dp.toPx()),
            size = Size(2.dp.toPx(), size.height - 8.dp.toPx()),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
        )
        drawCircle(
            color = coral,
            radius = 3.5.dp.toPx(),
            center = Offset(needleX, 6.dp.toPx()),
        )
    }
}

@Composable
private fun CalibratedVuMeter(currentDbfs: Float) {
    val norm = ((currentDbfs + 48f) / 48f).coerceIn(0.03f, 1f)
    val greenFrac = norm.coerceAtMost(0.70f)
    val amberFrac = (norm - 0.70f).coerceIn(0f, 0.20f)
    val coralFrac = (norm - 0.90f).coerceIn(0f, 0.10f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (greenFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(greenFrac)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                if (amberFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((amberFrac / (1f - greenFrac).coerceAtLeast(0.01f)).coerceIn(0f, 1f))
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary),
                    )
                }
                if (coralFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(1f)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("-48", "-24", "-12", "-6", "0 dBFS").forEach { tick ->
                Text(
                    text = tick,
                    style = StudioMonoStyles.small,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
