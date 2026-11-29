package com.tvtools.app.ui.onboarding

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tvtools.app.AppLanguage
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.data.Accent
import com.tvtools.app.data.AppSettings
import com.tvtools.app.data.ThemeMode
import com.tvtools.app.ui.common.AppLanguagePicker
import com.tvtools.app.ui.common.BrandMark
import com.tvtools.app.ui.common.displayLabel
import com.tvtools.app.ui.common.findActivity
import com.tvtools.app.ui.common.rememberHaptics

private val welcomeSwatches = mapOf(
    Accent.GREEN to Color(0xFF166D32),
    Accent.BLUE to Color(0xFF1565C0),
    Accent.VIOLET to Color(0xFF6A4CBF),
    Accent.ORANGE to Color(0xFFB45309),
    Accent.DYNAMIC to Color(0xFF8A8F98),
).filterKeys { it != Accent.DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }

@Composable
fun WelcomeScreen(onContinue: () -> Unit) {
    val repo = AppServices.settings
    val settings by repo.state.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var language by remember(context, configuration) { mutableStateOf(AppLanguage.selected(context)) }
    var showLanguages by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()

    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            WelcomeHero()
            Surface(
                onClick = { haptics(); showLanguages = true },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_app_language)) },
                    supportingContent = { Text(language.displayLabel()) },
                    leadingContent = { Icon(Icons.Filled.Language, contentDescription = null) },
                    trailingContent = { Icon(Icons.Filled.ExpandMore, contentDescription = null) },
                    colors = ListItemDefaults.colors(
                        containerColor = Color.Transparent,
                        headlineColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        supportingColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        leadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        trailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                )
            }
            WelcomeAppearance(
                settings = settings,
                onTheme = { haptics(); repo.setThemeMode(it) },
                onAccent = { haptics(); repo.setAccent(it) },
                onMotion = { haptics(); repo.setReducedMotion(it) },
                onResetAppearance = {
                    haptics()
                    val defaults = AppSettings()
                    repo.setThemeMode(defaults.themeMode)
                    repo.setAccent(defaults.accent)
                },
            )
            Button(
                onClick = { haptics(); onContinue() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.welcome_set_up_tv), modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }
            }
        }
    }

    if (showLanguages) {
        AppLanguagePicker(
            selected = language,
            onDismiss = { showLanguages = false },
            onSelect = {
                showLanguages = false
                haptics()
                context.findActivity()?.let { activity ->
                    AppLanguage.set(activity, it)
                    language = it
                }
            },
        )
    }
}

@Composable
private fun WelcomeHero() {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer) {
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.matchParentSize()) {
                val radius = size.minDimension * 0.45f
                repeat(3) { index ->
                    drawCircle(
                        color = colors.onPrimaryContainer.copy(alpha = 0.08f),
                        radius = radius + (index * 16).dp.toPx(),
                        center = Offset(size.width, 0f),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(shape = MaterialTheme.shapes.large, color = colors.primary) {
                    BrandMark(
                        modifier = Modifier.padding(8.dp),
                        size = 44.dp,
                        tint = colors.onPrimary,
                        screenTint = colors.primary,
                    )
                }
                Text(
                    stringResource(R.string.welcome_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(stringResource(R.string.welcome_description), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeAppearance(
    settings: AppSettings,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    onMotion: (Boolean) -> Unit,
    onResetAppearance: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val defaults = AppSettings()
    Surface(
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.welcome_theme),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = mode == settings.themeMode,
                        onClick = { onTheme(mode) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        label = { Text(stringResource(mode.labelRes)) },
                    )
                }
            }
            Text(
                stringResource(R.string.accent_color),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                welcomeSwatches.forEach { (accent, swatch) ->
                    val selected = accent == settings.accent
                    val label = stringResource(accent.labelRes)
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape)
                            .selectable(selected, role = Role.RadioButton) { onAccent(accent) }
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp).background(swatch, CircleShape)
                                .border(1.dp, colors.outline, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Surface(shape = CircleShape, color = colors.surface) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        modifier = Modifier.padding(2.dp).size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Text(
                stringResource(settings.accent.labelRes),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            if (settings.themeMode != defaults.themeMode || settings.accent != defaults.accent) {
                TextButton(onClick = onResetAppearance, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.welcome_reset_appearance))
                }
            }
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .toggleable(settings.reducedMotion, role = Role.Switch, onValueChange = onMotion)
                    .heightIn(min = 52.dp)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.reduced_motion), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.no_press_scaling_or_springy_movement),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = settings.reducedMotion, onCheckedChange = null)
            }
        }
    }
}
