package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.MediaType
import com.example.model.StudioSessionItem
import com.example.ui.components.ConnectedPillGroup
import com.example.ui.components.MicroWaveform
import com.example.ui.components.ScallopedCloverContainer
import com.example.ui.components.StudioDockTab
import com.example.ui.components.StudioFloatingPillDock
import com.example.ui.components.formatDurationMmSs
import com.example.ui.components.segmentedCardShape
import com.example.ui.theme.StudioMonoStyles

@Composable
fun HomeStudioScreen(
    sessions: List<StudioSessionItem>,
    playingSessionId: String?,
    isPlaying: Boolean,
    showLibraryOnly: Boolean,
    onSelectDockTab: (StudioDockTab) -> Unit,
    onOpenSettings: () -> Unit,
    onStartRecord: () -> Unit,
    onImportAudio: () -> Unit,
    onImportVideo: () -> Unit,
    onQuickToolTrim: () -> Unit,
    onQuickToolBoost: () -> Unit,
    onQuickToolExtract: () -> Unit,
    onOpenSession: (StudioSessionItem) -> Unit,
    onPlaySession: (StudioSessionItem) -> Unit,
    onShareSession: (StudioSessionItem) -> Unit,
) {
    var libraryFilter by remember { mutableStateOf("All") }

    val visibleSessions = remember(sessions, showLibraryOnly, libraryFilter) {
        if (!showLibraryOnly) {
            sessions.take(6)
        } else {
            when (libraryFilter) {
                "Cleaned" -> sessions.filter { it.isCleaned }
                "Video" -> sessions.filter { it.mediaType == MediaType.VIDEO }
                else -> sessions
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = {
            StudioFloatingPillDock(
                selectedTab = if (showLibraryOnly) StudioDockTab.LIBRARY else StudioDockTab.STUDIO,
                onSelectTab = onSelectDockTab,
                onQuickRecord = onStartRecord,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding()),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                item {
                    if (showLibraryOnly) {
                        LibraryHeader(
                            sessionCount = sessions.size,
                            onOpenSettings = onOpenSettings,
                        )
                    } else {
                        StudioHubHeader(onOpenSettings = onOpenSettings)
                    }
                }

                if (!showLibraryOnly) {
                    // Hero Record Tile + Asymmetric Import Bento Pair
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HeroRecordCard(onClick = onStartRecord)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BentoImportCard(
                                    title = stringResource(R.string.action_import_audio),
                                    formatBadge = "WAV / M4A",
                                    icon = Icons.Rounded.AudioFile,
                                    iconBg = MaterialTheme.colorScheme.primaryContainer,
                                    iconTint = MaterialTheme.colorScheme.primary,
                                    onClick = onImportAudio,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("btn_import_audio"),
                                )
                                BentoImportCard(
                                    title = stringResource(R.string.action_import_video),
                                    formatBadge = "MP4 / MOV",
                                    icon = Icons.Rounded.Movie,
                                    iconBg = MaterialTheme.colorScheme.tertiaryContainer,
                                    iconTint = MaterialTheme.colorScheme.tertiary,
                                    onClick = onImportVideo,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("btn_import_video"),
                                )
                            }
                        }
                    }

                    // Quick Tools Strip
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.label_quick_tools),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                QuickToolPill(
                                    label = stringResource(R.string.tool_trim),
                                    icon = Icons.Rounded.ContentCut,
                                    onClick = onQuickToolTrim,
                                    modifier = Modifier.weight(1f).testTag("tool_trim"),
                                )
                                QuickToolPill(
                                    label = stringResource(R.string.tool_boost),
                                    icon = Icons.Rounded.VolumeUp,
                                    onClick = onQuickToolBoost,
                                    modifier = Modifier.weight(1f).testTag("tool_boost"),
                                )
                                QuickToolPill(
                                    label = stringResource(R.string.tool_extract),
                                    icon = Icons.Rounded.MusicNote,
                                    onClick = onQuickToolExtract,
                                    modifier = Modifier.weight(1f).testTag("tool_extract"),
                                )
                            }
                        }
                    }
                } else {
                    // Library Filter Connected Pill Group
                    item {
                        ConnectedPillGroup(
                            items = listOf("All", "Cleaned", "Video"),
                            selectedItem = libraryFilter,
                            onSelect = { libraryFilter = it },
                            labelFor = { it },
                            tagPrefix = "library_filter",
                        )
                    }
                }

                // Recent Projects Header
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (showLibraryOnly) "All Sessions" else stringResource(R.string.label_recent_projects),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${visibleSessions.size} sessions",
                            style = StudioMonoStyles.small,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (visibleSessions.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = stringResource(R.string.empty_library_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.empty_library_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = visibleSessions,
                        key = { _, item -> item.id },
                    ) { index, session ->
                        val isRowPlaying = isPlaying && playingSessionId == session.id
                        RecentProjectRow(
                            session = session,
                            shape = segmentedCardShape(index, visibleSessions.size),
                            isRowPlaying = isRowPlaying,
                            onOpen = { onOpenSession(session) },
                            onPlay = { onPlaySession(session) },
                            onShare = { onShareSession(session) },
                            modifier = Modifier.padding(bottom = if (index < visibleSessions.lastIndex) 0.dp else 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioHubHeader(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScallopedCloverContainer(
                modifier = Modifier.size(44.dp),
                outerColor = MaterialTheme.colorScheme.primaryContainer,
                innerColor = null,
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.subtitle_on_device),
                    style = StudioMonoStyles.small,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Surface(
            onClick = onOpenSettings,
            modifier = Modifier
                .size(48.dp)
                .testTag("btn_header_settings"),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.cd_settings),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryHeader(sessionCount: Int, onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                text = stringResource(R.string.label_library_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "$sessionCount local 48 kHz sessions",
                style = StudioMonoStyles.small,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(
            onClick = onOpenSettings,
            modifier = Modifier.size(48.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.cd_settings),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun HeroRecordCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("btn_record_audio"),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.action_record_audio),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.action_record_subtitle),
                        style = StudioMonoStyles.small,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f),
                    )
                }
            }

            // Mini VU Bars
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.height(28.dp),
            ) {
                val heights = listOf(12.dp, 20.dp, 28.dp, 16.dp, 24.dp)
                heights.forEach { h ->
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(h)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary),
                    )
                }
            }
        }
    }
}

