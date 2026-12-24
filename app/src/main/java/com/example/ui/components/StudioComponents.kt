package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * M3 Expressive segmented tonal card shapes (24.dp outer / 6.dp inner).
 */
fun segmentedCardShape(index: Int, count: Int): Shape {
    if (count <= 1) return RoundedCornerShape(24.dp)
    return when (index) {
        0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
        count - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
        else -> RoundedCornerShape(6.dp)
    }
}

/**
 * Organic 12-lobe scalloped clover emblem matching Screen 1 logo & Screen 4 progress emblem.
 */
@Composable
fun ScallopedCloverContainer(
    modifier: Modifier = Modifier,
    outerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    innerColor: Color? = MaterialTheme.colorScheme.primaryContainer,
    lobeCount: Int = 12,
    rotationDegrees: Float = 0f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseR = size.minDimension * 0.44f
            val amp = size.minDimension * 0.055f

            val outerPath = buildScallopedPath(cx, cy, baseR, amp, lobeCount, rotationDegrees)
            drawPath(outerPath, color = outerColor)

            if (innerColor != null) {
                val innerPath = buildScallopedPath(
                    cx = cx,
                    cy = cy,
                    baseRadius = baseR * 0.82f,
                    amplitude = amp * 0.85f,
                    lobes = lobeCount,
                    rotationDeg = -rotationDegrees * 0.5f,
                )
                drawPath(innerPath, color = innerColor)
            }
        }
        content()
    }
}

private fun buildScallopedPath(
    cx: Float,
    cy: Float,
    baseRadius: Float,
    amplitude: Float,
    lobes: Int,
    rotationDeg: Float,
): Path {
    val steps = 180
    val rotRad = rotationDeg * PI / 180.0
    return Path().apply {
        for (i in 0..steps) {
            val theta = (2.0 * PI * i / steps) + rotRad
            val r = baseRadius + amplitude * cos(lobes * (theta - rotRad)).toFloat()
            val x = cx + r * cos(theta).toFloat()
            val y = cy + r * sin(theta).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/**
 * M3 Expressive chunky 16.dp pill-track slider with vertical capsule handle and >= 48.dp touch height.
 */
@Composable
fun ExpressiveChunkySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    handleColor: Color = MaterialTheme.colorScheme.onSurface,
    ringColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    testTagName: String = "chunky_slider",
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    var widthPx by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag(testTagName)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + frac * span)
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + frac * span)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
        ) {
            val trackH = 16.dp.toPx()
            val trackTop = (size.height - trackH) / 2f
            val cornerR = trackH / 2f
            val handleW = 6.dp.toPx()
            val handleH = 26.dp.toPx()
            val ringPad = 4.dp.toPx()

            // Inactive pill track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(cornerR, cornerR),
            )

            // Active pill fill
            val activeW = (size.width * fraction).coerceIn(trackH * 0.5f, size.width)
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(0f, trackTop),
                size = Size(activeW, trackH),
                cornerRadius = CornerRadius(cornerR, cornerR),
            )

            // Stop dot at right end
            if (fraction < 0.94f) {
                drawCircle(
                    color = handleColor.copy(alpha = 0.55f),
                    radius = 3.dp.toPx(),
                    center = Offset(size.width - 8.dp.toPx(), size.height / 2f),
                )
            }

            // Vertical capsule handle + tonal cutout ring
            val handleCenterX = (size.width * fraction).coerceIn(handleW, size.width - handleW)
            drawRoundRect(
                color = ringColor,
                topLeft = Offset(handleCenterX - handleW / 2f - ringPad, (size.height - handleH) / 2f - 2.dp.toPx()),
                size = Size(handleW + ringPad * 2f, handleH + 4.dp.toPx()),
                cornerRadius = CornerRadius(handleW, handleW),
            )
            drawRoundRect(
                color = handleColor,
                topLeft = Offset(handleCenterX - handleW / 2f, (size.height - handleH) / 2f),
                size = Size(handleW, handleH),
                cornerRadius = CornerRadius(handleW / 2f, handleW / 2f),
            )
        }
    }
}

/**
 * M3 Expressive Connected Pill Button Group where the active item morphs to a full pill
 * while inactive segments keep 6.dp inner corners and pill outer edges.
 */
