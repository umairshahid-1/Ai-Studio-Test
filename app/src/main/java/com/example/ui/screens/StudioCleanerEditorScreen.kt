package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.media.AbPlaybackState
import com.example.model.MediaType
import com.example.model.ModelTier
import com.example.model.VoicePreset
import com.example.ui.EditorUiState
import com.example.ui.components.ConnectedPillGroup
import com.example.ui.components.ExpressiveChunkySlider
import com.example.ui.components.formatDurationMmSs
import com.example.ui.theme.StudioMonoStyles
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun StudioCleanerEditorScreen(
    editorState: EditorUiState,
    playbackState: AbPlaybackState,
    isTier2Eligible: Boolean,
    onBack: () -> Unit,
    onReset: () -> Unit,
    onTrimChange: (Float, Float) -> Unit,
    onSeek: (Float) -> Unit,
    onSelectAbCleaned: (Boolean) -> Unit,
    onNoiseStrengthChange: (Float) -> Unit,
    onSelectTier: (ModelTier) -> Unit,
    onSelectPreset: (VoicePreset) -> Unit,
    onVolumeBoostChange: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onCleanNow: () -> Unit,
    onExport: () -> Unit,
) {
    val session = editorState.session

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = {
            // Floating Transport + Export Split Dock
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .height(64.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = onTogglePlay,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("btn_editor_play"),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(R.string.cd_play_preview),
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = formatDurationMmSs(playbackState.currentPositionMs),
                                    style = StudioMonoStyles.medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "/ ${formatDurationMmSs(editorState.trimmedDurationMs)}",
                                    style = StudioMonoStyles.small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!editorState.isCleanedReady) {
                                Surface(
                                    onClick = onCleanNow,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("btn_editor_clean_now"),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.editor_clean_now),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    onClick = onExport,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("btn_editor_export"),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SaveAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.editor_export),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Contextual Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_editor_back"),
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

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session?.title ?: "Studio Session",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = buildString {
                            append(formatDurationMmSs(session?.durationMs ?: 0L))
                            append(" • 48 kHz")
                            session?.resolutionLabel?.let { append(" • $it") }
                        }
                        Text(
                            text = meta,
                            style = StudioMonoStyles.small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Surface(
                        onClick = onReset,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_editor_reset"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.cd_reset_controls),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // Subtle Developer Model Guidance Banner when ONNX binary isn't bundled yet
                if (editorState.showFallbackBanner) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.editor_model_fallback_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // 16:9 Video Frame Preview + Dual-Layer Waveform & Trim Timeline
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (session?.mediaType == MediaType.VIDEO) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                            ) {
                                if (!session.previewImageUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = session.previewImageUrl,
                                        contentDescription = "${session.title} frame preview",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
                                    ) {
                                        Text(
                                            text = "${formatDurationMmSs(playbackState.currentPositionMs)} / ${formatDurationMmSs(session.durationMs)}",
                                            style = StudioMonoStyles.small,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                    ) {
                                        Text(
                                            text = "48 kHz",
                                            style = StudioMonoStyles.small,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // Trim Header & Noise Floor Delta
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCut,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.editor_trim_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${formatDurationMmSs(editorState.trimStartMs)} — ${formatDurationMmSs(editorState.trimEndMs)}",
                                    style = StudioMonoStyles.small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            val floorLabel = if (editorState.isCleanedReady) {
                                "${"%.1f".format(editorState.attenuationDb)} dB floor"
                            } else {
                                "Ready to clean"
                            }
                            Text(
                                text = floorLabel,
                                style = StudioMonoStyles.small,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        // Dual-Layer Interactive Trim + Waveform Scrubber
                        DualLayerTrimWaveform(
                            originalBars = session?.waveformOriginal.orEmpty(),
                            cleanedBars = if (editorState.isCleanedReady && !session?.waveformCleaned.isNullOrEmpty()) {
                                session!!.waveformCleaned
                            } else {
                                session?.waveformOriginal.orEmpty().map { it * 0.65f }
                            },
                            trimStartFrac = editorState.trimStartFrac,
                            trimEndFrac = editorState.trimEndFrac,
                            playheadFrac = playbackState.playheadFraction,
                            showingCleaned = playbackState.listeningCleaned && editorState.isCleanedReady,
                            onTrimChange = onTrimChange,
                            onSeek = onSeek,
                        )
                    }
                }

                // Connected Button Group: Before / After A/B Live Toggle
                val originalLabel = stringResource(R.string.editor_original)
                val cleanedLabel = stringResource(R.string.editor_cleaned)
                ConnectedPillGroup(
                    items = listOf(false, true),
                    selectedItem = playbackState.listeningCleaned,
                    onSelect = { cleaned ->
                        if (cleaned && !editorState.isCleanedReady) {
                            onCleanNow()
                        } else {
                            onSelectAbCleaned(cleaned)
                        }
                    },
                    labelFor = { if (it) cleanedLabel else originalLabel },
                    iconFor = { if (it) Icons.Rounded.Hearing else null },
                    tagPrefix = "ab_toggle",
                )

                // Noise Reduction Chunky Slider + Engine Mode Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.editor_noise_reduction),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = "${(editorState.denoiseStrength * 100).roundToInt()}%",
                                        style = StudioMonoStyles.medium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            ExpressiveChunkySlider(
                                value = editorState.denoiseStrength,
                                onValueChange = onNoiseStrengthChange,
                                valueRange = 0f..1f,
                                testTagName = "slider_noise_reduction",
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.editor_engine),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            val fastLabel = stringResource(R.string.editor_engine_fast)
                            val heavyLabel = stringResource(R.string.editor_engine_heavy)
                            ConnectedPillGroup(
                                items = listOf(ModelTier.DEFAULT, ModelTier.PRO),
                                selectedItem = editorState.modelTier,
                                onSelect = { tier ->
                                    onSelectTier(tier)
                                    if (tier != editorState.modelTier && (tier == ModelTier.DEFAULT || isTier2Eligible)) {
                                        onCleanNow()
                                    }
                                },
                                labelFor = { tier ->
                                    if (tier == ModelTier.DEFAULT) fastLabel else heavyLabel
                                },
                                height = 44.dp,
                                modifier = Modifier.widthIn(max = 240.dp),
                                tagPrefix = "engine_mode",
                            )
                        }
                    }
                }

                // Voice Presets (4-Way Connected Pill Strip)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.editor_voice_presets),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    ConnectedPillGroup(
                        items = VoicePreset.entries,
                        selectedItem = editorState.voicePreset,
                        onSelect = onSelectPreset,
                        labelFor = { it.label },
                        height = 46.dp,
                        unselectedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                        tagPrefix = "voice_preset",
                    )
                }

                // Volume Boost Chunky Slider + -1 dBFS Limiter Badge
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.editor_volume_boost),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                ) {
                                    Text(
                                        text = stringResource(R.string.editor_limiter_badge),
                                        style = StudioMonoStyles.small,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = "${editorState.volumeBoostPercent}%",
                                style = StudioMonoStyles.medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        ExpressiveChunkySlider(
                            value = editorState.volumeBoostPercent.toFloat(),
                            onValueChange = { onVolumeBoostChange(it.roundToInt()) },
                            valueRange = 100f..300f,
                            testTagName = "slider_volume_boost",
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

private enum class DragTarget {
    NONE,
    LEFT_HANDLE,
    RIGHT_HANDLE,
    PLAYHEAD,
}

@Composable
private fun DualLayerTrimWaveform(
    originalBars: List<Float>,
    cleanedBars: List<Float>,
    trimStartFrac: Float,
    trimEndFrac: Float,
    playheadFrac: Float,
    showingCleaned: Boolean,
    onTrimChange: (Float, Float) -> Unit,
    onSeek: (Float) -> Unit,
) {
    val ghostColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val mintColor = MaterialTheme.colorScheme.primary
    val onMintColor = MaterialTheme.colorScheme.onPrimary
    val coralColor = MaterialTheme.colorScheme.secondary
    val dimOverlay = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
    val wellBg = MaterialTheme.colorScheme.surfaceContainerLowest

    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragTarget by remember { mutableStateOf(DragTarget.NONE) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(wellBg)
            .testTag("editor_trim_waveform")
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(trimStartFrac, trimEndFrac) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(trimStartFrac, trimEndFrac)
                    onSeek(frac)
                }
            }
            .pointerInput(trimStartFrac, trimEndFrac) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        val frac = (startOffset.x / widthPx).coerceIn(0f, 1f)
                        val distLeft = abs(frac - trimStartFrac)
                        val distRight = abs(frac - trimEndFrac)
                        dragTarget = when {
                            distLeft < 0.09f && distLeft <= distRight -> DragTarget.LEFT_HANDLE
                            distRight < 0.09f -> DragTarget.RIGHT_HANDLE
                            else -> DragTarget.PLAYHEAD
                        }
                    },
                    onDragEnd = { dragTarget = DragTarget.NONE },
                    onDragCancel = { dragTarget = DragTarget.NONE },
                ) { change, _ ->
                    change.consume()
                    val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                    when (dragTarget) {
                        DragTarget.LEFT_HANDLE -> onTrimChange(frac.coerceAtMost(trimEndFrac - 0.08f), trimEndFrac)
                        DragTarget.RIGHT_HANDLE -> onTrimChange(trimStartFrac, frac.coerceAtLeast(trimStartFrac + 0.08f))
                        DragTarget.PLAYHEAD -> onSeek(frac.coerceIn(trimStartFrac, trimEndFrac))
                        DragTarget.NONE -> Unit
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = 10.dp.toPx()
            val innerW = (size.width - padX * 2f).coerceAtLeast(1f)
            val centerY = size.height / 2f
            val count = maxOf(originalBars.size, 60)
            val step = innerW / count
            val barW = (step * 0.55f).coerceIn(1.5.dp.toPx(), 3.dp.toPx())

            val leftX = padX + trimStartFrac * innerW
            val rightX = padX + trimEndFrac * innerW
            val playX = padX + playheadFrac.coerceIn(trimStartFrac, trimEndFrac) * innerW

            for (i in 0 until count) {
                val x = padX + i * step + (step - barW) / 2f
                val origAmp = originalBars.getOrElse(i) { 0.45f }.coerceIn(0.15f, 1f)
                val cleanAmp = cleanedBars.getOrElse(i) { origAmp * 0.65f }.coerceIn(0.10f, 1f)

                // Ghosted original noise silhouette
                val origH = size.height * 0.78f * origAmp
                drawRoundRect(
                    color = ghostColor,
                    topLeft = Offset(x, centerY - origH / 2f),
                    size = Size(barW, origH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )

                // Foreground voice envelope
                val fgAmp = if (showingCleaned) cleanAmp else origAmp
                val fgH = size.height * 0.72f * fgAmp
                val isBeforePlayhead = x <= playX
                val fgColor = if (showingCleaned) {
                    if (isBeforePlayhead) mintColor else mintColor.copy(alpha = 0.50f)
                } else {
                    if (isBeforePlayhead) coralColor.copy(alpha = 0.85f) else coralColor.copy(alpha = 0.40f)
                }
                drawRoundRect(
                    color = fgColor,
                    topLeft = Offset(x, centerY - fgH / 2f),
                    size = Size(barW, fgH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }

            // Trimmed-out left/right dim overlays
            if (leftX > 0f) {
                drawRect(color = dimOverlay, topLeft = Offset.Zero, size = Size(leftX, size.height))
            }
            if (rightX < size.width) {
                drawRect(color = dimOverlay, topLeft = Offset(rightX, 0f), size = Size(size.width - rightX, size.height))
            }

            // Left & Right Mint Trim Grabbers
            val handleW = 10.dp.toPx()
            val handleH = 48.dp.toPx()
            val handleTop = (size.height - handleH) / 2f
            listOf(leftX, rightX).forEach { hx ->
                val clampedX = hx.coerceIn(handleW / 2f, size.width - handleW / 2f)
                drawRoundRect(
                    color = mintColor,
                    topLeft = Offset(clampedX - handleW / 2f, handleTop),
                    size = Size(handleW, handleH),
                    cornerRadius = CornerRadius(handleW / 2f, handleW / 2f),
                )
                drawRoundRect(
                    color = onMintColor,
                    topLeft = Offset(clampedX - 1.dp.toPx(), centerY - 12.dp.toPx()),
                    size = Size(2.dp.toPx(), 24.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                )
            }

            // Playhead Scrubber Needle
            drawRoundRect(
                color = coralColor,
                topLeft = Offset(playX - 1.dp.toPx(), 4.dp.toPx()),
                size = Size(2.dp.toPx(), size.height - 8.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
            )
            drawCircle(
                color = coralColor,
                radius = 3.5.dp.toPx(),
                center = Offset(playX, 6.dp.toPx()),
            )
        }
    }
}
