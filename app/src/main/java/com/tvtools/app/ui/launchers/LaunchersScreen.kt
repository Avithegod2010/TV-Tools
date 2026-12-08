@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tvtools.app.ui.launchers

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.R
import com.tvtools.app.data.LauncherCatalog
import com.tvtools.app.data.LauncherKind
import com.tvtools.app.data.RecommendedLauncher
import com.tvtools.app.ui.common.InfoCard
import com.tvtools.app.ui.labs.LabScaffold

/**
 * Launchers: a live preview of what the TV opens to, then one compact row per
 * recommendation. Details and actions live in a sheet so the screen stays short.
 */
@Composable
fun LaunchersScreen(onBack: () -> Unit, vm: LaunchersViewModel = viewModel()) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    var selected by remember { mutableStateOf<RecommendedLauncher?>(null) }

    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refresh()
                vm.capturePreview()
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(ui.message) {
        val message = ui.message ?: return@LaunchedEffect
        val text = when {
            message == "opened" -> context.getString(R.string.launchers_225_home_settings_opened)
            message.startsWith("failed") -> context.getString(R.string.launchers_225_home_settings_failed)
            else -> message
        }
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        vm.clearMessage()
    }

    LabScaffold(
        title = stringResource(R.string.launchers_225_title),
        onBack = onBack,
        action = {
            IconButton(onClick = {
                vm.refresh()
                vm.capturePreview()
            }) {
                Icon(Icons.Default.Refresh, stringResource(R.string.refresh))
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CurrentHomePreview(
                ui = ui,
                onRefresh = {
                    vm.refresh()
                    vm.capturePreview()
                },
                onChangeHome = vm::openHomeSettings,
            )

            LauncherCatalog.recommended.forEach { launcher ->
                CompactLauncherRow(
                    launcher = launcher,
                    installed = launcher.packageName in ui.installed,
                    current = launcher.packageName == ui.currentHomePackage,
                    onClick = { selected = launcher },
                )
            }

            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.launchers_225_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    selected?.let { launcher ->
        LauncherDetailsSheet(
            launcher = launcher,
            installed = launcher.packageName in ui.installed,
            current = launcher.packageName == ui.currentHomePackage,
            onDismiss = { selected = null },
            onOpenPage = { uri.openUri(launcher.homepage) },
            onChangeHome = {
                selected = null
                vm.openHomeSettings()
            },
        )
    }
}

@Composable
private fun CurrentHomePreview(
    ui: LaunchersUiState,
    onRefresh: () -> Unit,
    onChangeHome: () -> Unit,
) {
    val known = LauncherCatalog.byPackage(ui.currentHomePackage)
    val bitmap = remember(ui.previewPath) {
        ui.previewPath?.let { BitmapFactory.decodeFile(it) }
    }
    InfoCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.launchers_225_current_home),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRefresh, enabled = !ui.previewLoading) {
                Text(stringResource(R.string.refresh))
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            when {
                bitmap != null -> Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.launchers_225_current_home),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                ui.previewLoading -> CircularProgressIndicator()
                else -> Icon(
                    Icons.Default.Home,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            ui.loading -> Text(
                stringResource(R.string.launchers_225_checking),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ui.currentHome == null -> Text(
                stringResource(R.string.launchers_225_current_unknown),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                Text(
                    known?.name ?: ui.currentHomePackage.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    ui.currentHome.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        ui.error?.let {
            Text(
                stringResource(R.string.launchers_225_read_failed, it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        TextButton(
            onClick = onChangeHome,
            enabled = !ui.busy && ui.currentHome != null,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.launchers_225_change_home))
        }
    }
}

@Composable
private fun CompactLauncherRow(
    launcher: RecommendedLauncher,
    installed: Boolean,
    current: Boolean,
    onClick: () -> Unit,
) {
    val companion = launcher.kind == LauncherKind.COMPANION
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (companion) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (companion) Icons.Default.PhoneAndroid else Icons.Default.Home,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    launcher.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val status = when {
                    current -> stringResource(R.string.launchers_225_current)
                    installed -> stringResource(R.string.launchers_225_installed)
                    else -> stringResource(R.string.launchers_225_not_installed)
                }
                Text(
                    status,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        current -> MaterialTheme.colorScheme.primary
                        installed -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.outline
                    },
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LauncherDetailsSheet(
    launcher: RecommendedLauncher,
    installed: Boolean,
    current: Boolean,
    onDismiss: () -> Unit,
    onOpenPage: () -> Unit,
    onChangeHome: () -> Unit,
) {
    val companion = launcher.kind == LauncherKind.COMPANION
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                launcher.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (current) {
                Text(
                    stringResource(R.string.launchers_225_current),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                stringResource(launcher.description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                buildString {
                    append(stringResource(launcher.source))
                    append(" · ")
                    append(launcher.license)
                    launcher.latestVersion?.let { append(" · v$it") }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(
                    if (companion) R.string.launchers_225_install_phone_hint
                    else R.string.launchers_225_install_tv_hint,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (installed && !companion) {
                Text(
                    stringResource(R.string.launchers_225_installed_tv),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenPage, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.launchers_225_open_page))
                }
                if (!companion) {
                    Button(onClick = onChangeHome, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.launchers_225_change_home))
                    }
                }
            }
        }
    }
}