@Composable
fun <T> ConnectedPillGroup(
    items: List<T>,
    selectedItem: T,
    onSelect: (T) -> Unit,
    labelFor: (T) -> String,
    modifier: Modifier = Modifier,
    iconFor: ((T) -> ImageVector?)? = null,
    height: Dp = 48.dp,
    unselectedContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    tagPrefix: String = "pill_group",
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val selected = item == selectedItem
            val shape = if (selected) {
                CircleShape
            } else {
                when (index) {
                    0 -> RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 6.dp, bottomEnd = 6.dp)
                    items.lastIndex -> RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 24.dp, bottomEnd = 24.dp)
                    else -> RoundedCornerShape(6.dp)
                }
            }

            val bgColor by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.primary else unselectedContainerColor,
                label = "pillBg",
            )
            val fgColor by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else unselectedContentColor,
                label = "pillFg",
            )

            Surface(
                onClick = { onSelect(item) },
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(height)
                    .testTag("${tagPrefix}_$index"),
                shape = shape,
                color = bgColor,
                contentColor = fgColor,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val icon = iconFor?.invoke(item)
                    if (icon != null && selected) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = labelFor(item),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * M3 Expressive Check-Thumb Switch matching Screen 6 (80 Hz Wind & Rumble Filter).
 */
@Composable
fun ExpressiveCheckSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDesc: String,
    modifier: Modifier = Modifier,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        label = "switchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "switchThumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "switchOffset",
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Switch
                contentDescription = contentDesc
            }
            .clickable(onClick = { onCheckedChange(!checked) }),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(32.dp)
                .clip(CircleShape)
                .background(trackColor)
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(thumbColor),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Crisp Canvas micro-waveform for Recent Projects and Library session cards.
 */
@Composable
fun MicroWaveform(
    bars: List<Float>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val display = remember(bars) {
        if (bars.isEmpty()) List(22) { i -> 0.25f + (i % 5) * 0.15f }
        else {
            val step = (bars.size / 22f).coerceAtLeast(1f)
            List(22) { idx -> bars[(idx * step).toInt().coerceIn(0, bars.lastIndex)] }
        }
    }

    Canvas(modifier = modifier.width(96.dp).height(14.dp)) {
        val barWidth = 2.dp.toPx()
        val gap = (size.width - barWidth * display.size) / (display.size - 1).coerceAtLeast(1)
        display.forEachIndexed { i, amp ->
            val h = (size.height * amp.coerceIn(0.18f, 1f)).coerceAtLeast(3.dp.toPx())
            val top = (size.height - h) / 2f
            val x = i * (barWidth + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, top),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

enum class StudioDockTab {
    STUDIO,
    LIBRARY,
    ENGINES,
}

/**
 * Floating M3 Expressive Pill Navigation Dock + Detached Coral Squircle Quick Record FAB.
 * Respects WindowInsets.navigationBars cleanly.
 */
@Composable
fun StudioFloatingPillDock(
    selectedTab: StudioDockTab,
    onSelectTab: (StudioDockTab) -> Unit,
    onQuickRecord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(64.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DockNavItem(
                    label = stringResource(R.string.nav_studio),
                    icon = Icons.Rounded.Home,
                    selected = selectedTab == StudioDockTab.STUDIO,
                    onClick = { onSelectTab(StudioDockTab.STUDIO) },
                    modifier = Modifier.weight(1f).testTag("dock_studio"),
                )
                DockNavItem(
                    label = stringResource(R.string.nav_library),
                    icon = Icons.Rounded.FolderOpen,
                    selected = selectedTab == StudioDockTab.LIBRARY,
                    onClick = { onSelectTab(StudioDockTab.LIBRARY) },
                    modifier = Modifier.weight(1f).testTag("dock_library"),
                )
                DockNavItem(
                    label = stringResource(R.string.nav_engines),
                    icon = Icons.Rounded.Memory,
                    selected = selectedTab == StudioDockTab.ENGINES,
                    onClick = { onSelectTab(StudioDockTab.ENGINES) },
                    modifier = Modifier.weight(1f).testTag("dock_engines"),
                )
            }
        }

        // Detached Expressive Coral Squircle FAB (64dp, 20dp corner radius)
        Surface(
            onClick = onQuickRecord,
            modifier = Modifier
                .size(64.dp)
                .testTag("fab_quick_record"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = stringResource(R.string.cd_quick_record),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun DockNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "dockBg",
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "dockFg",
    )

    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = CircleShape,
        color = bgColor,
        contentColor = fgColor,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

fun formatDurationMmSs(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

fun formatTimecodeWithTenths(durationMs: Long): String {
    val safe = durationMs.coerceAtLeast(0L)
    val mins = safe / 60_000L
    val secs = (safe % 60_000L) / 1000L
    val tenths = (safe % 1000L) / 100L
    return "%02d:%02d.%d".format(mins, secs, tenths)
}

fun formatFileSizeMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 100.0) "%.0f MB".format(mb) else "%.1f MB".format(mb)
}
