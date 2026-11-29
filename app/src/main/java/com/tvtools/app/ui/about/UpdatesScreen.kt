@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tvtools.app.ui.about

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvtools.app.BuildConfig
import com.tvtools.app.R
import com.tvtools.app.update.AppUpdate
import com.tvtools.app.update.AppUpdater
import com.tvtools.app.update.StartupUpdates
import com.tvtools.app.update.UpdateFailure
import com.tvtools.app.update.UpdateFailureKind
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val update: AppUpdate) : UpdateState
    data class Downloading(val update: AppUpdate, val bytes: Long, val total: Long) : UpdateState
    data class Ready(val update: AppUpdate, val file: File) : UpdateState
    data class Failed(val reason: UpdateFailureKind, val update: AppUpdate? = null) : UpdateState
}

internal class UpdatesViewModel(application: Application) : AndroidViewModel(application) {
    private val updater = AppUpdater(application)
    private val currentState = MutableStateFlow<UpdateState>(
        StartupUpdates.candidate.value?.let { UpdateState.Available(it) } ?: UpdateState.Idle,
    )
    val state = currentState.asStateFlow()
    val supported = updater.isSupported
    private var operation: Job? = null

    init {
        if (supported) viewModelScope.launch {
            StartupUpdates.candidate.collect { update ->
                if (update != null) currentState.update { state ->
                    if (state == UpdateState.Idle) UpdateState.Available(update) else state
                }
            }
        }
    }

    fun check() {
        if (!supported || operation?.isActive == true) return
        val startupCheck = StartupUpdates.inFlightCheck()
        currentState.value = UpdateState.Checking
        operation = viewModelScope.launch {
            try {
                val update = if (startupCheck == null) updater.checkForUpdate() else startupCheck.await().getOrThrow()
                currentState.value = update?.let { UpdateState.Available(it) } ?: UpdateState.Current
            } catch (error: UpdateFailure) {
                currentState.value = UpdateState.Failed(error.kind)
            }
        }
    }

    fun download(update: AppUpdate) {
        if (!supported || operation?.isActive == true) return
        currentState.value = UpdateState.Downloading(update, 0, update.sizeBytes)
        operation = viewModelScope.launch {
            try {
                val file = updater.download(update) { bytes, total ->
                    currentState.update { current ->
                        if (current is UpdateState.Downloading && current.update === update) {
                            current.copy(bytes = bytes, total = total)
                        } else {
                            current
                        }
                    }
                }
                ensureActive()
                currentState.value = UpdateState.Ready(update, file)
            } catch (error: UpdateFailure) {
                ensureActive()
                currentState.value = UpdateState.Failed(error.kind, update)
            }
        }
    }

    fun cancelDownload() {
        val downloading = currentState.value as? UpdateState.Downloading ?: return
        currentState.value = UpdateState.Available(downloading.update)
        operation?.cancel()
    }

    fun installerIntent(file: File): Intent = updater.installerIntent(file)
}

