package com.tvtools.app.ui.settings

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.tvtools.app.AppLanguage
import com.tvtools.app.AppServices
import com.tvtools.app.BuildConfig
import com.tvtools.app.MainActivity
import com.tvtools.app.R
import com.tvtools.app.data.AppSettings
import com.tvtools.app.data.ColorBlindMode
import com.tvtools.app.data.DeviceProfile
import com.tvtools.app.data.Diagnostics
import com.tvtools.app.data.HapticStrength
import com.tvtools.app.data.Performance
import com.tvtools.app.data.RemoteLayout
import com.tvtools.app.data.RemoteSkin
import com.tvtools.app.data.ScreenshotStore
import com.tvtools.app.data.SoundIntensity
import com.tvtools.app.data.SoundPack
import com.tvtools.app.data.ThemeMode
import com.tvtools.app.data.ThemePack
import com.tvtools.app.data.TvDevice
import com.tvtools.app.data.UiDensity
import com.tvtools.app.service.OverlayBubbleService
import com.tvtools.app.ui.about.SupportSettingsEntry
import com.tvtools.app.ui.common.AppLanguagePicker
import com.tvtools.app.ui.common.TvPalette
import com.tvtools.app.ui.common.displayLabel
import com.tvtools.app.ui.common.findActivity
import com.tvtools.app.ui.common.rememberHaptics
import com.tvtools.app.ui.theme.AppearancePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Every advanced option lives on its own page; the home list stays short. */
private enum class SettingsPage { MAIN, APPEARANCE, ACCESSIBILITY, REMOTE, CONNECTION, MAINTENANCE }

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenAccess: () -> Unit,
    onOpenDebloatSource: () -> Unit,
) {
    val repo = AppServices.settings
    val settings by repo.state.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var language by remember(context, configuration) { mutableStateOf(AppLanguage.selected(context)) }
    var languagePicker by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(SettingsPage.MAIN) }
    val haptics = rememberHaptics()

    BackHandler(enabled = page != SettingsPage.MAIN) { page = SettingsPage.MAIN }

    when (page) {
        SettingsPage.MAIN -> SettingsHome(
            settings = settings,
            languageLabel = language.displayLabel(),
            onLanguage = { haptics(); languagePicker = true },
            onOpen = { target -> haptics(); page = target },
            onOpenSetup = { haptics(); onOpenSetup() },
            onOpenAccess = { haptics(); onOpenAccess() },
            onOpenDebloatSource = { haptics(); onOpenDebloatSource() },
            onOpenSupport = { haptics(); onOpenSupport() },
            onBack = onBack,
        )
        SettingsPage.APPEARANCE -> SettingsSubPage(R.string.appearance, onBack = { page = SettingsPage.MAIN }) {
            AppearancePage(settings)
        }
        SettingsPage.ACCESSIBILITY -> SettingsSubPage(R.string.settings_accessibility, onBack = { page = SettingsPage.MAIN }) {
            AccessibilityPage(settings)
        }
        SettingsPage.REMOTE -> SettingsSubPage(R.string.remote, onBack = { page = SettingsPage.MAIN }) {
            RemotePage(settings)
        }
        SettingsPage.CONNECTION -> SettingsSubPage(R.string.connection, onBack = { page = SettingsPage.MAIN }) {
            ConnectionPage(settings, onOpenSetup = { haptics(); onOpenSetup() }, onOpenAccess = { haptics(); onOpenAccess() })
        }
        SettingsPage.MAINTENANCE -> SettingsSubPage(R.string.settings_maintenance, onBack = { page = SettingsPage.MAIN }) {
            MaintenancePage(settings, onOpenDiagnostics)
        }
    }

    if (languagePicker) {
        AppLanguagePicker(
            selected = language,
            onDismiss = { languagePicker = false },
            onSelect = { choice ->
                languagePicker = false
                haptics()
                context.findActivity()?.let {
                    AppLanguage.set(it, choice)
                    language = choice
                }
            },
        )
    }
}

