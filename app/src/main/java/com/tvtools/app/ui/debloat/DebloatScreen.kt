@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tvtools.app.ui.debloat

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.R
import com.tvtools.app.data.DebloatRecord
import com.tvtools.app.data.DebloatRisk
import com.tvtools.app.data.DebloatSafety
import com.tvtools.app.data.DebloatSource
import com.tvtools.app.ui.common.EmptyState
import com.tvtools.app.ui.common.InfoCard
import com.tvtools.app.ui.labs.LabScaffold
import kotlinx.coroutines.flow.collect
import java.text.DateFormat
import java.util.Date

private const val CleanYourTv = "https://cleanyour.tv"
private const val CleanYourTvApp = "https://f-droid.org/en/packages/tv.cleanyour.app/"
private const val Tellyscope = "https://github.com/man15h/tellyscope"

@Composable
fun DebloatScreen(onBack: () -> Unit, onOpenSource: () -> Unit, vm: DebloatViewModel = viewModel()) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val linkError = stringResource(R.string.debloat_link_error)
    var showConfirm by remember { mutableStateOf(false) }

    fun openLink(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure {
            Toast.makeText(context, linkError, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(Unit) { DebloatSource.sourceChanges.collect { vm.refreshIndex() } }

    LabScaffold(stringResource(R.string.debloat_title), onBack) {
        LazyColumn(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.debloat_intro_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { SourceCard(ui, vm, onOpenSource) { url -> openLink(url) } }
            if (!ui.connected && !ui.loading) {
                item {
                    InfoCard(Modifier.fillMaxWidth()) {
                        EmptyState(
                            icon = Icons.Default.CleaningServices,
                            title = stringResource(R.string.debloat_no_tv),
                            body = stringResource(R.string.debloat_no_tv_body),
                        )
                    }
                }
            } else {
                item { DetectedCard(ui, vm) }
                item { SummaryRow(ui, vm) }
                if (ui.error != null && ui.profile != null) {
                    item {
                        InfoCard(Modifier.fillMaxWidth()) {
                            Text(
                                ui.error!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                val visibleRows = if (ui.showNotInstalled) ui.rows else ui.rows.filter { it.installed }
                if (visibleRows.isEmpty() && !ui.loading) {
                    item {
                        EmptyState(
                            icon = Icons.Default.CleaningServices,
                            title = stringResource(
                                if (ui.rows.isEmpty()) R.string.debloat_entries_empty
                                else R.string.debloat_no_installed,
                            ),
                        )
                    }
                    if (ui.rows.isNotEmpty() && !ui.showNotInstalled) {
                        item {
                            TextButton(onClick = { vm.setShowNotInstalled(true) }) {
                                Text(stringResource(R.string.debloat_show_not_installed))
                            }
                        }
                    }
                } else {
                    item { DebloatFilterRow(ui, vm) }
                    var currentGroup: String? = null
                    var started = false
                    visibleRows.forEach { row ->
                        if (!started || row.group != currentGroup) {
                            started = true
                            currentGroup = row.group
                            val group = row.group
                            item(key = "group-${group ?: ""}") {
                                GroupHeader(group, vm)
                            }
                        }
                        item(key = "pkg-${row.packageName}") {
                            PackageRow(row, vm, nested = row.group != null)
                        }
                    }
                }
                item { ActionArea(ui, vm, onConfirm = { showConfirm = true }) }
                item { HistoryCard(ui, vm) }
            }
            item { SafetyCard() }
            item { LinksCard { url -> openLink(url) } }
        }
    }

    if (showConfirm) {
        ConfirmDialog(
            count = ui.rows.count { it.selected && it.canDisable },
            packages = ui.rows.filter { it.selected && it.canDisable }.map { it.packageName },
            onDismiss = { showConfirm = false },
            onConfirm = {
                showConfirm = false
                vm.disableSelected()
            },
        )
    }
    if (ui.showProfilePicker) ProfilePicker(ui, vm)
}

/** Compact source chip with attribution, a change entry and a non-blocking warning. */
@Composable
private fun SourceCard(
    ui: DebloatUiState,
    vm: DebloatViewModel,
    onOpenSource: () -> Unit,
    openLink: (String) -> Unit,
) {
    InfoCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.debloat_source_current, ui.sourceLabel),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                if (ui.usedCache) {
                    Text(
                        stringResource(R.string.debloat_source_cache_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            TextButton(
                onClick = onOpenSource,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.debloat_source_change)) }
            IconButton(
                onClick = { vm.refreshIndex() },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.debloat_source_refresh),
                )
            }
        }
        ui.sourceUrl?.takeIf { it.isNotBlank() }?.let { url ->
            TextButton(
                onClick = { openLink(url) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.debloat_source_open_source)) }
        }
        ui.listError?.let { error ->
            Text(
                stringResource(
                    if (ui.usedCache) R.string.debloat_source_cached_warning
                    else R.string.debloat_source_fallback_warning,
                    error,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun DetectedCard(ui: DebloatUiState, vm: DebloatViewModel) {
    val profile = ui.profile
    InfoCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.debloat_detected_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(
                R.string.debloat_device_line,
                ui.identity?.model?.ifBlank { stringResource(R.string.debloat_unknown) }
                    ?: stringResource(R.string.debloat_unknown),
                ui.identity?.manufacturer?.ifBlank { stringResource(R.string.debloat_unknown) }
                    ?: stringResource(R.string.debloat_unknown),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.debloat_profile_line,
                profile?.tv ?: stringResource(R.string.debloat_unknown)),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.debloat_profile_meta,
                profile?.brand ?: stringResource(R.string.debloat_unknown),
                profile?.os ?: stringResource(R.string.debloat_unknown)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!profile?.notes.isNullOrBlank()) {
            Text(
                profile!!.notes,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (profile == null) {
            Text(
                ui.error ?: stringResource(R.string.debloat_profile_unmatched),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = { vm.openProfilePicker() },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(stringResource(
                if (profile == null) R.string.debloat_choose_tv else R.string.debloat_change_list,
            ))
        }
    }
}

@Composable
private fun SummaryRow(ui: DebloatUiState, vm: DebloatViewModel) {
    InfoCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(
                R.string.debloat_summary,
                ui.rows.count { it.installed },
                ui.rows.count { it.alreadyDisabled },
                ui.rows.count { it.selected },
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { vm.selectAll() }, enabled = !ui.busy,
                modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.debloat_select_all))
            }
            TextButton(onClick = { vm.clearSelection() }, enabled = !ui.busy,
                modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.debloat_clear_selection))
            }
            TextButton(onClick = { vm.refreshPackages() }, enabled = !ui.busy,
                modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.debloat_refresh))
            }
        }
    }
}

