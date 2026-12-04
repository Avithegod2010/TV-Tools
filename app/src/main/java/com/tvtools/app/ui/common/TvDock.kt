package com.tvtools.app.ui.common

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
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
internal val DockRise = 26.dp

private val DockButtonSize = 56.dp

/** Deep cradle cut: the bar's top edge dips well past the button, as in the reference. */
private val DockNotchRadius = 40.dp

/** Large shoulder radius so the cut eases out of the top edge instead of meeting it sharply. */
private val DockFillet = 14.dp

/** Radius of the dark recess painted inside the cradle, behind the button. */
private val DockWellRadius = 52.dp

/** Widest the sliding selection pill may grow; narrower slots clamp it further. */
private val DockPillMaxWidth = 64.dp
private val DockPillInset = 8.dp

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
 * Five-destination dock with a sliding Material You selection pill and a notched centre
 * for the floating Remote action. Order is Overview, Apps, Remote, Files, Tweaks; the
 * Remote and Files entries are actions, so they never carry a selection pill.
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
    val barHeight = if (compact) 52.dp else 64.dp
    val iconSize = if (compact) 20.dp else 22.dp
    val remoteDescription = stringResource(R.string.remote_control)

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
                // Dark recess behind the bar; the notch below exposes it so the top
                // edge genuinely curves around the button instead of just shading it.
                .background(Color.Black.copy(alpha = 0.55f)),
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(colors.surfaceContainerHigh, NotchedDockShape()),
            )
            // Soft shadow under the button, fading into the bar.
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val center = Offset(
                            size.width / 2f,
                            (DockButtonSize / 2 - DockRise).toPx(),
                        )
                        val radius = DockWellRadius.toPx()
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to Color.Black.copy(alpha = 0.42f),
                                0.55f to Color.Black.copy(alpha = 0.16f),
                                1f to Color.Transparent,
                                center = center,
                                radius = radius,
                            ),
                            radius = radius,
                            center = center,
                        )
                    },
            )

            // Slots are equal fractions of the bar, so the pill position is plain
            // arithmetic on maxWidth: no onGloballyPositioned pass, no first-frame hop.
            // Guests get 4 units (Apps 1, centre 2, balance 1); otherwise 5.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val slotWidth = maxWidth / (if (guest) 4f else 5f)
                val pillWidthTarget = (slotWidth - DockPillInset)
                    .coerceAtMost(DockPillMaxWidth)
                    .coerceAtLeast(DockPillInset)
                // Only Overview, Apps and Tweaks are destinations that can stay selected.
                val activeSlot = if (guest) {
                    null
                } else {
                    when (selectedTab) {
                        0 -> 0
                        1 -> 1
                        5 -> 4
                        else -> null
                    }
                }
                // Remember the last real slot so the pill slides out of the slot it was
                // in when the timer lands on an action (Files/Remote) that has no pill.
                var anchorSlot by remember { mutableIntStateOf(activeSlot ?: 1) }
                LaunchedEffect(activeSlot) {
                    if (activeSlot != null) anchorSlot = activeSlot
                }
                val pillX by animateDpAsState(
                    targetValue = slotWidth * anchorSlot.toFloat() +
                        (slotWidth - pillWidthTarget) / 2f,
                    animationSpec = spring<Dp>(dampingRatio = 0.85f, stiffness = 450f),
                    label = "dockPillX",
                )
                val pillWidth by animateDpAsState(
                    targetValue = pillWidthTarget,
                    animationSpec = spring<Dp>(dampingRatio = 0.85f, stiffness = 450f),
                    label = "dockPillWidth",
                )
                val pillAlpha by animateFloatAsState(
                    targetValue = if (activeSlot != null) 1f else 0f,
                    animationSpec = tween(durationMillis = 140),
                    label = "dockPillAlpha",
                )

                // Drawn before the Row so the icons and labels always sit on top of it.
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = pillX)
                        .size(width = pillWidth, height = if (compact) 40.dp else 46.dp)
                        .alpha(pillAlpha)
                        .background(colors.primary.copy(alpha = 0.14f), CircleShape),
                ) {}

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
                            selected = selectedTab == 5,
                            icon = Icons.Default.Tune,
                            label = stringResource(R.string.dock_tweaks),
                            compact = compact,
                            iconSize = iconSize,
                        ) { onOpenTweaks() }
                    }
                }
            }

            Surface(
                onClick = onRemote,
                enabled = remoteEnabled,
                shape = CircleShape,
                color = if (selectedTab == 4) colors.primary else colors.primaryContainer,
                contentColor = if (selectedTab == 4) colors.onPrimary else colors.onPrimaryContainer,
                shadowElevation = if (remoteEnabled) 10.dp else 0.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = -DockRise)
                    .size(DockButtonSize),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    TellyRemoteIcon(
                        modifier = Modifier
                            .size(iconSize)
                            .semantics { contentDescription = remoteDescription },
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
    // Local copy so the semantics block below cannot shadow the parameter.
    val isSelected = selected
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            // No indication: the shared pill is the only selection feedback, and a
            // rectangular ripple under an animated capsule reads as a scrim.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            // Merges icon + label into one target so TalkBack reads a single name.
            .semantics(mergeDescendants = true) {
                this.selected = isSelected
            },
        contentAlignment = Alignment.Center,
    ) {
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
