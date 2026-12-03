package com.tvtools.app.ui.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.annotation.StringRes
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.data.BackupManager
import com.tvtools.app.data.TvApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

enum class AppSort { NAME, SIZE, UPDATED }

internal enum class DestructiveAppAction(@StringRes val label: Int) {
    Uninstall(R.string.uninstall),
    ClearData(R.string.clear_data),
    Disable(R.string.disable),
}

internal data class DestructiveAppRequest(
    val action: DestructiveAppAction,
    val selection: AdbClient.DeviceSelection,
    val apps: List<TvApp>,
)

data class AppsUiState(
    val apps: List<TvApp> = emptyList(),
    val loading: Boolean = true,
    val search: String = "",
    val sort: AppSort = AppSort.NAME,
    val onlyRunning: Boolean = false,
    val runningPkgs: Set<String> = emptySet(),
    /** APK modification time per package (epoch seconds) — used by the "Updated" sort. */
    val updatedAt: Map<String, Long> = emptyMap(),
    val busyPkg: String? = null,
    val busyLabel: String? = null,
    val selection: Set<String> = emptySet(),
    val iconsLoaded: Int = 0,
    val iconsTotal: Int = 0,
) {
    /** True when the list is narrowed by a search term or the running-only filter. */
    val filtering: Boolean get() = search.isNotBlank() || onlyRunning

    val visible: List<TvApp>
        get() {
            var list = apps
            if (onlyRunning) list = list.filter { it.packageName in runningPkgs }
            if (search.isNotBlank()) {
                val q = search.trim().lowercase()
                list = list.filter {
                    (it.label ?: "").lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }
            return when (sort) {
                AppSort.NAME -> list.sortedBy { (it.label ?: it.packageName).lowercase() }
                AppSort.SIZE -> list.sortedByDescending { it.sizeBytes }
                AppSort.UPDATED -> list.sortedByDescending { updatedAt[it.packageName] ?: 0L }
            }
        }
}

/** A single reversible app action, captured before the change is applied. */
data class AppUndo(val label: String, val packageName: String, val reEnable: Boolean)

class AppsViewModel : ViewModel() {

    private val context: Context get() = TvToolsApp.instance
    private val adb = AppServices.adb

    private val _ui = MutableStateFlow(AppsUiState())
    val ui: StateFlow<AppsUiState> = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _undo = MutableStateFlow<AppUndo?>(null)
    val undo: StateFlow<AppUndo?> = _undo.asStateFlow()

    private val backupManager = BackupManager(context)
    private val iconDir = File(context.cacheDir, "app_icons").apply { mkdirs() }
    private val apkTmpDir = File(context.cacheDir, "apk_tmp").apply { mkdirs() }

    private var listedOn: AdbClient.DeviceSelection? = null
    private var listJob: Job? = null

    /** One APK's stat output: size in bytes plus last-modified time (epoch seconds). */
    private data class ApkStat(val sizeBytes: Long, val updated: Long)

    /** In-memory decoded icons: pkg -> (iconFile, mtime) */
    private val iconIndex = HashMap<String, Pair<File, Long>>()
    private val versionLookups = HashSet<String>()

    /** Auto icon loading budget (TV Wi-Fi is slow, so biggest APKs stay manual). */
    private val autoIconSizeLimit = 60L * 1024 * 1024

    init {
        viewModelScope.launch {
            adb.connections.collect { loadApps() }
        }
    }

    private fun loadApps() {
        listJob?.cancel()
        val selection = adb.deviceSelection
        listedOn = null
        _ui.value = _ui.value.copy(
            apps = emptyList(),
            loading = selection != null,
            selection = emptySet(),
            updatedAt = emptyMap(),
        )
        if (selection == null) return
        listJob = viewModelScope.launch {
            try {
                // NOTE: APK paths on modern Android contain '=' chars (/data/app/~~xxx==/...),
                // so parse in Kotlin and split at the LAST '=' — never in shell.
                val listing = adb.withDeviceSession(selection) {
                    adb.exec("pm list packages -f", timeoutMs = 60_000)
                }
                val entries = parsePackageListing(listing)

                // Batch-stat all APKs in a single shell roundtrip.
                val sizes = adb.withDeviceSession(selection) {
                    fetchSizes(entries.map { it.second }).also { adb.requireDeviceSession() }
                }

                val apps = entries.map { (pkg, path) ->
                    val system = isSystemApkPath(path)
                    TvApp(
                        packageName = pkg,
                        apkPath = path,
                        sizeBytes = sizes[path]?.sizeBytes ?: 0L,
                        isSystemApp = system,
                    )
                }

                // APK mtime is the best "last updated" signal available from a plain listing.
                val updatedAt = entries.mapNotNull { (pkg, path) ->
                    sizes[path]?.updated?.takeIf { it > 0L }?.let { pkg to it }
                }.toMap()

                // Attach any previously cached icons so they show instantly
                val withCachedIcons = apps.map { app ->
                    val f = File(iconDir, "${app.packageName}.png")
                    if (f.exists()) app.copy(iconPath = f.absolutePath) else app
                }
                _ui.value = _ui.value.copy(
                    iconsLoaded = withCachedIcons.count { it.iconPath != null },
                    iconsTotal = withCachedIcons.size,
                )
                listedOn = selection
                _ui.value = _ui.value.copy(apps = withCachedIcons, loading = false, updatedAt = updatedAt)
                loadRunningPkgs()
                autoLoadIcons(withCachedIcons)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(loading = false)
                _messages.emit(context.getString(R.string.load_apps_failed, e.message.orEmpty()))
            }
        }
    }

    /**
     * `stat` APK paths in small chunks → map path -> {size, mtime}.
     * Chunking matters: some TV adbd builds choke on long shell service strings.
     */
    private suspend fun fetchSizes(paths: List<String>): Map<String, ApkStat> {
        if (paths.isEmpty()) return emptyMap()
        val result = HashMap<String, ApkStat>()
        paths.chunked(20).forEach { chunk ->
            val quoted = chunk.joinToString(" ") { "'" + it.replace("'", "'\\''") + "'" }
            try {
                val out = adb.exec("stat -c '%s %Y %n' $quoted 2>/dev/null", timeoutMs = 30_000)
                out.replace("\r\n", "\n").lineSequence().forEach { line ->
                    val size = line.substringBefore(' ').toLongOrNull() ?: return@forEach
                    val rest = line.substringAfter(' ', "")
                    val updated = rest.substringBefore(' ').toLongOrNull() ?: 0L
                    val path = rest.substringAfter(' ', "").trim()
                    if (path.isNotEmpty()) result[path] = ApkStat(size, updated)
                }
            } catch (_: Exception) {
                // try the remaining chunks anyway
            }
        }
        // Fallback: single-file stat for anything a chunk missed (some adbd builds choke on batched args).
        paths.filter { it !in result }.take(60).forEach { path ->
            try {
                val quoted = "'" + path.replace("'", "'\\''") + "'"
                val single = adb.exec("stat -c '%s %Y' $quoted 2>/dev/null", timeoutMs = 10_000).trim()
                val size = single.substringBefore(' ').toLongOrNull()
                if (size != null) {
                    val updated = single.substringAfter(' ', "").toLongOrNull() ?: 0L
                    result[path] = ApkStat(size, updated)
                }
            } catch (_: Exception) {
            }
        }
        return result
    }

    private fun loadRunningPkgs() {
        viewModelScope.launch {
            try {
                val ps = adb.exec("ps -A -o NAME 2>/dev/null || ps -A")
                val running = ps.replace("\r\n", "\n").lineSequence()
                    .map { it.trim().substringAfterLast(' ').substringBefore(':') }
                    .filter { it.contains('.') }
                    .toSet()
                _ui.value = _ui.value.copy(runningPkgs = running)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Background icon loader for real app icons: pulls small APKs first so the grid
     * fills up quickly, then continues until every app ≤60 MB has its real icon.
     */
    private fun autoLoadIcons(apps: List<TvApp>) {
        viewModelScope.launch {
            val candidates = apps
                .filter { it.iconPath == null && it.sizeBytes in 1..autoIconSizeLimit }
                .sortedBy { it.sizeBytes }
            _ui.value = _ui.value.copy(iconsTotal = candidates.size, iconsLoaded = 0)
            val semaphore = Semaphore(1)
            candidates.forEachIndexed { index, app ->
                semaphore.withPermit { enrichOne(app, force = false) }
                _ui.value = _ui.value.copy(iconsLoaded = index + 1)
            }
        }
    }

    /** Force icon extraction for one app (any size), used by the "Load icon" action. */
    fun loadIconNow(app: TvApp) {
        if (_ui.value.busyPkg != null) return
        _ui.value = _ui.value.copy(busyPkg = app.packageName)
        viewModelScope.launch {
            try {
                enrichOne(app, force = true)
            } finally {
                _ui.value = _ui.value.copy(busyPkg = null)
            }
        }
    }

    private suspend fun enrichOne(app: TvApp, force: Boolean) {
        if (!force && app.sizeBytes > autoIconSizeLimit) return
        if (iconIndex.containsKey(app.packageName)) return

        val tmp = File(apkTmpDir, "${app.packageName}.apk")
        try {
            withContext(Dispatchers.IO) {
                adb.pullFile(app.apkPath, tmp)
            }
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val info = pm.getPackageArchiveInfo(tmp.absolutePath, 0) ?: return
            val ai = info.applicationInfo ?: return
            ai.sourceDir = tmp.absolutePath
            ai.publicSourceDir = tmp.absolutePath

            val label = runCatching { ai.loadLabel(pm)?.toString() }.getOrNull()
            val version = info.versionName
            val iconFile = File(iconDir, "${app.packageName}.png")
            runCatching {
                val drawable: Drawable = ai.loadIcon(pm)
                val bmp = drawable.toBitmap(96, 96, Bitmap.Config.ARGB_8888)
                iconFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            iconIndex[app.packageName] = iconFile to tmp.lastModified()

            updateApp(app.packageName) {
                it.copy(
                    label = label ?: it.label,
                    versionName = version ?: it.versionName,
                    iconPath = if (iconFile.exists()) iconFile.absolutePath else it.iconPath,
                )
            }
        } catch (_: Exception) {
            // ignore per-app failures
        } finally {
            tmp.delete()
        }
    }

    /**
     * Lazily fetch the version name via dumpsys (fast, ~0.15 s — no APK transfer).
     * Called when a row becomes visible.
     */
    fun ensureDetails(app: TvApp) {
        if (app.versionName != null) return
        synchronized(versionLookups) {
            if (!versionLookups.add(app.packageName)) return
        }
        viewModelScope.launch {
            try {
                val out = adb.exec(
                    "dumpsys package ${app.packageName} 2>/dev/null | grep -m1 versionName",
                    timeoutMs = 15_000,
                )
                val v = out.substringAfter("versionName=", "").trim()
                updateApp(app.packageName) { it.copy(versionName = v) }
            } catch (_: Exception) {
                // mark as checked so we don't retry constantly
                updateApp(app.packageName) { it.copy(versionName = "") }
            }
        }
    }

    private fun updateApp(pkg: String, transform: (TvApp) -> TvApp) {
        val apps = _ui.value.apps.map { if (it.packageName == pkg) transform(it) else it }
        _ui.value = _ui.value.copy(apps = apps)
    }

    /** Remember the inverse of a change, using the app as it was read before the change. */
    private fun rememberUndo(app: TvApp, reEnable: Boolean) {
        _undo.value = AppUndo(
            label = app.label ?: app.packageName,
            packageName = app.packageName,
            reEnable = reEnable,
        )
    }

    // ---------------- filters ----------------

    fun setSearch(q: String) { _ui.value = _ui.value.copy(search = q) }

    /** In-memory only — the chosen order is intentionally not persisted. */
    fun setSort(sort: AppSort) { _ui.value = _ui.value.copy(sort = sort) }

    // ---------------- selection & backup ----------------

    fun toggleSelection(pkg: String) {
        val sel = _ui.value.selection
        _ui.value = _ui.value.copy(selection = if (pkg in sel) sel - pkg else sel + pkg)
    }

    fun clearSelection() {
        _ui.value = _ui.value.copy(selection = emptySet())
    }

    fun backupSelected() {
        val apps = _ui.value.apps.filter { it.packageName in _ui.value.selection }
        if (apps.isEmpty() || _ui.value.busyLabel != null) return
        viewModelScope.launch {
            var ok = 0
            apps.forEachIndexed { index, app ->
                _ui.value = _ui.value.copy(
                    busyLabel = context.getString(R.string.backing_up_app_progress, index + 1, apps.size, app.label ?: app.packageName),
                )
                try {
                    backupManager.create(AppServices.adb, app)
                    ok++
                } catch (e: Exception) {
                    _messages.emit(context.getString(R.string.named_backup_failed, app.packageName, e.message.orEmpty()))
                }
            }
            _ui.value = _ui.value.copy(busyLabel = null)
            clearSelection()
            _messages.emit(context.getString(R.string.app_backups_created, ok))
        }
    }

    fun selectAll() {
        _ui.value = _ui.value.copy(selection = _ui.value.visible.map { it.packageName }.toSet())
    }

    /** External app-data backup (best effort; internal /data/data needs root). */
    fun backupDataSelected() {
        val apps = selectedApps()
        if (apps.isEmpty() || _ui.value.busyLabel != null) return
        viewModelScope.launch {
            var ok = 0
            apps.forEachIndexed { i, app ->
                _ui.value = _ui.value.copy(
                    busyLabel = context.getString(R.string.app_data_backup_progress, i + 1, apps.size, app.label ?: app.packageName),
                )
                try {
                    if (backupManager.createDataBackup(adb, app.packageName)) ok++
                } catch (_: Exception) {
                }
            }
            _ui.value = _ui.value.copy(busyLabel = null)
            _messages.emit(context.getString(R.string.app_data_backups_created, ok, apps.size))
        }
    }

    private fun selectedApps(): List<TvApp> = _ui.value.apps.filter { it.packageName in _ui.value.selection }

    fun forceStopSelected() {
        val apps = selectedApps()
        if (apps.isEmpty() || _ui.value.busyLabel != null) return
        viewModelScope.launch {
            apps.forEachIndexed { i, app ->
                _ui.value = _ui.value.copy(
                    busyLabel = context.getString(R.string.apps_stopping_progress, i + 1, apps.size, app.label ?: app.packageName),
                )
                try { adb.forceStopApp(app.packageName) } catch (_: Exception) {}
            }
            loadRunningPkgs()
            _ui.value = _ui.value.copy(busyLabel = null)
            _messages.emit(context.getString(R.string.apps_force_stopped, apps.size))
        }
    }

    fun downloadSelectedApks() {
        val apps = selectedApps()
        if (apps.isEmpty() || _ui.value.busyLabel != null) return
        viewModelScope.launch {
            val dir = File(context.getExternalFilesDir(null), "apks").apply { mkdirs() }
            apps.forEachIndexed { i, app ->
                _ui.value = _ui.value.copy(
                    busyLabel = context.getString(R.string.apps_extracting_progress, i + 1, apps.size, app.label ?: app.packageName),
                )
                try {
                    val safe = (app.label ?: app.packageName).replace(Regex("[^A-Za-z0-9._-]"), "_")
                    val out = File(dir, "$safe.apk")
                    withContext(Dispatchers.IO) { adb.pullFile(app.apkPath, out) }
                } catch (_: Exception) {
                }
            }
            _ui.value = _ui.value.copy(busyLabel = null)
            _messages.emit(context.getString(R.string.apks_saved_to_app_storage_documents))
        }
    }

    fun toggleRunning() { _ui.value = _ui.value.copy(onlyRunning = !_ui.value.onlyRunning) }

    // ---------------- actions ----------------

    private fun withBusy(pkg: String, block: suspend () -> String) {
        if (_ui.value.busyPkg != null || _ui.value.busyLabel != null) return
        _ui.value = _ui.value.copy(busyPkg = pkg)
        viewModelScope.launch {
            try {
                val out = block()
                if (out.isNotBlank()) _messages.emit(out.trim())
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.error_detail, e.message.orEmpty()))
            } finally {
                _ui.value = _ui.value.copy(busyPkg = null)
            }
        }
    }

    fun launch(app: TvApp) = withBusy(app.packageName) {
        adb.launchApp(app.packageName)
        context.getString(R.string.launching_named_app, app.label ?: app.packageName)
    }

    fun forceStop(app: TvApp) = withBusy(app.packageName) {
        adb.forceStopApp(app.packageName)
        loadRunningPkgs()
        context.getString(R.string.force_stopped_named_app, app.label ?: app.packageName)
    }

    internal fun prepareDestructiveAction(action: DestructiveAppAction, app: TvApp? = null): DestructiveAppRequest? {
        val selection = adb.deviceSelection
        if (_ui.value.busyLabel != null || _ui.value.busyPkg != null) return null
        if (selection == null || selection !== listedOn) {
            _messages.tryEmit(context.getString(R.string.network_changed))
            if (selection != null && !_ui.value.loading) loadApps()
            return null
        }
        val candidates = if (app == null) selectedApps() else listOf(app)
        val eligible = candidates.filter {
            !it.isSystemApp || action == DestructiveAppAction.ClearData ||
                (app != null && action == DestructiveAppAction.Disable)
        }
        if (eligible.isEmpty()) return null
        return DestructiveAppRequest(action, selection, eligible)
    }

    internal fun confirmDestructiveAction(request: DestructiveAppRequest) {
        if (_ui.value.busyLabel != null || _ui.value.busyPkg != null) return
        if (request.selection !== adb.deviceSelection || request.selection !== listedOn) {
            _messages.tryEmit(context.getString(R.string.network_changed))
            return
        }
        viewModelScope.launch {
            var successes = 0
            try {
                for ((index, app) in request.apps.withIndex()) {
                    val progress = when (request.action) {
                        DestructiveAppAction.Uninstall -> R.string.apps_uninstalling_progress
                        DestructiveAppAction.ClearData -> R.string.apps_clearing_progress
                        DestructiveAppAction.Disable -> R.string.apps_disabling_progress
                    }
                    _ui.value = _ui.value.copy(busyLabel = context.getString(
                        progress, index + 1, request.apps.size, app.label ?: app.packageName,
                    ))
                    val successful = adb.withDeviceSession(request.selection) {
                        val output = when (request.action) {
                            DestructiveAppAction.Uninstall -> adb.uninstallApp(app.packageName)
                            DestructiveAppAction.ClearData -> adb.clearAppData(app.packageName)
                            DestructiveAppAction.Disable -> adb.disableApp(app.packageName)
                        }.trim()
                        when (request.action) {
                            DestructiveAppAction.Disable -> output.endsWith("new state: disabled-user")
                            else -> output.equals("Success", ignoreCase = true)
                        }
                    }
                    if (!successful) continue
                    successes++
                    if (listedOn !== request.selection) continue
                    when (request.action) {
                        DestructiveAppAction.Uninstall -> {
                            _ui.value = _ui.value.copy(
                                apps = _ui.value.apps.filterNot { it.packageName == app.packageName },
                                selection = _ui.value.selection - app.packageName,
                                updatedAt = _ui.value.updatedAt - app.packageName,
                            )
                        }
                        DestructiveAppAction.Disable -> {
                            // Keep only the last successful app so a batch stays one undo.
                            rememberUndo(app, reEnable = true)
                            updateApp(app.packageName) { it.copy(enabled = false) }
                        }
                        DestructiveAppAction.ClearData -> Unit
                    }
                }
                val result = when {
                    successes != request.apps.size -> R.string.app_action_incomplete
                    request.action == DestructiveAppAction.Uninstall -> R.string.apps_uninstalled_count
                    request.action == DestructiveAppAction.ClearData -> R.string.app_data_cleared
                    else -> R.string.apps_disabled
                }
                val message = if (result == R.string.app_action_incomplete) {
                    context.getString(result, successes, request.apps.size)
                } else {
                    context.getString(result, successes)
                }
                _messages.emit(message)
            } catch (error: CancellationException) {
                throw error
            } catch (_: AdbClient.SelectedSessionLost) {
                _messages.emit(context.getString(R.string.network_changed))
            } catch (_: Exception) {
                _messages.emit(context.getString(R.string.app_action_incomplete, successes, request.apps.size))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null)
            }
        }
    }

    fun enable(app: TvApp) = withBusy(app.packageName) {
        adb.enableApp(app.packageName)
        rememberUndo(app, reEnable = false)
        updateApp(app.packageName) { it.copy(enabled = true) }
        context.getString(R.string.enabled_named_app, app.label ?: app.packageName)
    }

    /** Apply the inverse of the last reversible change. Clearing first prevents a double tap from running twice. */
    fun undoLast() {
        val action = _undo.value ?: return
        // withBusy would silently drop the action; keep it pending instead.
        if (_ui.value.busyPkg != null || _ui.value.busyLabel != null) return
        _undo.value = null
        if (action.reEnable) {
            withBusy(action.packageName) {
                adb.enableApp(action.packageName)
                updateApp(action.packageName) { it.copy(enabled = true) }
                context.getString(R.string.app_enabled_undo, action.label)
            }
        } else {
            withBusy(action.packageName) {
                adb.disableApp(action.packageName)
                updateApp(action.packageName) { it.copy(enabled = false) }
                context.getString(R.string.app_disabled_undo, action.label)
            }
        }
    }

    fun dismissUndo() {
        _undo.value = null
    }

    fun openOnTv(app: TvApp) = withBusy(app.packageName) {
        adb.openAppSettingsOnTv(app.packageName)
        context.getString(R.string.opened_app_info_on_tv)
    }

    /** Pull the APK to the phone's app-specific Download dir and share its path. */
    fun downloadApk(app: TvApp) = withBusy(app.packageName) {
        val dir = File(context.getExternalFilesDir(null), "apks").apply { mkdirs() }
        val safeName = (app.label ?: app.packageName).replace(Regex("[^A-Za-z0-9._-]"), "_")
        val out = File(dir, "$safeName.apk")
        withContext(Dispatchers.IO) { adb.pullFile(app.apkPath, out) }
        context.getString(R.string.apk_saved_path, out.absolutePath)
    }

    fun apkFileFor(app: TvApp): File {
        val dir = File(context.getExternalFilesDir(null), "apks").apply { mkdirs() }
        val safeName = (app.label ?: app.packageName).replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(dir, "$safeName.apk")
    }
}
