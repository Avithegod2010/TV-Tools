package com.tvtools.app.ui.tools

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvtools.app.AppServices
import com.tvtools.app.R
import com.tvtools.app.TvToolsApp
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.data.ScreenshotStore
import com.tvtools.app.transfer.PackageState
import com.tvtools.app.transfer.TransferKind
import com.tvtools.app.transfer.TransferStage
import com.tvtools.app.transfer.TransferTask
import com.tvtools.app.ui.common.formatBytes
import com.tvtools.app.ui.common.isTransferFileName
import com.tvtools.app.ui.common.transferErrorDetail
import com.tvtools.app.ui.common.withStagedUpload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException

data class ToolsUiState(
    val screenshot: ImageBitmap? = null,
    val screenshotLoading: Boolean = false,
    val busyLabel: String? = null,
    val progress: Float = -1f, // -1 = indeterminate/none
    val install: InstallProgress? = null,
    /** True while the last install can be started again from its remembered source. */
    val canRetryInstall: Boolean = false,
)

data class PhoneAppItem(
    val label: String,
    val packageName: String,
    val icon: android.graphics.drawable.Drawable?,
    val apkPaths: List<String>,
)

class ToolsViewModel : ViewModel() {

    private val context: Context get() = TvToolsApp.instance
    private val adb = AppServices.adb

    private val _ui = MutableStateFlow(ToolsUiState())
    val ui: StateFlow<ToolsUiState> = _ui.asStateFlow()

    /** Newest-first history of finished installs for this session (never persisted). */
    private val _installHistory = MutableStateFlow<List<InstallRecord>>(emptyList())
    val installHistory: StateFlow<List<InstallRecord>> = _installHistory.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _phoneApps = MutableStateFlow<List<PhoneAppItem>>(emptyList())
    val phoneApps: StateFlow<List<PhoneAppItem>> = _phoneApps.asStateFlow()

    private val _phoneAppsLoading = MutableStateFlow(false)
    val phoneAppsLoading: StateFlow<Boolean> = _phoneAppsLoading.asStateFlow()

    /** IDs of the tools pinned to the quick grid. */
    private val _favorites = MutableStateFlow(ToolCatalog.defaultIds)
    val favorites: StateFlow<List<String>> = _favorites.asStateFlow()