/** The whole settings home: three groups, one row per destination. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsHome(
    settings: AppSettings,
    languageLabel: String,
    onLanguage: () -> Unit,
    onOpen: (SettingsPage) -> Unit,
    onOpenSetup: () -> Unit,
    onOpenAccess: () -> Unit,
    onOpenDebloatSource: () -> Unit,
    onOpenSupport: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                SettingsCard {
                    SettingsRow(
                        icon = Icons.Filled.Language,
                        title = stringResource(R.string.settings_app_language),
                        summary = languageLabel,
                        onClick = onLanguage,
                    )
                    SettingsRow(
                        icon = Icons.Filled.Palette,
                        title = stringResource(R.string.appearance),
                        summary = appearanceSummary(settings),
                        onClick = { onOpen(SettingsPage.APPEARANCE) },
                    )
                    SettingsRow(
                        icon = Icons.Filled.SettingsRemote,
                        title = stringResource(R.string.remote),
                        summary = stringResource(settings.remoteSkin.labelRes),
                        onClick = { onOpen(SettingsPage.REMOTE) },
                    )
                    SettingsRow(
                        icon = Icons.Filled.Accessibility,
                        title = stringResource(R.string.settings_accessibility),
                        summary = accessibilitySummary(settings),
                        onClick = { onOpen(SettingsPage.ACCESSIBILITY) },
                    )
                }

                SettingsGroup(R.string.settings_your_tv) {
                    SettingsRow(
                        icon = Icons.Filled.Wifi,
                        title = stringResource(R.string.connection),
                        summary = stringResource(
                            if (settings.autoConnect) R.string.settings_auto_connect_on
                            else R.string.settings_auto_connect_off,
                        ),
                        onClick = { onOpen(SettingsPage.CONNECTION) },
                    )
                    SettingsRow(
                        icon = Icons.AutoMirrored.Filled.HelpOutline,
                        title = stringResource(R.string.settings_open_setup),
                        onClick = onOpenSetup,
                    )
                    SettingsRow(
                        icon = Icons.Filled.VpnKey,
                        title = stringResource(R.string.settings_device_access),
                        summary = stringResource(R.string.settings_device_access_summary),
                        onClick = onOpenAccess,
                    )
                }

                SettingsGroup(R.string.settings_app_group) {
                    SettingsRow(
                        icon = Icons.Filled.BugReport,
                        title = stringResource(R.string.settings_maintenance),
                        summary = stringResource(R.string.settings_maintenance_advanced_summary),
                        onClick = { onOpen(SettingsPage.MAINTENANCE) },
                    )
                    val context = LocalContext.current
                    val sourceLabel by produceState(
                        initialValue = com.tvtools.app.data.DebloatSource.BUNDLED_LABEL,
                    ) {
                        value = com.tvtools.app.data.DebloatSource.load(context).label
                    }
                    SettingsRow(
                        icon = Icons.Filled.CleaningServices,
                        title = stringResource(R.string.settings_debloat_list),
                        summary = sourceLabel,
                        onClick = onOpenDebloatSource,
                    )
                }

                SupportSettingsEntry(onClick = onOpenSupport)

                Text(
                    stringResource(R.string.settings_app_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}

/** One titled card of navigation rows. */
@Composable
private fun SettingsGroup(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp).semantics { heading() },
        )
        SettingsCard(content = content)
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

/** A destination row: icon, name, current value and a chevron. */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    summary: String? = null,
    onClick: () -> Unit,
) {
    val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    val value = summary?.takeIf { it.isNotBlank() }
    Surface(onClick = onClick, color = Color.Transparent) {
        if (value == null) {
            ListItem(
                headlineContent = { Text(title) },
                leadingContent = { Icon(icon, contentDescription = null) },
                trailingContent = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
                colors = colors,
            )
        } else {
            ListItem(
                headlineContent = { Text(title) },
                supportingContent = { Text(value) },
                leadingContent = { Icon(icon, contentDescription = null) },
                trailingContent = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
                colors = colors,
            )
        }
    }
}

