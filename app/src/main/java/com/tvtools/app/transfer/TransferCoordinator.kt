package com.tvtools.app.transfer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.text.format.Formatter
import com.tvtools.app.R
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.ConnectionRecovery
import com.tvtools.app.adb.InstallReply
import com.tvtools.app.adb.installStagingEntry
import com.tvtools.app.adb.interpretInstallReply
import com.tvtools.app.data.Diagnostics
import com.tvtools.app.data.Prefs
import com.tvtools.app.util.copyLimited
import com.tvtools.app.util.resolveChild
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Owns every transfer for the life of the process: an application-scoped queue, a
 * persisted state file, one foreground notification and the connection hold that keeps
 * recovery awake while bytes are moving. Screens only enqueue work and read state, so
 * navigating away, minimising the app or turning the screen off cannot cancel it.
 */
internal class TransferCoordinator(
    context: Context,
    private val adb: AdbClient,
    private val recovery: ConnectionRecovery,
    private val prefs: Prefs,
    private val transferHold: MutableStateFlow<Boolean>,
    private val scope: CoroutineScope,
) {
    private val app = context.applicationContext
    private val store = TransferStore(File(app.filesDir, "transfer-state"))
    private val stageDir = File(app.filesDir, "transfer-stage").apply { mkdirs() }
    private val downloadDir = File(app.getExternalFilesDir(null) ?: app.filesDir, "Downloads").apply { mkdirs() }

    private val _tasks = MutableStateFlow<List<TransferTask>>(emptyList())
    val tasks: StateFlow<List<TransferTask>> = _tasks.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val queue = Channel<String>(Channel.UNLIMITED)
    private val jobLock = Any()
    private val jobs = HashMap<String, Job>()
    private var serviceRunning = false
    private var persistJob: Job? = null
    private var notificationJob: Job? = null
    private var pendingPersist = false
    private var pendingNotification = false
    private val sweptHosts = mutableSetOf<String>()
    private var localSweepDone = false

    init {
        val restored = store.load().map { stored ->
            // A task that was running when the process died cannot be trusted to continue,
            // and its persisted paths are only usable if they are still the app's own.
            val task = sanitizeRestoredTask(stored, stageDir)
            // A lost split member invalidates the whole set. Do not shrink it into a
            // different set (or a single APK) after restoring the queue.
            val cached = if (task.kind == TransferKind.INSTALL) task.cachedPaths else
                task.cachedPaths.filter { File(it).exists() }
            task.copy(
                stage = TransferStage.INTERRUPTED,
                restored = true,
                cachedPaths = cached,
                doneBytes = 0,
                error = null,
                attempt = 1,
            )
        }
        if (restored.isNotEmpty()) {
            _tasks.value = restored
            Diagnostics.record("transfer", "restored ${restored.size} interrupted transfer(s)")
        }
        scope.launch {
            for (id in queue) {
                // A cancelled transfer must not stop the queue, but a cancelled app scope
                // must. Each task runs as its own child so cancel() only hits that task.
                ensureActive()
                val job = launch {
                    try {
                        runTask(id)
                    } catch (_: CancellationException) {
                        // The user cancelled this task; the worker keeps serving the queue.
                    }
                }
                synchronized(jobLock) { jobs[id] = job }
                job.join()
                synchronized(jobLock) { jobs.remove(id) }
            }
        }
        scope.launch {
            // Retry the sweep on each new session; a dropped session during startup must
            // not leave staging files on the TV for the rest of the install's life.
            adb.connections.filterNotNull().collect {
                val host = adb.connectedDevice?.preferencesHost
                if (host != null && host !in sweptHosts) sweepOrphans(host)
            }
        }
    }

    // ---------------- enqueue ----------------

    /** An APK chosen with the system picker. It is copied locally before it is queued. */
    fun installFromUri(uri: Uri): String {
        val id = newId()
        val displayName = queryDisplayName(uri)
        add(
            TransferTask(
                id = id,
                kind = TransferKind.INSTALL,
                label = displayName ?: app.getString(R.string.installing),
                sourceUri = uri.toString(),
                expectedHost = adb.connectedDevice?.preferencesHost,
                startedAtMs = System.currentTimeMillis(),
            ),
        )
        scope.launch {
            try {
                val target = stageFile(id, ".apk")
                copyUri(uri, target)
                finishStaging(id, expandArchiveIfNeeded(target, displayName, id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failWith(id, e, R.string.transfer_couldnt_read_apk)
            }
        }
        return id
    }

    /** APKs already on this phone (a phone app or a split set). Source files are not moved. */
    fun installLocalApks(
        sources: List<String>,
        label: String,
        packageName: String?,
        versionCode: Long?,
        versionName: String?,
    ): String? {
        if (sources.isEmpty()) return null
        val id = newId()
        add(
            TransferTask(
                id = id,
                kind = TransferKind.INSTALL,
                label = label,
                packageName = packageName,
                incomingVersionCode = versionCode,
                versionName = versionName,
                expectedHost = adb.connectedDevice?.preferencesHost,
                startedAtMs = System.currentTimeMillis(),
            ),
        )
        scope.launch {
            try {
                val staged = sources.mapIndexed { index, source ->
                    val file = File(source)
                    if (!file.isFile || !file.canRead()) {
                        throw IOException(app.getString(R.string.phone_blocks_reading_this_apps_apk))
                    }
                    val target = stageFile(id, if (sources.size == 1) ".apk" else "-$index.apk")
                    withContext(Dispatchers.IO) { file.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } } }
                    target
                }
                finishStaging(
                    id = id,
                    files = staged,
                    known = ApkInfo(label, packageName, versionName, versionCode),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failWith(id, e, R.string.transfer_couldnt_read_apk)
            }
        }
        return id
    }

    /** Files picked for upload. Every file is copied locally before it reaches the queue. */
    fun upload(uris: List<Uri>, destination: String) {
        val base = destination.trimEnd('/')
        uploadTargets(
            uris.map { uri ->
                // The provider has no say in the path: only the last segment of its name is
                // used, and only this one query decides it.
                val name = safeDownloadName(queryDisplayName(uri).orEmpty(), "file_" + System.currentTimeMillis())
                uri to "$base/$name"
            },
        )
    }

    /**
     * Each pair is a content URI and its full remote path, so a folder upload keeps its
     * structure. Every file is copied locally before it reaches the queue.
     */
    fun uploadTargets(items: List<Pair<Uri, String>>) {
        // Bind the destination when the user acts, not once the copy finishes: a TV switch
        // in between must not quietly move the upload to the other device.
        val admissionHost = adb.connectedDevice?.preferencesHost
        items.forEach { (uri, remoteTarget) ->
            val remote = normalizeRemotePath(remoteTarget)
            if (remote == null) {
                // A destination that needs ".." to reach its folder is not a destination.
                _messages.tryEmit(app.getString(R.string.couldnt_read_the_selected_file))
                Diagnostics.record("transfer", "refused an unsafe upload destination")
                return@forEach
            }
            val id = newId()
            val name = remote.substringAfterLast('/')
            add(
                TransferTask(
                    id = id,
                    kind = TransferKind.UPLOAD,
                    label = name,
                    destination = remote,
                    sourceUri = uri.toString(),
                    expectedHost = admissionHost,
                    startedAtMs = System.currentTimeMillis(),
                ),
            )
            scope.launch {
                try {
                    val target = stageFile(id, ".part")
                    copyUri(uri, target)
                    val host = resolveHost(admissionHost)
                    update(id) {
                        it.copy(
                            cachedPaths = listOf(target.absolutePath),
                            totalBytes = target.length(),
                            expectedHost = host,
                        )
                    }
                    queue.send(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failWith(id, e, R.string.couldnt_read_the_selected_file)
                }
            }
        }
    }

    /** A file on the TV saved to this phone. */
    fun download(remotePath: String, name: String, size: Long, expectedHost: String?) {
        val id = newId()
        // The TV chooses this name. Keep its last segment; never the path around it.
        val safeName = safeDownloadName(name, "download-" + id.take(8))
        if (safeName != name) Diagnostics.record("transfer", "sanitised a download name from the TV")
        add(
            TransferTask(
                id = id,
                kind = TransferKind.DOWNLOAD,
                label = safeName,
                totalBytes = size.coerceAtLeast(0),
                destination = downloadDir.path,
                sourceUri = remotePath,
                expectedHost = expectedHost,
                startedAtMs = System.currentTimeMillis(),
            ),
        )
        scope.launch {
            val host = resolveHost(expectedHost)
            update(id) { it.copy(expectedHost = host) }
            queue.send(id)
        }
    }

    // ---------------- user actions ----------------

    fun cancel(id: String) {
        val task = current(id) ?: return
        if (!task.canCancel) return
        update(id) { it.copy(stage = TransferStage.CANCELLED, error = null) }
        Diagnostics.record("transfer", "cancelled ${task.kind} ${task.label} at ${task.percent}%")
        synchronized(jobLock) { jobs[id]?.cancel(CancellationException("cancelled")) }
    }

    fun retry(id: String) {
        val task = current(id) ?: return
        if (task.stage.isActive) return
        if (task.stage == TransferStage.DONE) return
        if (task.kind != TransferKind.DOWNLOAD && task.cachedPaths.isEmpty()) {
            // The local copy is gone; the user must pick the file again.
            update(id) { it.copy(error = app.getString(R.string.transfer_source_gone)) }
            _messages.tryEmit(app.getString(R.string.transfer_retry_unavailable))
            return
        }
        update(id) {
            it.copy(
                stage = TransferStage.PREPARING,
                doneBytes = 0,
                attempt = 1,
                error = null,
                restored = false,
            )
        }
        Diagnostics.record("transfer", "retry ${task.kind} ${task.label}")
        scope.launch { queue.send(id) }
    }

    fun dismiss(id: String) {
        val task = current(id) ?: return
        if (task.stage.isActive) return
        _tasks.update { list -> list.filterNot { it.id == id } }
        schedulePersist()
        scheduleNotification()
        scope.launch(NonCancellable + Dispatchers.IO) { discardFiles(task) }
    }

    /** The newest unfinished install, used by the Tools card when the screen returns. */
    fun currentInstall(): TransferTask? =
        _tasks.value.lastOrNull { it.kind == TransferKind.INSTALL && !it.isFinished }

    // ---------------- worker ----------------

    private suspend fun runTask(id: String) {
        val initial = current(id) ?: return
        if (initial.stage == TransferStage.CANCELLED) {
            withContext(NonCancellable) { discardFiles(initial) }
            return
        }
        try {
            when (initial.kind) {
                TransferKind.INSTALL -> withRetries(id) { performInstall(id) }
                TransferKind.UPLOAD -> withRetries(id) { performUpload(id) }
                TransferKind.DOWNLOAD -> withRetries(id) { performDownload(id) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(id, e)
        } finally {
            if (current(id)?.stage == TransferStage.CANCELLED) {
                withContext(NonCancellable) { discardFiles(current(id) ?: initial) }
            }
        }
    }

    /**
     * One automatic retry: a flapping Wi-Fi link costs the upload again, not the whole
     * install. Before retrying, the TV is asked whether the work already landed.
     */
    private suspend fun withRetries(id: String, run: suspend () -> Unit) {
        var attempt = 1
        while (true) {
            val task = current(id) ?: return
            if (task.stage == TransferStage.CANCELLED) return
            try {
                run()
                succeed(id)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failedTask = current(id) ?: task
                Diagnostics.recordFailure(
                    "transfer",
                    "${failedTask.kind} failed at ${failedTask.stage.name} " +
                        "${failedTask.percent}% (attempt $attempt/${failedTask.maxAttempts})",
                    e,
                )
                if (e is InstallRejected) throw e
                val uncertain = e as? InstallUnconfirmed
                if (uncertain != null && verifyLanded(id, uncertain.before)) {
                    succeed(id)
                    return
                }
                if (attempt >= task.maxAttempts) throw e
                attempt++
                update(id) {
                    it.copy(
                        stage = TransferStage.RECONNECTING,
                        attempt = attempt,
                        error = null,
                        doneBytes = 0,
                    )
                }
                _messages.tryEmit(app.getString(R.string.transfer_retrying_after_drop, attempt, task.maxAttempts))
                // A Wi-Fi outage can outlast an immediate retry. Wait for the TV to come
                // back before spending the next attempt, up to a bounded window.
                if (!waitForSession(id, RETRY_WINDOW_MS)) throw e
                delay(700)
                if (uncertain != null && verifyLanded(id, uncertain.before)) {
                    succeed(id)
                    return
                }
            }
        }
    }

    /**
     * Wait for the task's TV to be reachable again. The phone may have no network at all
     * for a while, so this polls instead of failing the transfer on the first miss.
     */
    private suspend fun waitForSession(id: String, timeoutMs: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (ensureSession(id)) return true
            update(id) { it.copy(stage = TransferStage.RECONNECTING) }
            delay(RETRY_POLL_MS)
        }
        return false
    }

    private suspend fun performInstall(id: String) {
        val task = current(id) ?: throw IOException(app.getString(R.string.transfer_source_gone))
        val host = task.expectedHost ?: throw IOException(app.getString(R.string.transfer_tv_disconnected))
        val files = task.cachedPaths.map(::File)
        if (files.isEmpty() || files.any { !it.isFile || it.length() <= 0 }) {
            throw IOException(app.getString(R.string.transfer_apk_copy_missing))
        }
        if (!ensureSession(id)) throw IOException(app.getString(R.string.transfer_tv_disconnected))

        val total = files.sumOf { it.length() }.coerceAtLeast(1)
        update(id) { it.copy(totalBytes = total) }

        val free = adb.withDeviceSession(host) { adb.installFreeSpaceBytes() }
        if (!installHasRoom(total, free)) {
            val needed = Formatter.formatFileSize(app, installRequiredBytes(total))
            val available = Formatter.formatFileSize(app, free ?: 0L)
            throw IOException(app.getString(R.string.transfer_install_no_space, needed, available))
        }

        // Restore the same generated paths even if the recorded list was incomplete.
        val remotePaths = if (files.size > 1) {
            files.indices.map { index -> "/data/local/tmp/tvtools_split_${id.take(8)}/$index.apk" }
        } else {
            listOf("/data/local/tmp/tvtools_install_${id.take(8)}.apk")
        }
        if (remotePaths.any { installStagingEntry(it) == null }) {
            throw IOException(app.getString(R.string.transfer_apk_copy_missing))
        }
        update(id) { it.copy(remotePath = remotePaths.first(), remotePaths = remotePaths) }
        // A split set is staged in its own directory; the upload command cannot create it.
        val remoteDirectory = remotePaths.first().substringBeforeLast('/')
        adb.withDeviceSession(host) { runCatching { adb.mkdir(remoteDirectory) } }

        var sent = 0L
        files.forEachIndexed { index, file ->
            val remote = remotePaths[index]
            val existing = adb.withDeviceSession(host) { adb.remoteFileSize(remote) }
            if (existing == file.length()) {
                Diagnostics.record("transfer", "reusing staged ${file.name} ($existing bytes)")
                sent += file.length()
                update(id) { it.copy(doneBytes = sent) }
                return@forEachIndexed
            }
            update(id) { it.copy(stage = TransferStage.SENDING, doneBytes = sent) }
            adb.withDeviceSession(host) {
                adb.uploadStagedFile(file, remote) { done ->
                    update(id) { it.copy(stage = TransferStage.SENDING, doneBytes = sent + done) }
                }
            }
            sent += file.length()
            update(id) { it.copy(doneBytes = sent) }
        }

        update(id) { it.copy(stage = TransferStage.VERIFYING, doneBytes = total) }
        val verified = adb.withDeviceSession(host) { adb.remoteFileSize(remotePaths.first()) }
        if (verified != null && verified != files.first().length()) {
            throw IOException(app.getString(R.string.network_transfer_size_mismatch))
        }

        update(id) { it.copy(stage = TransferStage.INSTALLING) }
        var before: PackageSnapshot? = null
        var dispatched = false
        val result = try {
            adb.withDeviceSession(host) {
                val installed = task.packageName?.takeIf { it.isNotBlank() }?.let { adb.installedPackage(it) }
                before = installed?.let { PackageSnapshot(it.versionCode, it.lastUpdateTime, it.confirmedAbsent) }
                update(id) {
                    it.copy(
                        baselineCaptured = installed != null,
                        previousVersionCode = installed?.versionCode,
                        previousVersionName = installed?.versionName,
                        previousUpdateTime = installed?.lastUpdateTime,
                        predictedState = when {
                            installed?.confirmedAbsent == true -> PackageState.ABSENT
                            installed?.versionCode != null && it.incomingVersionCode != null ->
                                packageState(installed.versionCode, it.incomingVersionCode)
                            else -> null
                        },
                    )
                }
                if (remotePaths.size > 1) {
                    adb.installStagedSplitApks(remotePaths, total) { dispatched = true }
                } else {
                    adb.installStagedApk(remotePaths.first(), total) { dispatched = true }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!dispatched) throw e
            throw InstallUnconfirmed(app.getString(R.string.install_no_confirmation), before, e)
        }
        val reply = result.replace(Regex("\\s+"), " ").trim()
        Diagnostics.record(
            "transfer",
            "pm reply (${task.packageName ?: task.label}): ${reply.take(160).ifBlank { "<empty>" }}",
        )
        when (interpretInstallReply(result)) {
            InstallReply.SUCCESS -> Diagnostics.record("transfer", "pm reported success for ${task.packageName}")
            InstallReply.REJECTED -> throw InstallRejected(installFailureText(result))
            InstallReply.UNCONFIRMED ->
                throw InstallUnconfirmed(app.getString(R.string.install_no_confirmation), before)
        }
    }

    private suspend fun performUpload(id: String) {
        val task = current(id) ?: throw IOException(app.getString(R.string.transfer_source_gone))
        val host = task.expectedHost ?: throw IOException(app.getString(R.string.transfer_tv_disconnected))
        if (!ensureSession(id)) throw IOException(app.getString(R.string.transfer_tv_disconnected))
        val file = task.cachedPaths.firstOrNull()?.let(::File)
            ?: throw IOException(app.getString(R.string.transfer_source_gone))
        if (!file.isFile) throw IOException(app.getString(R.string.transfer_source_gone))
        val remote = task.destination?.let { destination ->
            normalizeRemotePath(destination) ?: throw IOException("unsafe upload destination")
        } ?: "/sdcard/Download/" + safeDownloadName(task.label, "file")
        val parent = remote.substringBeforeLast('/', "/sdcard")
        update(id) { it.copy(totalBytes = file.length(), stage = TransferStage.SENDING, doneBytes = 0) }
        adb.withDeviceSession(host) {
            runCatching { adb.mkdir(parent) }
            adb.pushFile(file, remote) { done ->
                update(id) { it.copy(stage = TransferStage.SENDING, doneBytes = done) }
            }
        }
        _messages.tryEmit(app.getString(R.string.uploaded_named_item, task.label))
    }

    private suspend fun performDownload(id: String) {
        val task = current(id) ?: throw IOException(app.getString(R.string.transfer_source_gone))
        val host = task.expectedHost ?: throw IOException(app.getString(R.string.transfer_tv_disconnected))
        if (!ensureSession(id)) throw IOException(app.getString(R.string.transfer_tv_disconnected))
        val remote = task.sourceUri ?: throw IOException(app.getString(R.string.couldnt_read_the_selected_file))
        val directory = File(task.destination ?: downloadDir.path).apply { mkdirs() }
        // Belt and braces: this task may have been restored from persisted state.
        val target = resolveChild(directory, task.label)
            ?: throw IOException("unsafe download target")
        update(id) { it.copy(stage = TransferStage.SENDING, doneBytes = 0) }
        withContext(Dispatchers.IO) {
            val temporary = File.createTempFile(".tvtools-download-", ".part", directory)
            try {
                adb.withDeviceSession(host) {
                    adb.pullFile(remote, temporary, task.totalBytes.takeIf { it > 0 } ?: -1) { done ->
                        update(id) { it.copy(stage = TransferStage.SENDING, doneBytes = done) }
                    }
                }
                if (!temporary.renameTo(target)) {
                    temporary.copyTo(target, overwrite = true)
                    temporary.delete()
                }
            } finally {
                temporary.delete()
            }
        }
        _messages.tryEmit(app.getString(R.string.saved_in_downloads, task.label))
    }

    // ---------------- session ----------------

    /** Reconnect to the task's TV, never to a different one. */
    private suspend fun ensureSession(id: String): Boolean {
        val task = current(id) ?: return false
        val host = task.expectedHost ?: return false
        if (adb.connectedDevice?.preferencesHost == host && adb.ping()) return true
        update(id) { it.copy(stage = TransferStage.RECONNECTING) }
        Diagnostics.record("transfer", "reconnecting to $host for ${task.kind}")
        val reconnected = withTimeoutOrNull(30_000) { recovery.reconnectManually(host) } != null
        val currentHost = adb.connectedDevice?.preferencesHost
        if (!reconnected && currentHost != null && currentHost != host) {
            Diagnostics.record("transfer", "refusing to send to $currentHost")
            return false
        }
        return adb.connectedDevice?.preferencesHost == host
    }

    private suspend fun resolveHost(current: String?): String? =
        current ?: adb.connectedDevice?.preferencesHost ?: prefs.loadLastDevice()?.host

    // ---------------- verification ----------------

    private suspend fun verifyLanded(id: String, before: PackageSnapshot?): Boolean {
        val task = current(id) ?: return false
        if (task.kind != TransferKind.INSTALL) return false
        val host = task.expectedHost ?: return false
        val packageName = task.packageName?.takeIf { it.isNotBlank() } ?: return false
        // Never infer success from a persisted or unreadable baseline.
        if (before == null || task.incomingVersionCode == null) return false
        if (adb.connectedDevice?.preferencesHost != host) return false
        val after = try {
            adb.withDeviceSession(host) { adb.installedPackage(packageName) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val landed = installLandedFromState(
            before = before,
            after = after?.let { PackageSnapshot(it.versionCode, it.lastUpdateTime, it.confirmedAbsent) },
            incomingVersionCode = task.incomingVersionCode,
        )
        Diagnostics.record(
            "transfer",
            "verify $packageName landed=$landed incoming=${task.incomingVersionCode} " +
                "before=${before.versionCode}/${before.lastUpdateTime ?: "-"} " +
                "after=${after?.versionCode}/${after?.lastUpdateTime ?: "-"}",
        )
        return landed
    }

    // ---------------- state ----------------

    private fun add(task: TransferTask) {
        val now = System.currentTimeMillis()
        _tasks.update { it + task.copy(startedAtMs = task.startedAtMs.takeIf { s -> s > 0 } ?: now, updatedAtMs = now) }
        schedulePersist()
        scheduleNotification()
    }

    private fun current(id: String): TransferTask? = _tasks.value.firstOrNull { it.id == id }

    private fun update(id: String, block: (TransferTask) -> TransferTask) {
        val now = System.currentTimeMillis()
        _tasks.update { list ->
            list.map { task -> if (task.id == id) block(task).copy(updatedAtMs = now) else task }
        }
        schedulePersist()
        scheduleNotification()
    }

    private fun succeed(id: String) {
        val task = current(id) ?: return
        update(id) {
            it.copy(stage = TransferStage.DONE, doneBytes = it.totalBytes.coerceAtLeast(it.doneBytes), error = null)
        }
        Diagnostics.record("transfer", "done ${task.kind} ${task.label}")
        scope.launch(NonCancellable + Dispatchers.IO) { discardFiles(task) }
    }

    private fun fail(id: String, error: Exception) {
        val task = current(id) ?: return
        if (task.stage == TransferStage.CANCELLED) return
        val reason = when (error) {
            is AdbClient.SelectedSessionLost -> app.getString(R.string.network_changed)
            else -> error.message.orEmpty().ifBlank { app.getString(R.string.install_failed) }
        }
        update(id) { it.copy(stage = TransferStage.FAILED, error = reason) }
        Diagnostics.recordFailure("transfer", "failed ${task.kind} ${task.label}", error)
        _messages.tryEmit(app.getString(R.string.transfer_failed, reason))
    }

    private fun failWith(id: String, error: Exception, @androidx.annotation.StringRes fallback: Int) {
        val reason = error.message?.takeIf { it.isNotBlank() } ?: app.getString(fallback)
        update(id) { it.copy(stage = TransferStage.FAILED, error = reason) }
        Diagnostics.recordFailure("transfer", "staging failed", error)
        _messages.tryEmit(app.getString(R.string.transfer_failed, reason))
    }

    private fun installFailureText(raw: String): String {
        val detail = raw.replace(Regex("\\s+"), " ").trim().take(240)
        val friendly = when (classifyInstallFailure(raw)) {
            InstallFailureKind.STORAGE -> app.getString(R.string.transfer_install_error_storage)
            InstallFailureKind.SIGNATURE -> app.getString(R.string.transfer_install_error_signature)
            InstallFailureKind.DOWNGRADE -> app.getString(R.string.transfer_install_error_downgrade)
            InstallFailureKind.INVALID_APK -> app.getString(R.string.transfer_install_error_invalid_apk)
            InstallFailureKind.CONFLICT -> app.getString(R.string.transfer_install_error_conflict)
            InstallFailureKind.UNKNOWN -> null
        }
        return when {
            friendly == null -> detail.ifBlank { app.getString(R.string.install_failed) }
            detail.isBlank() -> friendly
            else -> app.getString(R.string.transfer_install_error_detail, friendly, detail)
        }
    }

    private fun persist() {
        store.save(_tasks.value)
    }

    /**
     * A coalescing writer. Cancelling and restarting a delay on every chunk starves it,
     * so the loop keeps a pending flag instead and writes at most twice a second.
     */
    private fun schedulePersist() {
        pendingPersist = true
        if (persistJob?.isActive == true) return
        persistJob = scope.launch(NonCancellable) {
            while (pendingPersist) {
                pendingPersist = false
                delay(PERSIST_DELAY_MS)
                store.save(_tasks.value)
            }
        }
    }

    private fun scheduleNotification() {
        val active = _tasks.value.filter { it.stage.isActive }
        transferHold.value = active.isNotEmpty()
        if (active.isEmpty()) {
            if (serviceRunning) {
                serviceRunning = false
                TransferService.stop(app)
            }
            return
        }
        pendingNotification = true
        if (notificationJob?.isActive == true) return
        notificationJob = scope.launch(NonCancellable) {
            while (pendingNotification) {
                pendingNotification = false
                delay(NOTIFICATION_DELAY_MS)
                if (_tasks.value.none { it.stage.isActive }) continue
                if (!serviceRunning) {
                    serviceRunning = true
                    runCatching { TransferService.start(app) }
                }
                TransferNotifications.update(app, _tasks.value)
            }
        }
    }

    fun onServiceStarted() {
        serviceRunning = true
    }

    // ---------------- files ----------------

    private fun newId(): String = UUID.randomUUID().toString()

    private fun stageFile(id: String, suffix: String): File {
        val directory = File(stageDir, id).apply { mkdirs() }
        return File(directory, "source$suffix")
    }

    private suspend fun finishStaging(id: String, files: List<File>, known: ApkInfo? = null) {
        // The base APK is the largest member of a split set; a split has no manifest.
        val info = known ?: readApk(files.maxByOrNull { it.length() } ?: files.first())
        val host = resolveHost(current(id)?.expectedHost)
        if (host == null) {
            failWith(id, IOException(app.getString(R.string.transfer_tv_disconnected)), R.string.transfer_tv_disconnected)
            withContext(NonCancellable + Dispatchers.IO) { files.forEach { it.delete() } }
            return
        }
        Diagnostics.record(
            "transfer",
            "staged ${files.size} apk(s) for ${info.packageName ?: "unknown package"} " +
                "version=${info.versionCode ?: "?"}",
        )
        update(id) {
            it.copy(
                label = info.label?.takeIf { label -> label.isNotBlank() } ?: it.label,
                packageName = info.packageName,
                incomingVersionCode = info.versionCode,
                versionName = info.versionName,
                totalBytes = files.sumOf { file -> file.length() },
                cachedPaths = files.map(File::getAbsolutePath),
                expectedHost = host,
            )
        }
        queue.send(id)
    }

    /**
     * A `.apks`, `.xapk`, `.apkm` or `.zip` pick is a split set: unzip every APK and
     * install them together. A file with another extension whose metadata cannot be read
     * is checked for the same bundle layout, since APK bundles are often renamed. A plain
     * APK is returned unchanged.
     */
    private fun expandArchiveIfNeeded(file: File, displayName: String?, id: String): List<File> {
        val extension = displayName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        val namedBundle = isApkBundleExtension(extension)
        if (!namedBundle && !isUnrecognisedBundle(file)) return listOf(file)
        val directory = File(stageDir, id).apply { mkdirs() }
        val budget = splitArchiveBudget(stageDir.usableSpace)
        var expanded = 0L
        val extracted = ArrayList<File>()
        val failure = runCatching {
            java.util.zip.ZipInputStream(file.inputStream().buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null && extracted.size < MAX_SPLIT_ENTRIES) {
                    if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                        // One small, highly compressible member must not fill the phone.
                        val allowance = minOf(MAX_SPLIT_ENTRY_BYTES, budget - expanded)
                        if (allowance <= 0) throw IOException("split archive exceeds the staging budget")
                        val target = File(directory, "split_${extracted.size}.apk")
                        extracted.add(target)
                        expanded += try {
                            target.outputStream().use { output -> copyLimited(zip, output, allowance) }
                        } catch (e: IOException) {
                            throw IOException("split archive exceeds the staging budget", e)
                        }
                    }
                    entry = zip.nextEntry
                }
            }
        }.exceptionOrNull()
        if (failure != null || extracted.isEmpty()) {
            // Never hand a partial set to the installer.
            extracted.forEach { runCatching { it.delete() } }
            directory.deleteRecursively()
            if (namedBundle) {
                file.delete()
                throw IOException(app.getString(R.string.no_apk_files_found_in_the_archive))
            }
            return listOf(file)
        }
        file.delete()
        return extracted
    }

    /** A file the package manager cannot identify as an APK, but that may hold APK parts. */
    private fun isUnrecognisedBundle(file: File): Boolean {
        val info = runCatching { app.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
        if (info != null) return false
        return runCatching {
            java.util.zip.ZipFile(file).use { zip ->
                zip.entries().asSequence().any { it.name.endsWith(".apk", ignoreCase = true) }
            }
        }.getOrDefault(false)
    }
    private suspend fun copyUri(uri: Uri, target: File) = withContext(Dispatchers.IO) {
        val input = app.contentResolver.openInputStream(uri)
            ?: throw IOException(app.getString(R.string.couldnt_read_the_selected_file))
        input.use { source ->
            target.outputStream().use { output ->
                // A chunked copy stays responsive to cancellation on a 180 MB APK.
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer)
                    if (read < 0) break
                    if (read > 0) output.write(buffer, 0, read)
                }
            }
        }
    }
    private data class ApkInfo(
        val label: String?,
        val packageName: String?,
        val versionName: String?,
        val versionCode: Long?,
    )

    private fun readApk(file: File): ApkInfo {
        val parsed = runCatching {
            app.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        }
        val info = parsed.getOrNull()
        if (info == null) {
            val reason = parsed.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" }
                ?: "package parser returned no manifest"
            Diagnostics.record("transfer", "could not read APK metadata from ${file.name}: $reason")
        }
        val label = runCatching {
            info?.applicationInfo?.let { application ->
                application.sourceDir = file.absolutePath
                application.publicSourceDir = file.absolutePath
                app.packageManager.getApplicationLabel(application).toString()
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
        val versionCode = info?.let { archive ->
            if (android.os.Build.VERSION.SDK_INT >= 28) archive.longVersionCode
            else @Suppress("DEPRECATION") archive.versionCode.toLong()
        }
        return ApkInfo(label, info?.packageName, info?.versionName, versionCode)
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()

    private suspend fun discardFiles(task: TransferTask) {
        runCatching { store.save(_tasks.value) }
        task.cachedPaths.forEach { path ->
            if (isStagingLocalPath(stageDir, path)) {
                runCatching { File(path).parentFile?.deleteRecursively() }
            }
        }
        val host = task.expectedHost
        if (host != null && adb.connectedDevice?.preferencesHost == host) {
            runCatching {
                adb.withDeviceSession(host) {
                    task.remotePaths.filter { installStagingEntry(it) != null }
                        .forEach { remote -> adb.removeRemoteFile(remote) }
                }
            }
        }
    }

    /** Clean up once per connected TV, keeping staging for incomplete or retryable installs. */
    private suspend fun sweepOrphans(host: String) {
        try {
            adb.cleanupInstallStaging(host) {
                _tasks.value.asSequence()
                    .filter { task ->
                        task.kind == TransferKind.INSTALL && task.expectedHost == host &&
                            task.stage != TransferStage.DONE && task.stage != TransferStage.CANCELLED
                    }
                    .flatMap { (it.remotePaths + listOfNotNull(it.remotePath)).asSequence() }
                    .mapNotNull(::installStagingEntry)
                    .toSet()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Diagnostics.record("transfer", "staging sweep deferred")
            return
        }
        sweptHosts += host
        if (!localSweepDone) {
            localSweepDone = true
            // A newly created task owns its folder before it has cached files to reference.
            stageDir.listFiles()?.forEach { directory ->
                val used = _tasks.value.any { task ->
                    task.id == directory.name ||
                        task.cachedPaths.any { File(it).parentFile == directory }
                }
                if (!used) runCatching { directory.deleteRecursively() }
            }
        }
        Diagnostics.record("transfer", "swept staging files")
    }

    /** The TV's package manager rejected the APK with a definite failure. */
    private class InstallRejected(message: String) : IOException(message)

    private class InstallUnconfirmed(
        message: String,
        val before: PackageSnapshot?,
        cause: Exception? = null,
    ) : IOException(message, cause)

    private companion object {
        const val PERSIST_DELAY_MS = 400L
        const val NOTIFICATION_DELAY_MS = 300L

        /** A split set is a handful of APKs, never an archive of arbitrary size. */
        const val MAX_SPLIT_ENTRIES = 50
        const val MAX_SPLIT_ENTRY_BYTES = 512L * 1024 * 1024

        /** How long a retry waits for the phone's link to the TV to return. */
        const val RETRY_WINDOW_MS = 90_000L
        const val RETRY_POLL_MS = 3_000L
    }
}