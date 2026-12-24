package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DeviceCapabilities
import com.example.model.ExportMode
import com.example.model.ModelDownloadState
import com.example.model.ModelTier
import com.example.model.StudioPreferencesData
import com.example.ui.components.ExpressiveCheckSwitch
import com.example.ui.components.StudioDockTab
import com.example.ui.components.StudioFloatingPillDock
import com.example.ui.components.formatFileSizeMb
import com.example.ui.components.segmentedCardShape
import com.example.ui.theme.StudioMonoStyles
import kotlin.math.roundToInt

@Composable
fun OfflineEnginesSettingsScreen(
    capabilities: DeviceCapabilities,
    isTier1OnnxBundled: Boolean,
    tier2DownloadState: ModelDownloadState,
    preferences: StudioPreferencesData,
    cacheSizeBytes: Long,
    onSelectDockTab: (StudioDockTab) -> Unit,
    onQuickRecord: () -> Unit,
    onSelectActiveTier: (ModelTier) -> Unit,
    onDownloadTier2: () -> Unit,
    onCancelTier2Download: () -> Unit,
    onDeleteTier2: () -> Unit,
    onToggleWindFilter: (Boolean) -> Unit,
    onCycleDefaultExportMode: () -> Unit,
    onClearCache: () -> Unit,
) {
    val activeTier = runCatching { ModelTier.valueOf(preferences.activeTierName) }
        .getOrDefault(ModelTier.DEFAULT)
    val defaultExportMode = runCatching { ExportMode.valueOf(preferences.defaultExportModeName) }
        .getOrDefault(ExportMode.AUDIO_M4A)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = {
            StudioFloatingPillDock(
                selectedTab = StudioDockTab.ENGINES,
                onSelectTab = onSelectDockTab,
                onQuickRecord = onQuickRecord,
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
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.settings_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.settings_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.settings_badge_offline),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }

                // Segmented Tonal Engine Cards
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // Card 1: Built-in Fast 48 kHz Engine (Tier 1 DPDFNet2 ONNX)
                        val tier1Active = activeTier == ModelTier.DEFAULT
                        Surface(
                            onClick = { onSelectActiveTier(ModelTier.DEFAULT) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("card_engine_fast"),
                            shape = segmentedCardShape(0, 2),
                            color = if (tier1Active) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.engine_fast_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        val statusMono = if (isTier1OnnxBundled) {
                                            "Ready • 10.0 MB • ONNX Runtime"
                                        } else {
                                            "DSP Fallback • Place dpdfnet2_48khz_hr.onnx in assets/models/"
                                        }
                                        Text(
                                            text = statusMono,
                                            style = StudioMonoStyles.small,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = if (tier1Active) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                    ) {
                                        Text(
                                            text = if (tier1Active) "Active" else "Ready",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (tier1Active) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.engine_fast_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Card 2: Heavy Noise Studio Engine (Tier 2 MossFormer2 INT8 ONNX)
                        val tier2Ready = tier2DownloadState is ModelDownloadState.Ready
                        val tier2Active = activeTier == ModelTier.PRO && tier2Ready
                        Surface(
                            onClick = {
                                if (tier2Ready && capabilities.isTier2Eligible) {
                                    onSelectActiveTier(ModelTier.PRO)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("card_engine_heavy"),
                            shape = segmentedCardShape(1, 2),
                            color = if (tier2Active) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.engine_heavy_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        val tier2Sub = when (tier2DownloadState) {
                                            is ModelDownloadState.Ready -> "Downloaded • ${formatFileSizeMb(tier2DownloadState.sizeBytes)} • Ready"
                                            is ModelDownloadState.Downloading -> "Downloading • ${(tier2DownloadState.progress * 100).roundToInt()}%"
                                            is ModelDownloadState.Verifying -> "Verifying SHA-256 checksum…"
                                            is ModelDownloadState.Error -> "Download paused • 94.3 MB"
                                            ModelDownloadState.NotDownloaded -> "On-Demand • 94.3 MB • INT8 ONNX"
                                        }
                                        Text(
                                            text = tier2Sub,
                                            style = StudioMonoStyles.small,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    val pillLabel = when {
                                        tier2Active -> "Active"
                                        tier2Ready -> "Ready"
                                        !capabilities.isTier2Eligible -> "Locked"
                                        else -> "Optional"
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = when {
                                            tier2Active -> MaterialTheme.colorScheme.primary
                                            tier2Ready -> MaterialTheme.colorScheme.primaryContainer
                                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                    ) {
                                        Text(
                                            text = pillLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when {
                                                tier2Active -> MaterialTheme.colorScheme.onPrimary
                                                tier2Ready -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                        )
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.engine_heavy_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                // Hardware Compatibility Verification Row (real DeviceCapabilityChecker)
                                val abiTag = if (capabilities.isArm64) "ARM64" else capabilities.primaryAbi.uppercase()
                                val sdotNote = if (capabilities.isArm64 && capabilities.hasAsimddp) " • SDOT" else ""
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (capabilities.isTier2Eligible) Icons.Rounded.Verified else Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = if (capabilities.isTier2Eligible) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.tertiary
                                        },
                                        modifier = Modifier.size(16.dp),
                                    )
                                    val compatText = if (capabilities.isTier2Eligible) {
                                        "Compatible • $abiTag • ${capabilities.totalRamGb} GB RAM$sdotNote"
                                    } else {
                                        "Requires ARM64 & >= 3.5 GB RAM ($abiTag • ${capabilities.totalRamGb} GB)"
                                    }
                                    Text(
                                        text = compatText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (capabilities.isTier2Eligible) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.tertiary
                                        },
                                    )
                                }

                                // Tier 2 Download / Progress / Delete Actions
                                if (capabilities.isTier2Eligible) {
                                    when (tier2DownloadState) {
                                        is ModelDownloadState.Downloading -> {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                LinearProgressIndicator(
                                                    progress = { tier2DownloadState.progress },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(8.dp)
                                                        .clip(CircleShape),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = "${formatFileSizeMb(tier2DownloadState.downloadedBytes)} / ${formatFileSizeMb(tier2DownloadState.totalBytes)}",
                                                        style = StudioMonoStyles.small,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Surface(
                                                        onClick = onCancelTier2Download,
                                                        modifier = Modifier
                                                            .height(48.dp)
                                                            .testTag("btn_cancel_tier2"),
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 14.dp),
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Text(stringResource(R.string.engine_cancel), style = MaterialTheme.typography.labelMedium)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        is ModelDownloadState.Verifying -> {
                                            LinearProgressIndicator(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(8.dp)
                                                    .clip(CircleShape),
                                                color = MaterialTheme.colorScheme.primary,
                                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            )
                                        }
                                        is ModelDownloadState.Ready -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                            ) {
                                                Surface(
                                                    onClick = onDeleteTier2,
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("btn_delete_tier2"),
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                    contentColor = MaterialTheme.colorScheme.secondary,
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 14.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Text(stringResource(R.string.engine_delete), style = MaterialTheme.typography.labelMedium)
                                                    }
                                                }
                                            }
                                        }
                                        is ModelDownloadState.Error, ModelDownloadState.NotDownloaded -> {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (tier2DownloadState is ModelDownloadState.Error) {
                                                    Text(
                                                        text = tier2DownloadState.message,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.error,
                                                    )
                                                }
                                                Surface(
                                                    onClick = onDownloadTier2,
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("btn_download_tier2"),
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.primary,
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 16.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Text(stringResource(R.string.engine_download), style = MaterialTheme.typography.labelMedium)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Segmented Studio Preferences
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_preferences),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )

                        // Row 1: 80 Hz Wind & Rumble Filter Switch
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = segmentedCardShape(0, 3),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.pref_wind_filter_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = stringResource(R.string.pref_wind_filter_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                ExpressiveCheckSwitch(
                                    checked = preferences.highPass80HzDefault,
                                    onCheckedChange = onToggleWindFilter,
                                    contentDesc = stringResource(R.string.pref_wind_filter_title),
                                    modifier = Modifier.testTag("switch_wind_filter"),
                                )
                            }
                        }

                        // Row 2: Default Export Format
                        Surface(
                            onClick = onCycleDefaultExportMode,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_default_export_format"),
                            shape = segmentedCardShape(1, 3),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.pref_default_export_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = defaultExportMode.shortLabel,
                                        style = StudioMonoStyles.small,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                        // Row 3: Storage & Wave Cache Cleanup
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = segmentedCardShape(2, 3),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.pref_cache_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${formatFileSizeMb(cacheSizeBytes)} temporary files",
                                        style = StudioMonoStyles.small,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Surface(
                                    onClick = onClearCache,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("btn_clean_up_cache"),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteSweep,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.pref_clean_up),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