/** A full page with its own title and back arrow; never an expanding panel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSubPage(
    @StringRes title: Int,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun appearanceSummary(settings: AppSettings): String {
    val theme = stringResource(settings.themeMode.labelRes)
    val accent = stringResource(settings.accent.labelRes)
    return "$theme · $accent"
}

@Composable
private fun accessibilitySummary(settings: AppSettings): String {
    val text = stringResource(R.string.settings_text_size_percent, (settings.fontScale * 100).toInt())
    val density = stringResource(settings.uiDensity.labelRes)
    return "$text · $density"
}

@Composable
private fun AppearancePage(settings: AppSettings) {
    val repo = AppServices.settings
    SettingsCard {
        AppearancePicker(
            settings = settings,
            onTheme = repo::setThemeMode,
            onAccent = repo::setAccent,
            onPreset = repo::setAppearance,
        )
        when (settings.themeMode) {
            ThemeMode.WHITE -> SettingNote(R.string.pure_white_surfaces_with_a_touch_of_gray)
            ThemeMode.AMOLED -> SettingNote(R.string.pure_black_surfaces_for_oled_screens)
            ThemeMode.AUTO -> SettingNote(R.string.light_7_00_19_00_dark_at)
            ThemeMode.SAND -> SettingNote(R.string.theme_sand_note)
            ThemeMode.ROSE -> SettingNote(R.string.theme_rose_note)
            ThemeMode.OCEAN -> SettingNote(R.string.theme_ocean_note)
            ThemeMode.GRAPHITE -> SettingNote(R.string.theme_graphite_note)
            else -> Unit
        }
    }
    SettingsGroup(R.string.settings_appearance_details) {
        SettingSwitch(
            R.string.home_preview_title,
            R.string.home_preview_description,
            settings.homePreview,
            repo::setHomePreview,
        )
        AppearanceOptions(settings)
    }
    SettingsGroup(R.string.tv_look_profiles) {
        LookProfiles()
    }
}

@Composable
private fun AccessibilityPage(settings: AppSettings) {
    val repo = AppServices.settings
    SettingsGroup(R.string.settings_reading_motion) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.text_size), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.settings_text_size_percent, (settings.fontScale * 100).toInt()))
        }
        val textSizeLabel = stringResource(R.string.text_size)
        Slider(
            value = settings.fontScale,
            onValueChange = repo::setFontScale,
            valueRange = 0.8f..2f,
            steps = 5,
            modifier = Modifier.semantics { contentDescription = textSizeLabel },
        )
        SettingSwitch(
            R.string.reduced_motion,
            R.string.no_press_scaling_or_springy_movement,
            settings.reducedMotion,
            repo::setReducedMotion,
        )
    }
    SettingsGroup(R.string.settings_display_details) {
        Text(stringResource(R.string.text_density), style = MaterialTheme.typography.titleSmall)
        ChoiceChips(UiDensity.entries, settings.uiDensity, { it.labelRes }, repo::setUiDensity)
        SettingSwitch(
            R.string.high_contrast,
            R.string.stronger_outlines_and_text_for_bright_rooms,
            settings.highContrast,
            repo::setHighContrast,
        )
        Text(stringResource(R.string.colour_blind_safe_signals), style = MaterialTheme.typography.titleSmall)
        ChoiceChips(ColorBlindMode.entries, settings.colorBlind, { it.labelRes }, repo::setColorBlind)
    }
}

@Composable
private fun RemotePage(settings: AppSettings) {
    val repo = AppServices.settings
    SettingsGroup(R.string.settings_remote_style) {
        RemoteStyleGrid(settings, repo::setRemoteSkin)
        SettingNote(R.string.layout_columns_d_pad_size_hidden_rows)
    }
    SettingsGroup(R.string.settings_remote_feedback) {
        SettingSwitch(
            R.string.haptic_feedback,
            R.string.vibrate_on_keys_and_buttons,
            settings.haptics,
            repo::setHaptics,
        )
        SettingSwitch(
            R.string.key_sounds,
            R.string.soft_click_on_remote_keys,
            settings.sounds,
            repo::setSounds,
        )
    }
    SettingsGroup(R.string.settings_remote_options_title) {
        RemoteOptions(settings)
    }
}

@Composable
private fun ConnectionPage(
    settings: AppSettings,
    onOpenSetup: () -> Unit,
    onOpenAccess: () -> Unit,
) {
    val repo = AppServices.settings
    SettingsGroup(R.string.settings_connection_behaviour) {
        SettingSwitch(
            R.string.auto_connect,
            R.string.reconnect_to_your_last_tv_on_launch,
            settings.autoConnect,
            repo::setAutoConnect,
        )
        SettingSwitch(
            R.string.settings_wake_on_wifi,
            R.string.settings_wake_on_wifi_summary,
            settings.wakeOnWifi,
            repo::setWakeOnWifi,
        )
    }
    SettingsGroup(R.string.settings_help_group) {
        SettingsRow(
            icon = Icons.AutoMirrored.Filled.HelpOutline,
            title = stringResource(R.string.settings_open_setup),
            onClick = onOpenSetup,
        )
        SettingsRow(
            icon = Icons.Filled.VpnKey,
            title = stringResource(R.string.settings_device_access),
            summary = stringResource(R.string.settings_device_access_summary),
            onClick = onOpenAccess,
        )
    }
}

@Composable
private fun MaintenancePage(settings: AppSettings, onOpenDiagnostics: () -> Unit) {
    val repo = AppServices.settings
    SettingsGroup(R.string.settings_maintenance_tools) {
        MaintenanceOptions(settings, onOpenDiagnostics)
        HorizontalDivider()
        SettingSwitch(
            R.string.check_updates_on_startup,
            R.string.check_updates_on_startup_summary,
            settings.checkUpdatesOnStartup,
            repo::setCheckUpdatesOnStartup,
        )
    }
}

@Composable
private fun SettingSwitch(
    @StringRes title: Int,
    @StringRes description: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val haptics = rememberHaptics()
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .toggleable(value = checked, role = Role.Switch, onValueChange = { haptics(); onChange(it) })
            .heightIn(min = 52.dp).padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            SettingNote(description)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingNote(@StringRes text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceChips(
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    onSelect: (T) -> Unit,
) {
    val haptics = rememberHaptics()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { haptics(); onSelect(option) },
                label = { Text(stringResource(label(option))) },
            )
        }
    }
}

/** Compact, two-column radio tiles replace the ragged remote-skin chip row. */
@Composable
private fun RemoteStyleGrid(settings: AppSettings, onSelect: (RemoteSkin) -> Unit) {
    val haptics = rememberHaptics()
    Column(
        Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RemoteSkin.entries.chunked(2).forEach { row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { skin ->
                    val selected = skin == settings.remoteSkin
                    val colors = MaterialTheme.colorScheme
                    Surface(
                        modifier = Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { haptics(); onSelect(skin) },
                            )
                            .heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
                        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) colors.primary else colors.outlineVariant,
                        ),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                stringResource(skin.labelRes),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            if (selected) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceOptions(settings: AppSettings) {
    val context = LocalContext.current
    val repo = AppServices.settings
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var matchStatus by remember { mutableStateOf<Int?>(null) }
    OutlinedButton(onClick = {
        haptics()
        scope.launch {
            matchStatus = R.string.capturing_tv_screen
            val color = withContext(Dispatchers.IO) { TvPalette.capture(context.applicationContext) }
            matchStatus = if (color != null) {
                repo.setTvColor(color)
                R.string.matched_tv_colors
            } else {
                R.string.connect_to_a_tv_first_then_retry
            }
        }
    }) { Text(stringResource(R.string.match_tv_colors_screenshot_palette)) }
    matchStatus?.let { SettingNote(it) }

    Text(stringResource(R.string.app_icon), style = MaterialTheme.typography.titleSmall)
    val iconLabels = mapOf("default" to R.string.settings_tv_icon, "remote" to R.string.remote, "mono" to R.string.mono)
    ChoiceChips(iconLabels.keys.toList(), settings.appIcon, iconLabels::getValue) { icon ->
        repo.setAppIcon(icon)
        setLauncherIcon(context, icon)
    }
    SettingNote(R.string.changes_the_launcher_icon_may_take_a)
    SettingSwitch(R.string.kids_theme, R.string.bigger_text_warm_palette_and_guest_mode,
        settings.kidsTheme, repo::setKidsTheme)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookProfiles() {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val prefs = AppServices.prefs
    val repo = AppServices.settings
    val connectedDevice by AppServices.adb.connections.collectAsState()
    val connectedHost = connectedDevice?.preferencesHost
    var savedDevices by remember { mutableStateOf<List<TvDevice>>(emptyList()) }
    var profiles by remember { mutableStateOf<Map<String, DeviceProfile>>(emptyMap()) }

    suspend fun reloadProfiles() {
        savedDevices = prefs.loadDevices()
        profiles = prefs.loadDeviceProfiles()
    }

    LaunchedEffect(connectedHost) { reloadProfiles() }

    SettingNote(R.string.a_saved_look_applies_automatically_when_you)
    OutlinedButton(
        enabled = connectedHost != null,
        onClick = {
            val host = connectedHost ?: return@OutlinedButton
            haptics()
            scope.launch {
                val layout = prefs.loadDeviceProfile(host)?.layout ?: RemoteLayout()
                prefs.saveDeviceProfile(host, repo.currentProfile().copy(layout = layout))
                reloadProfiles()
                Toast.makeText(context, R.string.look_saved_for_this_tv, Toast.LENGTH_SHORT).show()
            }
        },
    ) {
        Text(stringResource(if (connectedHost == null) R.string.connect_to_a_tv_to_save_its else R.string.save_current_look_for_this_tv))
    }
    if (savedDevices.isEmpty()) SettingNote(R.string.no_saved_tvs)
    savedDevices.forEach { device ->
        val profile = profiles[device.host] ?: return@forEach
        Column {
            Text(device.name, style = MaterialTheme.typography.titleSmall)
            Text(ThemePack.summary(profile, context), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    haptics()
                    repo.applyProfile(profile)
                    Toast.makeText(context, context.getString(R.string.applied_device_look, device.name), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.apply)) }
                TextButton(onClick = {
                    haptics()
                    scope.launch { prefs.forgetDeviceProfile(device.host); reloadProfiles() }
                }) { Text(stringResource(R.string.forget)) }
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            haptics()
            scope.launch {
                val profile = repo.currentProfile()
                val layout = connectedHost?.let { prefs.loadDeviceProfile(it)?.layout } ?: profile.layout
                shareTheme(context, profile.copy(layout = layout))
            }
        }) { Text(stringResource(R.string.share_look)) }
        OutlinedButton(onClick = {
            haptics()
            val profile = importTheme(context)
            if (profile == null) {
                Toast.makeText(context, R.string.copy_a_tv_tools_look_to_the, Toast.LENGTH_SHORT).show()
            } else {
                repo.applyProfile(profile)
                if (connectedHost != null) scope.launch {
                    prefs.saveDeviceProfile(connectedHost, profile)
                    reloadProfiles()
                }
                Toast.makeText(context, R.string.look_imported, Toast.LENGTH_SHORT).show()
            }
        }) { Text(stringResource(R.string.import_from_clipboard)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteOptions(settings: AppSettings) {
    val repo = AppServices.settings
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val overlayPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) {
            repo.setBubble(true)
            OverlayBubbleService.start(context)
            Toast.makeText(context, R.string.remote_bubble_is_on, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, R.string.overlay_permission_is_needed_for_the_bubble, Toast.LENGTH_SHORT).show()
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val message = if (granted) R.string.media_notifications_enabled else R.string.notifications_stay_off
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    Text(stringResource(R.string.settings_haptic_strength), style = MaterialTheme.typography.titleSmall)
    ChoiceChips(HapticStrength.entries, settings.hapticStrength, { it.labelRes }, repo::setHapticStrength)
    Text(stringResource(R.string.sound_pack), style = MaterialTheme.typography.titleSmall)
    ChoiceChips(SoundPack.entries, settings.soundPack, { it.labelRes }, repo::setSoundPack)
    Text(stringResource(R.string.sound_intensity), style = MaterialTheme.typography.titleSmall)
    ChoiceChips(SoundIntensity.entries, settings.soundIntensity, { it.labelRes }, repo::setSoundIntensity)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.sound_volume), modifier = Modifier.weight(1f))
        Text(stringResource(R.string.settings_sound_volume_percent, settings.soundVolume))
    }
    val soundVolumeLabel = stringResource(R.string.sound_volume)
    Slider(
        value = settings.soundVolume.toFloat(),
        onValueChange = { repo.setSoundVolume(it.roundToInt()) },
        valueRange = 0f..100f,
        steps = 9,
        modifier = Modifier.semantics { contentDescription = soundVolumeLabel },
    )
    SettingNote(if (settings.sounds) R.string.used_by_key_sounds else R.string.turn_on_key_sounds_above_to_hear)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            if (settings.soundVolume <= 0) {
                Toast.makeText(context, R.string.remote_preview_sound_volume_zero, Toast.LENGTH_SHORT).show()
            } else {
                scope.launch { previewKeyTone(settings.soundPack, settings.soundIntensity, settings.soundVolume) }
            }
        }) { Text(stringResource(R.string.remote_preview_key_sound)) }
        OutlinedButton(onClick = {
            // The strength profile, not the on/off switch: a test should still be felt.
            view.performHapticFeedback(
                when (settings.hapticStrength) {
                    HapticStrength.LIGHT -> HapticFeedbackConstants.KEYBOARD_TAP
                    HapticStrength.MEDIUM -> HapticFeedbackConstants.VIRTUAL_KEY
                    HapticStrength.STRONG -> HapticFeedbackConstants.LONG_PRESS
                },
            )
        }) { Text(stringResource(R.string.remote_test_vibration)) }
    }
    SettingNote(R.string.remote_preview_hint)
    SettingSwitch(R.string.expressive_shapes, R.string.scalloped_d_pad_dial_and_soft_spring,
        settings.expressiveShapes, repo::setExpressiveShapes)
    SettingSwitch(R.string.guest_mode, R.string.shows_only_the_remote_and_the_app,
        settings.guestMode, repo::setGuestMode)
    SettingSwitch(R.string.floating_remote_bubble, R.string.a_draggable_shortcut_over_other_apps_tap, settings.bubble) { enabled ->
        if (!enabled) {
            repo.setBubble(false)
            OverlayBubbleService.stop(context)
        } else if (Settings.canDrawOverlays(context)) {
            repo.setBubble(true)
            OverlayBubbleService.start(context)
        } else {
            overlayPermissionLauncher.launch(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)),
            )
        }
    }
    Text(stringResource(R.string.media_notification), style = MaterialTheme.typography.titleSmall)
    SettingNote(R.string.shows_what_is_playing_on_the_tv)
    OutlinedButton(onClick = {
        haptics()
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            Toast.makeText(context, R.string.notifications_are_already_allowed, Toast.LENGTH_SHORT).show()
        }
    }) { Text(stringResource(R.string.allow_media_notification)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaintenanceOptions(settings: AppSettings, onOpenDiagnostics: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    Text(stringResource(R.string.screenshots), style = MaterialTheme.typography.titleSmall)
    SettingNote(R.string.screenshots_are_only_taken_when_you_tap)
    Text(stringResource(R.string.keep_the_newest), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(10, 25, 50, 100, 0).forEach { limit ->
            FilterChip(
                selected = settings.screenshotLimit == limit,
                onClick = { haptics(); AppServices.settings.setScreenshotLimit(limit) },
                label = { Text(if (limit == 0) stringResource(R.string.unlimited) else limit.toString()) },
            )
        }
    }
    if (settings.screenshotLimit == 0) {
        SettingNote(R.string.old_screenshots_are_kept_until_you_delete)
    } else {
        Text(
            stringResource(R.string.screenshot_retention_limit, settings.screenshotLimit),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    OutlinedButton(onClick = {
        haptics()
        scope.launch {
            withContext(Dispatchers.IO) { ScreenshotStore.clear(context) }
            Toast.makeText(context, R.string.screenshot_gallery_cleared, Toast.LENGTH_SHORT).show()
        }
    }) { Text(stringResource(R.string.clear_screenshot_gallery)) }

    HorizontalDivider()
    Text(stringResource(R.string.performance), style = MaterialTheme.typography.titleSmall)
    var startupMs by remember { mutableStateOf(Performance.lastStartupMs(context)) }
    var jank by remember { mutableStateOf(Performance.lastJank(context)) }
    Text(startupMs?.let { stringResource(R.string.cold_start_duration, it) }
        ?: stringResource(R.string.cold_start_not_measured_yet), style = MaterialTheme.typography.bodySmall)
    Text(jank?.let { (bad, total) ->
        val percent = if (total > 0) (bad * 100f / total).toInt() else 0
        stringResource(R.string.last_session_jank, bad, total, percent)
    } ?: stringResource(R.string.frame_jank_not_measured_yet), style = MaterialTheme.typography.bodySmall)
    SettingNote(R.string.measured_on_this_phone_only_nothing_is)
    TextButton(onClick = {
        haptics()
        Performance.reset(context)
        startupMs = null
        jank = null
    }) { Text(stringResource(R.string.reset_measurements)) }

    HorizontalDivider()
    Text(stringResource(R.string.diagnostics), style = MaterialTheme.typography.titleSmall)
    var hasCrash by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        hasCrash = withContext(Dispatchers.IO) { Diagnostics.hasSavedCrash(context) }
    }
    SettingNote(if (!hasCrash) R.string.no_crashes_recorded_reports_stay_on_this
        else R.string.a_crash_report_was_saved_locally_copy)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { haptics(); onOpenDiagnostics() }) {
            Text(stringResource(R.string.diagnostic_attachment_report_title))
        }
        OutlinedButton(onClick = {
            haptics()
            scope.launch {
                val report = withContext(Dispatchers.IO) { Diagnostics.publicReport(context) }
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                    ClipData.newPlainText(context.getString(R.string.tv_tools_diagnostics), report),
                )
                Toast.makeText(context, R.string.diagnostics_copied_nothing_was_uploaded, Toast.LENGTH_SHORT).show()
            }
        }) { Text(stringResource(R.string.copy_diagnostics)) }
        if (hasCrash) {
            TextButton(onClick = {
                haptics()
                scope.launch {
                    withContext(Dispatchers.IO) { Diagnostics.clear(context) }
                    hasCrash = withContext(Dispatchers.IO) { Diagnostics.hasSavedCrash(context) }
                }
            }) { Text(stringResource(R.string.clear_crash)) }
        }
    }
}