@Composable
private fun BentoImportCard(
    title: String,
    formatBadge: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 104.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(iconBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = formatBadge,
                    style = StudioMonoStyles.small,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun QuickToolPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RecentProjectRow(
    session: StudioSessionItem,
    shape: androidx.compose.ui.graphics.Shape,
    isRowPlaying: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accentColor = when {
        session.isCleaned -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val typeIcon = if (session.mediaType == MediaType.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.GraphicEq
    val typeIconTint = when {
        session.mediaType == MediaType.VIDEO -> MaterialTheme.colorScheme.secondary
        session.isCleaned -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val statusSuffix = if (session.isCleaned) "48 kHz" else "Original"
    val bars = if (session.isCleaned && session.waveformCleaned.isNotEmpty()) {
        session.waveformCleaned
    } else {
        session.waveformOriginal
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onOpen)
            .testTag("session_card_${session.id}"),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = null,
                        tint = typeIconTint,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MicroWaveform(bars = bars, color = accentColor)
                    Text(
                        text = "${formatDurationMmSs(session.durationMs)} • $statusSuffix",
                        style = StudioMonoStyles.small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    onClick = onPlay,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_play_${session.id}"),
                    shape = CircleShape,
                    color = if (session.isCleaned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (session.isCleaned) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isRowPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play ${session.title}",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Surface(
                    onClick = onShare,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_share_${session.id}"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share ${session.title}",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
