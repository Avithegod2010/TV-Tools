package com.tvtools.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tvtools.app.R
import kotlin.math.atan2
import kotlin.math.sqrt

/** Height the floating Remote button rises above the dock's top edge. */
internal val DockRise = 18.dp

private val DockButtonSize = 48.dp
private val DockNotchRadius = DockRise + 5.dp
private val DockFillet = 6.dp

/** A soft cut in the dock's top edge that cradles the raised Remote button. */
internal class NotchedDockShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val notch = with(density) { DockNotchRadius.toPx() }
        val fillet = with(density) { DockFillet.toPx() }
        val center = size.width / 2f
        val shoulder = sqrt((notch + fillet) * (notch + fillet) - fillet * fillet)
        val meet = Math.toDegrees(atan2(fillet.toDouble(), shoulder.toDouble())).toFloat()
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(center - shoulder, 0f)
            arcTo(Rect(Offset(center - shoulder, fillet), fillet), -90f, 90f - meet, false)
            arcTo(Rect(Offset(center, 0f), notch), 180f - meet, -(180f - 2 * meet), false)
            arcTo(Rect(Offset(center + shoulder, fillet), fillet), -180f + meet, 90f - meet, false)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        return Outline.Generic(path)
    }
}

/**
 * Five-destination dock with the Material You selected capsule and a notched centre
 * for the floating Remote action. Order is Overview, Apps, Remote, Files, Tweaks;
 * the last two are navigation actions, so they never carry a selected capsule.
 * In landscape the bar drops to icons only. Guests only see Apps and Remote.
 */
@Composable
internal fun TvDock(
    selectedTab: Int,
    guest: Boolean,
    remoteEnabled: Boolean,
    compact: Boolean = false,
    onSelect: (Int) -> Unit,
    onRemote: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTweaks: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val barHeight = if (compact) 48.dp else 60.dp
    val iconSize = if (compact) 20.dp else 22.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerHigh)
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .background(colors.surfaceContainerHigh, NotchedDockShape()),
        ) {
            Row(Modifier.fillMaxSize()) {
                // Overview is the device tools surface; guests never see it.
                if (!guest) {
                    DockSlot(
                        selected = selectedTab == 0,
                        icon = Icons.Default.Dashboard,
                        label = stringResource(R.string.dock_overview),
                        compact = compact,
                        iconSize = iconSize,
                    ) { onSelect(0) }
                }

                DockSlot(
                    selected = selectedTab == 1,
                    icon = Icons.Default.Apps,
                    label = stringResource(R.string.apps),
                    compact = compact,
                    iconSize = iconSize,
                ) { onSelect(1) }

                // Centre column stays empty; it exists to keep the raised button centred.
                Box(
                    modifier = Modifier.weight(if (guest) 2f else 1f).fillMaxHeight(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (!compact) {
                        Text(
                            stringResource(R.string.remote),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selectedTab == 4) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                }

                if (guest) {
                    // Balances the Apps slot so the Remote button stays dead-centre.
                    Spacer(Modifier.weight(1f).fillMaxHeight())
                } else {
                    DockSlot(
                        selected = false,
                        icon = Icons.Default.Folder,
                        label = stringResource(R.string.dock_files),
                        compact = compact,
                        iconSize = iconSize,
                    ) { onOpenFiles() }

                    DockSlot(
                        selected = false,
                        icon = Icons.Default.Tune,
                        label = stringResource(R.string.tweaks_title),
                        compact = compact,
                        iconSize = iconSize,
                    ) { onOpenTweaks() }
                }
            }

            Surface(
                onClick = onRemote,
                enabled = remoteEnabled,
                shape = CircleShape,
                color = if (selectedTab == 4) colors.primary else colors.primaryContainer,
                contentColor = if (selectedTab == 4) colors.onPrimary else colors.onPrimaryContainer,
                shadowElevation = if (remoteEnabled) 6.dp else 0.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = -DockRise)
                    .size(DockButtonSize),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.SettingsRemote,
                        contentDescription = stringResource(R.string.remote_control),
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.DockSlot(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    compact: Boolean,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isSelected = selected
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(onClick = onClick)
            // Merges icon + label into one target so TalkBack reads a single name.
            .semantics(mergeDescendants = true) {
                this.selected = isSelected
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isSelected) {
            Surface(
                shape = CircleShape,
                color = colors.primary.copy(alpha = 0.14f),
                modifier = Modifier
                    .height(if (compact) 40.dp else 46.dp)
                    .widthIn(min = if (compact) 40.dp else 72.dp),
            ) {}
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon,
                // Landscape hides the label, so the icon carries the name there.
                contentDescription = if (compact) label else null,
                modifier = Modifier.size(iconSize),
                tint = if (isSelected) colors.primary else colors.onSurfaceVariant,
            )
            if (!compact) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) colors.primary else colors.onSurfaceVariant,
                )
            }
        }
    }
}