@Composable
private fun DebloatFilterRow(ui: DebloatUiState, vm: DebloatViewModel) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.debloat_packages_on_tv),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        FilterChip(
            selected = ui.showNotInstalled,
            onClick = { vm.setShowNotInstalled(!ui.showNotInstalled) },
            label = { Text(stringResource(R.string.debloat_show_not_installed)) },
        )
    }
}

@Composable
private fun GroupHeader(group: String?, vm: DebloatViewModel) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            group?.takeIf { it.isNotBlank() } ?: stringResource(R.string.debloat_group_other),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        TextButton(
            onClick = { vm.selectGroup(group.orEmpty()) },
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.debloat_group_select)) }
    }
}

@Composable
private fun PackageRow(row: DebloatRow, vm: DebloatViewModel, nested: Boolean = false) {
    val toggleLabel = stringResource(R.string.debloat_row_toggle, row.packageName)
    val reason = stringResource(
        if (row.protectedByHome) R.string.debloat_reason_home_live
        else DebloatSafety.reasonFor(row.packageName),
    )
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (nested) {
                    Modifier
                        .padding(start = 12.dp)
                        .drawBehind {
                            val x = 9.dp.toPx()
                            drawLine(
                                color = guideColor,
                                start = androidx.compose.ui.geometry.Offset(x, 0f),
                                end = androidx.compose.ui.geometry.Offset(x, size.height),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                        .padding(start = 12.dp)
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(
            checked = row.selected,
            onCheckedChange = if (row.canDisable) { { vm.toggle(row.packageName) } } else null,
            enabled = row.canDisable,
            modifier = Modifier.size(48.dp).semantics { contentDescription = toggleLabel },
        )
        Column(Modifier.weight(1f)) {
            Text(row.packageName, style = MaterialTheme.typography.bodyMedium)
            if (!row.note.isNullOrBlank()) {
                Text(
                    row.note!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (row.alreadyDisabled || !row.installed) {
                Text(
                    stringResource(if (row.alreadyDisabled) R.string.debloat_already_off
                    else R.string.debloat_not_installed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        RiskBadge(row.risk, reason)
    }
}

@Composable
private fun RiskBadge(risk: DebloatRisk, reason: String) {
    if (risk == DebloatRisk.SAFE) return
    val label = when (risk) {
        DebloatRisk.CAUTION -> R.string.debloat_risk_caution
        DebloatRisk.CORE -> R.string.debloat_risk_protected
        DebloatRisk.HOME -> R.string.debloat_risk_home
        DebloatRisk.SAFE -> R.string.debloat_reason_safe
    }
    val colors = MaterialTheme.colorScheme
    val container = when (risk) {
        DebloatRisk.CAUTION -> colors.errorContainer
        DebloatRisk.CORE -> colors.secondaryContainer
        DebloatRisk.HOME -> colors.tertiaryContainer
        DebloatRisk.SAFE -> colors.surfaceVariant
    }
    val onContainer = when (risk) {
        DebloatRisk.CAUTION -> colors.onErrorContainer
        DebloatRisk.CORE -> colors.onSecondaryContainer
        DebloatRisk.HOME -> colors.onTertiaryContainer
        DebloatRisk.SAFE -> colors.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(8.dp), color = container, contentColor = onContainer) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                .semantics { contentDescription = reason },
        )
    }
}

@Composable
private fun ActionArea(ui: DebloatUiState, vm: DebloatViewModel, onConfirm: () -> Unit) {
    val selected = ui.rows.count { it.selected && it.canDisable }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ui.busy) {
            LinearProgressIndicator(
                progress = {
                    if (ui.progressTotal > 0) ui.progressDone.toFloat() / ui.progressTotal else 0f
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.debloat_progress, ui.progressDone, ui.progressTotal),
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(
                onClick = { vm.cancel() },
                modifier = Modifier.heightIn(min = 48.dp).fillMaxWidth(),
            ) { Text(stringResource(R.string.debloat_cancel_work)) }
        }
        Button(
            onClick = onConfirm,
            enabled = selected > 0 && !ui.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.debloat_disable, selected)) }
        if (ui.message != null) {
            Text(ui.message!!, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun HistoryCard(ui: DebloatUiState, vm: DebloatViewModel) {
    InfoCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.debloat_history_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (ui.history.isEmpty()) {
            Text(stringResource(R.string.debloat_history_empty),
                style = MaterialTheme.typography.bodySmall)
        } else {
            ui.history.takeLast(8).asReversed().forEach { record -> HistoryRow(record) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                onClick = { vm.undoLast() },
                enabled = !ui.busy && ui.history.any { it.action == "DISABLED" && it.success },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.debloat_undo_last)) }
            TextButton(
                onClick = { vm.restoreAll() },
                enabled = !ui.busy && ui.history.any { it.action == "DISABLED" && it.success },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.debloat_restore_all)) }
        }
    }
}

@Composable
private fun HistoryRow(record: DebloatRecord) {
    val action = stringResource(
        if (record.action == "DISABLED") R.string.debloat_action_disabled
        else R.string.debloat_action_enabled,
    )
    val whenText = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        .format(Date(record.atMs))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(record.packageName, style = MaterialTheme.typography.bodySmall)
            Text("$action · $whenText", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!record.success) {
            Text(stringResource(R.string.debloat_history_failed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ConfirmDialog(count: Int, packages: List<String>, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.debloat_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.debloat_confirm_body, count))
                packages.take(8).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (packages.size > 8) {
                    Text(stringResource(R.string.debloat_confirm_more, packages.size - 8),
                        style = MaterialTheme.typography.bodySmall)
                }
                Text(stringResource(R.string.debloat_confirm_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.debloat_disable, count))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun ProfilePicker(ui: DebloatUiState, vm: DebloatViewModel) {
    ModalBottomSheet(
        onDismissRequest = { vm.dismissProfilePicker() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        val query = ui.query.trim()
        val filtered = ui.profiles.filter { profile ->
            query.isEmpty() || listOf(profile.id, profile.tv, profile.brand, profile.os)
                .any { it.contains(query, ignoreCase = true) }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(
                stringResource(R.string.debloat_picker_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            OutlinedTextField(
                value = ui.query,
                onValueChange = { vm.setQuery(it) },
                label = { Text(stringResource(R.string.debloat_profile_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(filtered, key = { it.id }) { profile ->
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .clickable {
                                vm.chooseProfile(profile.id)
                                vm.dismissProfilePicker()
                            }
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(profile.tv, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.debloat_profile_meta, profile.brand, profile.os),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LinksCard(openLink: (String) -> Unit) {
    InfoCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.debloat_links_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        LinkRow(Icons.Default.Public, R.string.debloat_official_title,
            R.string.debloat_official_desc, CleanYourTv, openLink)
        LinkRow(Icons.Default.Android, R.string.debloat_app_title,
            R.string.debloat_app_desc, CleanYourTvApp, openLink)
        LinkRow(Icons.Default.Science, R.string.debloat_tellyscope_title,
            R.string.debloat_tellyscope_desc, Tellyscope, openLink)
    }
}

@Composable
private fun LinkRow(
    icon: ImageVector,
    title: Int,
    description: Int,
    url: String,
    openLink: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(description), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { openLink(url) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.open))
        }
    }
}

@Composable
private fun SafetyCard() {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(24.dp))
                Text(
                    stringResource(R.string.debloat_safety_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(stringResource(R.string.debloat_safety_body), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.debloat_safety_restore), style = MaterialTheme.typography.bodySmall)
            Surface(shape = RoundedCornerShape(8.dp), color = colors.surface, contentColor = colors.onSurface) {
                Text(
                    stringResource(R.string.debloat_restore_command),
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }
}
