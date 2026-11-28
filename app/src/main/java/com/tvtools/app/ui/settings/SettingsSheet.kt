package com.tvtools.app.ui.settings

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.tvtools.app.AppLanguage
import com.tvtools.app.AppServices
import com.tvtools.app.MainActivity
import com.tvtools.app.R
import com.tvtools.app.data.Accent
import com.tvtools.app.data.AppSettings
import com.tvtools.app.data.ColorBlindMode
import com.tvtools.app.data.DeviceProfile
import com.tvtools.app.data.Diagnostics
import com.tvtools.app.data.HapticStrength
import com.tvtools.app.data.Performance
import com.tvtools.app.data.RemoteLayout
import com.tvtools.app.data.RemoteSkin
import com.tvtools.app.data.ScreenshotStore
import com.tvtools.app.data.SoundPack
import com.tvtools.app.data.ThemeMode
import com.tvtools.app.data.ThemePack
import com.tvtools.app.data.TvDevice
import com.tvtools.app.data.UiDensity
import com.tvtools.app.service.OverlayBubbleService
import com.tvtools.app.ui.common.TvPalette
import com.tvtools.app.ui.common.rememberHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val accentColors = mapOf(
    Accent.GREEN to Color(0xFF166D32),
    Accent.BLUE to Color(0xFF1565C0),
    Accent.VIOLET to Color(0xFF6A4CBF),
    Accent.ORANGE to Color(0xFFB45309),
    Accent.DYNAMIC to Color(0xFF8A8F98),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(onDismiss: () -> Unit, onOpenSetup: () -> Unit) {
    val repo = AppServices.settings
    val settings by repo.state.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var language by remember(context, configuration) { mutableStateOf(AppLanguage.selected(context)) }
    var languagePicker by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.settings),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 8.dp).semantics { heading() },
            )
            Surface(
                onClick = { haptics(); languagePicker = true },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_app_language)) },
                    supportingContent = { Text(language.label()) },
                    leadingContent = { Icon(Icons.Filled.Language, contentDescription = null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
            SettingsSection(R.string.connection) {
                SettingSwitch(R.string.auto_connect, R.string.reconnect_to_your_last_tv_on_launch,
                    settings.autoConnect, repo::setAutoConnect)
                Surface(onClick = { haptics(); onOpenSetup() }) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_open_setup)) },
                        leadingContent = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
            SettingsSection(R.string.appearance) {
                ChoiceChips(ThemeMode.entries, settings.themeMode, { it.labelRes }, repo::setThemeMode)
                when (settings.themeMode) {
                    ThemeMode.AMOLED -> SettingNote(R.string.pure_black_surfaces_for_oled_screens)
                    ThemeMode.AUTO -> SettingNote(R.string.light_7_00_19_00_dark_at)
                    else -> Unit
                }
                AdvancedSection(R.string.settings_appearance_advanced_summary) {
                    AppearanceOptions(settings)
                    LookProfiles()
                }
            }
            SettingsSection(R.string.settings_accessibility) {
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
                SettingSwitch(R.string.reduced_motion, R.string.no_press_scaling_or_springy_movement,
                    settings.reducedMotion, repo::setReducedMotion)
                AdvancedSection(R.string.settings_accessibility_advanced_summary) {
                    Text(stringResource(R.string.text_density), style = MaterialTheme.typography.titleSmall)
                    ChoiceChips(UiDensity.entries, settings.uiDensity, { it.labelRes }, repo::setUiDensity)
                    SettingSwitch(R.string.high_contrast, R.string.stronger_outlines_and_text_for_bright_rooms,
                        settings.highContrast, repo::setHighContrast)
                    Text(stringResource(R.string.colour_blind_safe_signals), style = MaterialTheme.typography.titleSmall)
                    ChoiceChips(ColorBlindMode.entries, settings.colorBlind, { it.labelRes }, repo::setColorBlind)
                }
            }
            SettingsSection(R.string.remote) {
                Text(stringResource(R.string.settings_remote_style), style = MaterialTheme.typography.titleSmall)
                ChoiceChips(RemoteSkin.entries, settings.remoteSkin, { it.labelRes }, repo::setRemoteSkin)
                SettingNote(R.string.layout_columns_d_pad_size_hidden_rows)
                SettingSwitch(R.string.haptic_feedback, R.string.vibrate_on_keys_and_buttons,
                    settings.haptics, repo::setHaptics)
                SettingSwitch(R.string.key_sounds, R.string.soft_click_on_remote_keys,
                    settings.sounds, repo::setSounds)
                AdvancedSection(R.string.settings_remote_advanced_summary) { RemoteOptions(settings) }
            }
            AdvancedSection(R.string.settings_maintenance_advanced_summary) { MaintenanceOptions(settings) }
            if (version.isNotEmpty()) {
                Text(
                    stringResource(R.string.settings_app_version, version),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }

    if (languagePicker) {
        LanguagePicker(
            selected = language,
            onDismiss = { languagePicker = false },
            onSelect = { choice ->
                languagePicker = false
                haptics()
                context.activity()?.let {
                    AppLanguage.set(it, choice)
                    language = choice
                }
            },
        )
    }
}