/**
 * Play one key click exactly as the remote would, using the saved pack,
 * intensity and volume. Independent of the "key sounds" switch so the user can
 * audition a pack before turning sounds on.
 */
private suspend fun previewKeyTone(pack: SoundPack, intensity: SoundIntensity, volume: Int) {
    val level = volume.coerceIn(1, 100)
    val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, level) }.getOrNull() ?: return
    val toneType = when (pack) {
        SoundPack.SOFT -> ToneGenerator.TONE_PROP_ACK
        SoundPack.MECHANICAL -> ToneGenerator.TONE_PROP_BEEP2
        SoundPack.TV_BEEP -> ToneGenerator.TONE_PROP_BEEP
    }
    val durationMs = when (intensity) {
        SoundIntensity.LIGHT -> 20
        SoundIntensity.MEDIUM -> 40
        SoundIntensity.STRONG -> 70
    }
    try {
        runCatching { tone.startTone(toneType, durationMs) }
        // Let the tone finish before releasing the generator.
        delay(durationMs.toLong() + 150)
    } finally {
        runCatching { tone.release() }
    }
}

private fun shareTheme(context: Context, profile: DeviceProfile) {
    val share = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.tv_tools_look))
        putExtra(Intent.EXTRA_TEXT, ThemePack.encode(profile))
    }
    runCatching {
        context.startActivity(Intent.createChooser(share, context.getString(R.string.share_tv_tools_look)))
    }
}

private fun importTheme(context: Context): DeviceProfile? {
    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    val text = clip.getItemAt(0).coerceToText(context)?.toString() ?: return null
    return ThemePack.decode(text)
}

private fun setLauncherIcon(context: Context, selected: String) {
    val namespace = MainActivity::class.java.name.substringBeforeLast('.')
    val aliases = mapOf("default" to "MainDefault", "remote" to "MainRemote", "mono" to "MainMono")
    aliases.forEach { (key, alias) ->
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, "$namespace.$alias"),
                if (key == selected) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}


