package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CleaningProgress
import com.example.model.CleaningStage
import com.example.model.ModelTier
import com.example.ui.components.ScallopedCloverContainer
import com.example.ui.components.segmentedCardShape
import com.example.ui.theme.StudioMonoStyles
import kotlin.math.roundToInt

@Composable
fun CleaningProgressScreen(
    progressState: CleaningProgress,
    onCancel: () -> Unit,
) {
    val percent = (progressState.progress * 100f).roundToInt().coerceIn(0, 100)
    val etaLabel = if (progressState.etaSeconds <= 0) "Finishing…" else "~${progressState.etaSeconds}s left"
    val engineBadge = if (progressState.modelTier == ModelTier.PRO) {
        "48 kHz • Heavy Noise"
    } else {
        "48 kHz • Fast Engine"
    }

    val infiniteTransition = rememberInfiniteTransition(label = "cloverSpin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cloverAngle",
    )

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
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OfflinePin,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.cleaning_badge_offline),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    Text(
                        text = engineBadge,
                        style = StudioMonoStyles.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Center Expressive Scalloped Progress Indicator + Spectral Strip + Stage Checklist
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Organic Scalloped Clover Loading Indicator with centered percent & ETA
                    ScallopedCloverContainer(
                        modifier = Modifier
                            .size(224.dp)
                            .testTag("scalloped_progress_emblem"),
                        outerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        innerColor = MaterialTheme.colorScheme.primaryContainer,
                        rotationDegrees = rotation,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Waves,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "$percent%",
                                style = StudioMonoStyles.displayLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("cleaning_percent_text"),
                            )
                            Text(
                                text = etaLabel,
                                style = StudioMonoStyles.small,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("cleaning_eta_text"),
                            )
                        }
                    }

                    // Title + File Name
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cleaning_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = progressState.title.ifBlank { "Studio Session" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Live Noise Floor Attenuation Spectral Strip
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.cleaning_attenuation_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${"%.1f".format(progressState.attenuationDb)} dB",
                                    style = StudioMonoStyles.small,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            SpectralProgressStrip(
                                bars = progressState.spectrumBars,
                                progress = progressState.progress,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp),
                            )
                        }
                    }

                    // 3-Step Segmented Tonal Stage Checklist
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StageChecklistRow(
                            title = stringResource(R.string.cleaning_stage_hpf),
                            stageState = stageStateFor(CleaningStage.WIND_FILTER, progressState.stage),
                            activePercent = percent,
                            shape = segmentedCardShape(0, 3),
                        )
                        StageChecklistRow(
                            title = stringResource(R.string.cleaning_stage_voice),
                            stageState = stageStateFor(CleaningStage.CLEANING_VOICE, progressState.stage),
                            activePercent = percent,
                            shape = segmentedCardShape(1, 3),
                        )
                        StageChecklistRow(
                            title = stringResource(R.string.cleaning_stage_limiter),
                            stageState = stageStateFor(CleaningStage.LIMITER, progressState.stage),
                            activePercent = percent,
                            shape = segmentedCardShape(2, 3),
                        )
                    }
                }

                // Bottom Cancel Control
                Surface(
                    onClick = onCancel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("btn_cleaning_cancel"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.cleaning_cancel),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

private enum class RowStageStatus {
    DONE,
    ACTIVE,
    QUEUED,
}

private fun stageStateFor(rowStage: CleaningStage, currentStage: CleaningStage): RowStageStatus {
    return when {
        currentStage.ordinal > rowStage.ordinal -> RowStageStatus.DONE
        currentStage == rowStage -> RowStageStatus.ACTIVE
        else -> RowStageStatus.QUEUED
    }
}

@Composable
private fun StageChecklistRow(
    title: String,
    stageState: RowStageStatus,
    activePercent: Int,
    shape: androidx.compose.ui.graphics.Shape,
) {
    val bgColor = when (stageState) {
        RowStageStatus.ACTIVE -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = bgColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (stageState) {
                    RowStageStatus.DONE -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    RowStageStatus.ACTIVE -> Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                    RowStageStatus.QUEUED -> Icon(
                        imageVector = Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Text(
                    text = title,
                    style = if (stageState == RowStageStatus.ACTIVE) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = if (stageState == RowStageStatus.QUEUED) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }

            val badgeText = when (stageState) {
                RowStageStatus.DONE -> stringResource(R.string.status_done)
                RowStageStatus.ACTIVE -> "$activePercent%"
                RowStageStatus.QUEUED -> stringResource(R.string.status_queued)
            }
            val badgeColor = when (stageState) {
                RowStageStatus.DONE -> MaterialTheme.colorScheme.primary
                RowStageStatus.ACTIVE -> MaterialTheme.colorScheme.secondary
                RowStageStatus.QUEUED -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = badgeText,
                style = StudioMonoStyles.small,
                color = badgeColor,
            )
        }
    }
}

@Composable
private fun SpectralProgressStrip(
    bars: List<Float>,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val mint = MaterialTheme.colorScheme.primary
    val coral = MaterialTheme.colorScheme.secondary
    val queued = MaterialTheme.colorScheme.surfaceContainerHighest
    val display = if (bars.isEmpty()) List(52) { i -> 0.35f + (i % 4) * 0.18f } else bars

    Canvas(modifier = modifier) {
        val count = display.size.coerceAtLeast(1)
        val step = size.width / count
        val barW = (step * 0.55f).coerceIn(2.dp.toPx(), 4.dp.toPx())
        val activeIndex = (progress * count).toInt().coerceIn(0, count - 1)

        display.forEachIndexed { idx, amp ->
            val h = (size.height * amp.coerceIn(0.28f, 1.0f)).coerceAtLeast(8.dp.toPx())
            val x = idx * step + (step - barW) / 2f
            val y = size.height - h
            val color = when {
                idx < activeIndex -> mint
                idx == activeIndex -> coral
                else -> queued
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}