@Composable
internal fun UpdatesScreen(onBack: () -> Unit, vm: UpdatesViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var permissionInfo by rememberSaveable { mutableStateOf(false) }
    val actionError = stringResource(R.string.updates_open_failure)

    fun launch(action: () -> Unit) {
        try {
            action()
        } catch (_: RuntimeException) {
            scope.launch { snackbar.showSnackbar(actionError) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.updates_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxWidth().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                InstalledVersion()
                if (!vm.supported) {
                    UpdatePanel(title = R.string.updates_unavailable) { }
                } else {
                    when (val value = state) {
                        UpdateState.Idle -> {
                            Text(stringResource(R.string.updates_github_explanation))
                            Button(onClick = vm::check, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.updates_check))
                            }
                        }
                        UpdateState.Checking -> UpdatePanel(R.string.updates_checking) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        UpdateState.Current -> UpdatePanel(R.string.updates_current) {
                            OutlinedButton(onClick = vm::check) { Text(stringResource(R.string.updates_check_again)) }
                        }
                        is UpdateState.Available -> {
                            UpdateDetails(value.update, onRelease = { launch { links.openUri(value.update.releaseUrl) } })
                            Button(onClick = { vm.download(value.update) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.updates_download,
                                    Formatter.formatShortFileSize(context, value.update.sizeBytes)))
                            }
                        }
                        is UpdateState.Downloading -> UpdatePanel(R.string.updates_downloading) {
                            val fraction = (value.bytes.toDouble() / value.total.coerceAtLeast(1L))
                                .toFloat().coerceIn(0f, 1f)
                            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                            Text(stringResource(
                                R.string.updates_progress,
                                Formatter.formatShortFileSize(context, value.bytes),
                                Formatter.formatShortFileSize(context, value.total),
                            ))
                            TextButton(onClick = vm::cancelDownload) { Text(stringResource(R.string.cancel)) }
                        }
                        is UpdateState.Ready -> UpdatePanel(R.string.updates_ready) {
                            Text(stringResource(R.string.updates_ready_summary))
                            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                                if (context.packageManager.canRequestPackageInstalls()) {
                                    launch { context.startActivity(vm.installerIntent(value.file)) }
                                } else {
                                    permissionInfo = true
                                }
                            }) {
                                Text(stringResource(R.string.updates_install))
                            }
                        }
                        is UpdateState.Failed -> UpdatePanel(R.string.updates_failed) {
                            Text(stringResource(value.reason.messageRes()))
                            OutlinedButton(onClick = {
                                val update = value.update
                                if (update == null) vm.check() else vm.download(update)
                            }) { Text(stringResource(R.string.updates_try_again)) }
                        }
                    }
                }
            }
        }
    }

    if (permissionInfo) {
        AlertDialog(
            onDismissRequest = { permissionInfo = false },
            title = { Text(stringResource(R.string.updates_permission_title)) },
            text = { Text(stringResource(R.string.updates_permission_body)) },
            confirmButton = {
                TextButton(onClick = {
                    permissionInfo = false
                    launch {
                        context.startActivity(Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.fromParts("package", context.packageName, null),
                        ))
                    }
                }) { Text(stringResource(R.string.updates_open_settings)) }
            },
            dismissButton = {
                TextButton(onClick = { permissionInfo = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun InstalledVersion() {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer)))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.SystemUpdate, contentDescription = null, Modifier.size(32.dp))
            Text(stringResource(R.string.updates_installed, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(stringResource(if (BuildConfig.IS_BETA) R.string.updates_beta_channel
                else R.string.updates_stable_channel))
        }
    }
}

@Composable
private fun UpdatePanel(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun UpdateDetails(update: AppUpdate, onRelease: () -> Unit) {
    UpdatePanel(R.string.updates_available) {
        Text(stringResource(R.string.about_version, update.versionName),
            style = MaterialTheme.typography.titleMedium)
        plainReleaseNotes(update.releaseNotes).takeIf { it.isNotEmpty() }?.let { notes ->
            Text(notes, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = onRelease) { Text(stringResource(R.string.updates_view_release)) }
    }
}

private fun plainReleaseNotes(markdown: String): String =
    markdown.take(1800).lineSequence().take(18).joinToString("\n") { line ->
        val text = line.trimStart()
        when {
            text.startsWith("#") -> text.trimStart('#', ' ')
            text.startsWith("- ") -> "• " + text.drop(2)
            else -> text
        }.replace("**", "").replace("`", "")
    }.trim()

@StringRes
private fun UpdateFailureKind.messageRes(): Int = when (this) {
    UpdateFailureKind.NETWORK -> R.string.updates_network_error
    UpdateFailureKind.METADATA -> R.string.updates_metadata_error
    UpdateFailureKind.STORAGE -> R.string.updates_storage_error
    UpdateFailureKind.INTEGRITY -> R.string.updates_integrity_error
    UpdateFailureKind.UNSUPPORTED -> R.string.updates_unavailable
}