@Composable
private fun AppLanguage.label(): String =
    if (this == AppLanguage.SYSTEM) stringResource(R.string.settings_system_default) else nativeName()

@Composable
private fun LanguagePicker(
    selected: AppLanguage,
    onDismiss: () -> Unit,
    onSelect: (AppLanguage) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_app_language)) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                AppLanguage.entries.forEach { choice ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .selectable(
                                selected = choice == selected,
                                onClick = { onSelect(choice) },
                                role = Role.RadioButton,
                            )
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = choice == selected, onClick = null)
                        Text(choice.label())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SettingsSection(@StringRes title: Int, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider()
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        )
        body()
    }
}

@Composable
private fun AdvancedSection(@StringRes summary: Int, body: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberHaptics()
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth()) {
            Surface(onClick = { haptics(); expanded = !expanded }, color = Color.Transparent) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_advanced)) },
                    supportingContent = { Text(stringResource(summary)) },
                    trailingContent = {
                        val icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore
                        Icon(icon, stringResource(if (expanded) R.string.settings_collapse else R.string.settings_expand))
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
            if (expanded) {
                Column(
                    Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = body,
                )
            }
        }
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
            .heightIn(min = 52.dp).padding(vertical = 6.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceOptions(settings: AppSettings) {
    val context = LocalContext.current
    val repo = AppServices.settings
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var matchStatus by remember { mutableStateOf<Int?>(null) }
    Text(stringResource(R.string.accent_color), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Accent.entries.forEach { accent ->
            val selected = settings.accent == accent
            val label = stringResource(accent.labelRes)
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape)
                    .selectable(selected, role = Role.RadioButton) { haptics(); repo.setAccent(accent) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(36.dp)
                        .background(
                            if (accent == Accent.TV) Color(settings.tvColor) else accentColors.getValue(accent),
                            CircleShape,
                        )
                        .border(
                            width = if (selected) 3.dp else 0.dp,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                            shape = CircleShape,
                        ),
                )
            }
        }
    }
    SettingNote(settings.accent.labelRes)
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

    HorizontalDivider()
    Text(stringResource(R.string.tv_look_profiles), style = MaterialTheme.typography.titleSmall)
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

@Composable
private fun RemoteOptions(settings: AppSettings) {
    val repo = AppServices.settings
    val context = LocalContext.current
    val haptics = rememberHaptics()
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
    SettingNote(if (settings.sounds) R.string.used_by_key_sounds else R.string.turn_on_key_sounds_above_to_hear)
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
private fun MaintenanceOptions(settings: AppSettings) {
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
    var lastCrash by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        lastCrash = withContext(Dispatchers.IO) { Diagnostics.lastCrash(context) }
    }
    SettingNote(if (lastCrash == null) R.string.no_crashes_recorded_reports_stay_on_this
        else R.string.a_crash_report_was_saved_locally_copy)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            haptics()
            scope.launch {
                val report = withContext(Dispatchers.IO) { Diagnostics.copyReport(context) }
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                    ClipData.newPlainText(context.getString(R.string.tv_tools_diagnostics), report),
                )
                Toast.makeText(context, R.string.diagnostics_copied_nothing_was_uploaded, Toast.LENGTH_SHORT).show()
            }
        }) { Text(stringResource(R.string.copy_diagnostics)) }
        if (lastCrash != null) {
            TextButton(onClick = {
                haptics()
                scope.launch {
                    withContext(Dispatchers.IO) { Diagnostics.clear(context) }
                    lastCrash = null
                }
            }) { Text(stringResource(R.string.clear_crash)) }
        }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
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