    /** Installs already counted in the session history, so a recomposition cannot duplicate one. */
    private val recordedTerminals = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            // The coordinator outlives this screen, so returning to Tools reattaches the
            // live card instead of starting from nothing.
            AppServices.transfers.tasks.collect { tasks ->
                val installs = tasks.filter { it.kind == TransferKind.INSTALL }
                val current = installs.lastOrNull { !it.isFinished } ?: installs.lastOrNull()
                _ui.update { state ->
                    state.copy(
                        install = current?.toInstallProgress(),
                        canRetryInstall = current != null &&
                            (current.stage == TransferStage.FAILED ||
                                current.stage == TransferStage.INTERRUPTED),
                    )
                }
                installs.filter { it.stage == TransferStage.DONE || it.stage == TransferStage.FAILED }
                    .forEach { task ->
                        if (recordedTerminals.add(task.id)) addInstallRecord(task)
                    }
            }
        }
        viewModelScope.launch {
            AppServices.transfers.messages.collect { _messages.emit(it) }
        }
        viewModelScope.launch {
            val saved = AppServices.prefs.loadToolFavorites()
            if (saved == ToolCatalog.legacyDefaultIds) {
                // Never customised on an older build: adopt the 2.2.5 grid once.
                _favorites.value = ToolCatalog.defaultIds
                AppServices.prefs.saveToolFavorites(ToolCatalog.defaultIds)
            } else {
                _favorites.value = saved?.let(ToolCatalog::normalized) ?: ToolCatalog.defaultIds
            }
        }
    }

    fun setFavorites(ids: List<String>) {
        val clean = ToolCatalog.normalized(ids)
        _favorites.value = clean
        viewModelScope.launch { AppServices.prefs.saveToolFavorites(clean) }
    }

    fun toggleFavorite(id: String) {
        val current = _favorites.value
        setFavorites(if (id in current) current - id else current + id)
    }

    fun resetFavorites() = setFavorites(ToolCatalog.defaultIds)

    fun selectAllFavorites() = setFavorites(ToolCatalog.all.map { it.id })

    private var deviceName: String = "TV"

    private val _uploadPath = MutableStateFlow("/sdcard/Download")
    val uploadPath: StateFlow<String> = _uploadPath.asStateFlow()

    private val _folderBrowser = MutableStateFlow<FolderBrowserState?>(null)
    val folderBrowser: StateFlow<FolderBrowserState?> = _folderBrowser.asStateFlow()

    /** Set by the Tools tab so captures are filed per TV. */
    fun setDevice(name: String) {
        if (name.isNotBlank()) deviceName = name
        val host = adb.connectedDevice?.preferencesHost ?: return
        viewModelScope.launch {
            AppServices.prefs.loadUploadPath(host)?.let { _uploadPath.value = it }
        }
    }

    fun openUploadDestination() {
        browseUploadFolder(_uploadPath.value)
    }

    fun closeUploadDestination() {
        _folderBrowser.value = null
    }

    fun browseUploadFolder(path: String) {
        val clean = path.trim().trimEnd('/').ifBlank { "/sdcard" }
        _folderBrowser.value = FolderBrowserState(path = clean, loading = true)
        viewModelScope.launch {
            try {
                val session = adb.deviceSelection
                    ?: throw java.io.IOException(context.getString(R.string.network_no_session))
                val out = adb.withDeviceSession(session) {
                    adb.exec("ls -p ${shellQuote(clean)} 2>/dev/null", timeoutMs = 15_000)
                }
                val folders = out.replace("\r\n", "\n").lineSequence()
                    .map { it.trim() }
                    .filter { it.endsWith("/") }
                    .map { it.removeSuffix("/") }
                    .filter { it.isNotBlank() && it != "." && it != ".." }
                    .sortedWith(String.CASE_INSENSITIVE_ORDER)
                    .toList()
                _folderBrowser.value = FolderBrowserState(clean, folders)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _folderBrowser.value = FolderBrowserState(
                    path = clean,
                    error = context.getString(
                        R.string.upload_destination_failed,
                        context.transferErrorDetail(e),
                    ),
                )
            }
        }
    }

    fun createUploadFolder(name: String) {
        val state = _folderBrowser.value ?: return
        val safe = name.trim().replace("/", "").take(64)
        if (safe.isBlank()) return
        viewModelScope.launch {
            runCatching { adb.mkdir(state.path.trimEnd('/') + "/" + safe) }
            browseUploadFolder(state.path)
        }
    }

    fun useUploadFolder() {
        val path = _folderBrowser.value?.path?.trimEnd('/')?.ifBlank { "/sdcard/Download" }
            ?: return
        if (!path.startsWith("/")) return
        _uploadPath.value = path
        _folderBrowser.value = null
        val host = adb.connectedDevice?.preferencesHost
        viewModelScope.launch {
            runCatching { adb.mkdir(path) }
            if (host != null) AppServices.prefs.saveUploadPath(host, path)
        }
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    val screenshotFile: File
        get() = File(File(context.cacheDir, "share/screenshot"), "tv_screenshot.png")

    private suspend fun captureScreenshotFile() {
        val file = screenshotFile
        file.parentFile?.mkdirs()
        adb.screencap(file)
    }

    private suspend fun captureWithReconnect() {
        if (!adb.isConnected && adb.reconnect() != AdbClient.ConnectResult.Success) {
            throw java.io.IOException(context.getString(R.string.network_no_session))
        }
        try {
            withContext(Dispatchers.IO) { captureScreenshotFile() }
        } catch (e: Exception) {
            // A silent drop can surface as "connect() must be called first"; retry once.
            if (adb.reconnect() != AdbClient.ConnectResult.Success) throw e
            withContext(Dispatchers.IO) { captureScreenshotFile() }
        }
    }

    fun onApkDocumentSelected(uri: Uri) {
        viewModelScope.launch {
            // The picker can outlive the ADB session. Check before copying a
            // potentially large APK, so the failure is immediate and specific.
            val preflight = ensureInstallSession()
            if (preflight != null) {
                com.tvtools.app.data.Diagnostics.record("install", "picker blocked: $preflight")
                _messages.emit(preflight)
                return@launch
            }
            if (DocumentsContract.isDocumentUri(context, uri)) {
                try {
                    // The URI is a picker hint. Installing uses only the current read grant.
                    AppServices.prefs.saveLastApkDocument(uri)
                } catch (_: IOException) {
                    // A preference write failure should not prevent installing the selected APK.
                }
            }
            installApk(uri)
        }
    }

    fun takeScreenshot() {
        if (_ui.value.screenshotLoading) return
        _ui.value = _ui.value.copy(screenshotLoading = true)
        viewModelScope.launch {
            try {
                val preferencesHost = adb.connectedDevice?.preferencesHost
                captureWithReconnect()
                val bmp = BitmapFactory.decodeFile(screenshotFile.absolutePath)
                if (bmp != null) {
                    // Save into the local gallery and honour the retention setting.
                    ScreenshotStore.save(context, screenshotFile, deviceName)
                    ScreenshotStore.prune(
                        context,
                        AppServices.settings.state.value.screenshotLimit,
                    )
                    // Home shows the last explicit capture instead of polling the TV.
                    (preferencesHost ?: adb.connectedDevice?.preferencesHost)?.let { host ->
                        runCatching {
                            val dir = File(context.filesDir, "tvthumbs").apply { mkdirs() }
                            screenshotFile.copyTo(File(dir, "${host.hashCode()}.png"), overwrite = true)
                        }
                    }
                    _ui.value = _ui.value.copy(screenshot = bmp.asImageBitmap(), screenshotLoading = false)
                } else {
                    _ui.value = _ui.value.copy(screenshotLoading = false)
                    _messages.emit(context.getString(R.string.couldnt_decode_the_screenshot))
                }
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(screenshotLoading = false)
                val detail = e.message.orEmpty()
                _messages.emit(
                    if (detail.contains("connect()", true) || detail.contains("offline", true)) {
                        context.getString(R.string.screenshot_failed_the_tv_connection_dropped_go)
                    } else {
                        context.getString(R.string.screenshot_failed, detail)
                    }
                )
            }
        }
    }

    fun loadPhoneApps() {
        if (_phoneAppsLoading.value) return
        _phoneAppsLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pm = context.packageManager
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
                    addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                }
                @Suppress("DEPRECATION")
                val resolved = pm.queryIntentActivities(intent, 0)
                val seen = HashSet<String>()
                val list = resolved.mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (!seen.add(pkg)) return@mapNotNull null
                    val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
                    val paths = ArrayList<String>()
                    ai.sourceDir?.let { paths.add(it) }
                    ai.splitSourceDirs?.forEach { paths.add(it) }
                    PhoneAppItem(
                        label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg),
                        packageName = pkg,
                        icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull(),
                        apkPaths = paths,
                    )
                }.sortedBy { it.label.lowercase() }
                _phoneApps.value = list
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.phone_apps_list_failed, e.message.orEmpty()))
            } finally {
                _phoneAppsLoading.value = false
            }
        }
    }

    fun installPhoneApp(item: PhoneAppItem) {
        if (_ui.value.busyLabel != null || installActive()) return
        lastInstallUri = null
        lastPhoneApp = item
        val localInfo = runCatching {
            context.packageManager.getPackageInfo(item.packageName, 0)
        }.getOrNull()
        val versionName = localInfo?.versionName
        val versionCode = localInfo?.let(::packageVersionCode)
        _ui.value = _ui.value.copy(
            canRetryInstall = true,
            install = InstallProgress(
                title = item.label,
                packageName = item.packageName,
                versionName = versionName,
                stage = InstallStage.PREPARING,
                startedAtMs = System.currentTimeMillis(),
            ),
        )
        val previous = installJob
        installJob = viewModelScope.launch {
            // A cancelled install can still be unwinding; let it finish before this one
            // reuses the cache paths or the shared cancellation flag.
            previous?.join()
            installCancelled = false
            val copied = ArrayList<File>()
            try {
                withContext(Dispatchers.IO) {
                    item.apkPaths.forEachIndexed { i, path ->
                        val src = File(path)
                        if (!src.exists() || !src.canRead()) throw java.io.IOException(context.getString(R.string.phone_blocks_reading_this_apps_apk))
                        val dst = File(context.cacheDir, "phone_${item.packageName}_$i.apk")
                        // Track before copying so a mid-copy failure still cleans up.
                        copied.add(dst)
                        src.inputStream().use { input -> dst.outputStream().use { input.copyTo(it) } }
                    }
                }
                val sessionProblem = ensureInstallSession()
                if (sessionProblem != null) {
                    failInstall(sessionProblem)
                    _messages.emit(sessionProblem)
                    return@launch
                }
                if (applyInstallKind(item.packageName, versionCode)) return@launch
                val total = copied.sumOf { it.length() }.coerceAtLeast(1)
                val spaceProblem = installSpaceProblem(total)
                if (spaceProblem != null) {
                    failInstall(spaceProblem)
                    _messages.emit(spaceProblem)
                    return@launch
                }
                _ui.value = _ui.value.copy(install = _ui.value.install?.copy(totalBytes = total, stage = InstallStage.SENDING))
                val installed = installOutcome(item.packageName, versionCode) {
                    if (copied.size > 1) {
                        adb.installSplitApk(
                            copied,
                            onProgress = { done -> updateInstall(done, InstallStage.SENDING) },
                            onInstalling = { updateInstall(total, InstallStage.INSTALLING) },
                        )
                    } else {
                        adb.installApk(
                            copied.first(),
                            onProgress = { done -> updateInstall(done, InstallStage.SENDING) },
                            onInstalling = { updateInstall(total, InstallStage.INSTALLING) },
                        )
                    }
                }
                if (installed) {
                    finishInstall(total)
                    _messages.emit(context.getString(R.string.installed_named_app, item.label))
                } else {
                    val failure = installFailureText("")
                    com.tvtools.app.data.Diagnostics.record("install", "phone app install not confirmed")
                    failInstall(failure)
                    _messages.emit(failure)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (installCancelled) return@launch
                com.tvtools.app.data.Diagnostics.recordFailure(
                    "install",
                    "phone app failed at ${_ui.value.install?.stage?.name ?: "PREPARING"}",
                    e,
                )
                val failure = installFailureText(context.transferErrorDetail(e))
                failInstall(failure)
                _messages.emit(context.getString(R.string.install_error, failure))
            } finally {
                copied.forEach { it.delete() }
            }
        }
    }

    // ---------------- multi-file / folder upload ----------------

    /**
     * Staging and sending live in the transfer coordinator, so this only turns picked
     * files into remote targets. The user can leave the tab while they upload.
     */
    fun uploadFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val base = _uploadPath.value.trimEnd('/')
        val targets = uris.mapNotNull { uri ->
            val name = queryDisplayName(uri) ?: return@mapNotNull null
            if (!isTransferFileName(name)) return@mapNotNull null
            uri to "$base/$name"
        }
        if (targets.isNotEmpty()) AppServices.transfers.uploadTargets(targets)
    }

    fun uploadFolder(treeUri: Uri) {
        val base = _uploadPath.value.trimEnd('/')
        _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.scanning_folder), progress = -1f)
        viewModelScope.launch {
            try {
                val root = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw java.io.IOException(context.getString(R.string.cannot_open_folder))
                val files = ArrayList<Pair<Uri, String>>()
                fun walk(dir: androidx.documentfile.provider.DocumentFile, rel: String) {
                    if (files.size > 300) return
                    dir.listFiles().forEach { child ->
                        val name = child.name?.takeIf(::isTransferFileName) ?: return@forEach
                        if (child.isDirectory) walk(child, "$rel/$name")
                        else files.add(child.uri to "$rel/$name")
                    }
                }
                withContext(Dispatchers.IO) {
                    walk(root, root.name?.takeIf(::isTransferFileName) ?: "folder")
                }
                if (files.isNotEmpty()) {
                    AppServices.transfers.uploadTargets(
                        files.map { (uri, rel) -> uri to base + "/" + rel.trimStart('/') },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.folder_upload_failed, context.transferErrorDetail(e)))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null)
            }
        }
    }
    // ---------------- screen recording ----------------

    fun screenRecord(seconds: Int) {
        if (_ui.value.busyLabel != null) return
        _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.recording_seconds, seconds), progress = -1f)
        viewModelScope.launch {
            val remote = "/data/local/tmp/tvtools_rec.mp4"
            try {
                withContext(Dispatchers.IO) {
                    adb.exec("screenrecord --time-limit $seconds $remote", timeoutMs = seconds * 1000L + 25_000)
                }
                _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.saving_recording))
                val local = File(context.cacheDir, "tv_record_${System.currentTimeMillis()}.mp4")
                withContext(Dispatchers.IO) { adb.pullFile(remote, local) }
                try { adb.exec("rm -f $remote", timeoutMs = 15_000) } catch (_: Exception) {}
                saveVideoToGallery(local)
                _messages.emit(context.getString(R.string.recording_saved_to_movies_tv_tools))
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.screen_record_failed, e.message.orEmpty()))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null)
            }
        }
    }

    private fun saveVideoToGallery(file: File) {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                android.provider.MediaStore.Video.Media.RELATIVE_PATH,
                "${android.os.Environment.DIRECTORY_MOVIES}/TV Tools"
            )
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw java.io.IOException(context.getString(R.string.mediastore_insert_failed))
        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    fun saveScreenshotToDownloads() {
        viewModelScope.launch {
            try {
                val name = "tv_screenshot_${System.currentTimeMillis()}.png"
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        "${android.os.Environment.DIRECTORY_PICTURES}/TV Tools")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                ) ?: throw java.io.IOException(context.getString(R.string.mediastore_insert_failed))
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri)?.use { out ->
                        screenshotFile.inputStream().use { it.copyTo(out) }
                    } ?: throw java.io.IOException(context.getString(R.string.cannot_open_destination))
                }
                _messages.emit(context.getString(R.string.saved_to_pictures_tv_tools))
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.save_failed, e.message.orEmpty()))
            }
        }
    }

    private fun copyUriToCache(uri: Uri, hint: String): File? {
        val name = queryDisplayName(uri) ?: "file_${System.currentTimeMillis()}$hint"
        val out = File(context.cacheDir, name)
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: run {
                out.delete()
                return null
            }
            input.use { source -> out.outputStream().use { source.copyTo(it) } }
            out
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull()

    // ---------------- installs (owned by the transfer coordinator) ----------------

    fun installApk(uri: Uri) {
        if (installActive()) return
        AppServices.transfers.installFromUri(uri)
    }

    fun installPhoneApp(item: PhoneAppItem) {
        if (installActive()) return
        val info = runCatching { context.packageManager.getPackageInfo(item.packageName, 0) }.getOrNull()
        AppServices.transfers.installLocalApks(
            sources = item.apkPaths,
            label = item.label,
            packageName = item.packageName,
            versionCode = info?.let(::packageVersionCode),
            versionName = info?.versionName,
        )
    }

    fun cancelInstall() {
        val id = newestInstall()?.id ?: return
        AppServices.transfers.cancel(id)
    }

    fun dismissInstallStatus() {
        newestInstall()?.let { task -> AppServices.transfers.dismiss(task.id) }
    }

    fun retryInstall() {
        val task = newestInstall() ?: return
        if (task.stage == TransferStage.DONE) return
        AppServices.transfers.retry(task.id)
    }

    private fun TransferTask.toInstallProgress(): InstallProgress = InstallProgress(
        title = label,
        packageName = packageName,
        versionName = versionName,
        kind = when (predictedState) {
            PackageState.ABSENT -> InstallKind.NEW
            PackageState.SAME_VERSION -> InstallKind.REINSTALL
            PackageState.OLDER -> InstallKind.UPDATE
            PackageState.NEWER, null -> null
        },
        installedVersionCode = previousVersionCode,
        installedVersionName = previousVersionName,
        totalBytes = totalBytes,
        doneBytes = doneBytes,
        stage = when (stage) {
            TransferStage.PREPARING -> InstallStage.PREPARING
            TransferStage.SENDING -> InstallStage.SENDING
            TransferStage.RECONNECTING -> InstallStage.RECONNECTING
            TransferStage.VERIFYING -> InstallStage.VERIFYING
            TransferStage.INSTALLING -> InstallStage.INSTALLING
            TransferStage.DONE -> InstallStage.DONE
            TransferStage.FAILED -> InstallStage.FAILED
            TransferStage.CANCELLED -> InstallStage.CANCELLED
            TransferStage.INTERRUPTED -> InstallStage.INTERRUPTED
        },
        startedAtMs = startedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
        error = error,
        attempt = attempt,
    )

    private fun newestInstall(): TransferTask? =
        AppServices.transfers.tasks.value.lastOrNull { it.kind == TransferKind.INSTALL }

    private fun installActive(): Boolean =
        AppServices.transfers.tasks.value.any { it.kind == TransferKind.INSTALL && it.stage.isActive }

    private fun packageVersionCode(info: android.content.pm.PackageInfo): Long? =
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION") info.versionCode.toLong()
        }

    private fun addInstallRecord(task: TransferTask) {
        val record = InstallRecord(
            title = task.label,
            packageName = task.packageName,
            versionName = task.versionName,
            totalBytes = task.totalBytes,
            succeeded = task.stage == TransferStage.DONE,
            finishedAtMs = task.updatedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
        )
        _installHistory.update { withInstallRecord(it, record) }
    }
    fun clearCache() {
        if (_ui.value.busyLabel != null) return
        _ui.value = _ui.value.copy(busyLabel = context.getString(R.string.clearing_caches), progress = -1f)
        viewModelScope.launch {
            try {
                // pm trim-caches exists on Android 8..15+; it asks the system to evict app caches.
                val out = adb.exec("pm trim-caches 32G 2>&1", timeoutMs = 120_000)
                if (out.contains("Unknown command", true) || out.trimStart().startsWith("Error")) {
                    _messages.emit(context.getString(R.string.cache_trim_unsupported, out.trim().take(120)))
                } else {
                    _messages.emit(context.getString(R.string.caches_trimmed))
                }
            } catch (e: Exception) {
                _messages.emit(context.getString(R.string.cache_clear_failed, e.message.orEmpty()))
            } finally {
                _ui.value = _ui.value.copy(busyLabel = null)
            }
        }
    }
}