package com.tvtools.app

import android.content.Context
import android.net.Uri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.ConnectionRecovery
import com.tvtools.app.adb.DeviceDiscovery
import com.tvtools.app.adb.DeviceInfoProvider
import com.tvtools.app.adb.LanNetworkMonitor
import com.tvtools.app.data.PlaybackController
import com.tvtools.app.data.Prefs
import com.tvtools.app.data.SettingsRepository
import com.tvtools.app.transfer.TransferCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine

/** Simple service locator — one place that owns long-lived singletons. */
object AppServices {

    lateinit var adb: AdbClient
        private set
    lateinit var discovery: DeviceDiscovery
        private set
    lateinit var infoProvider: DeviceInfoProvider
        private set
    lateinit var prefs: Prefs
        private set
    lateinit var settings: SettingsRepository
        private set
    lateinit var playback: PlaybackController
        private set
    internal lateinit var networks: LanNetworkMonitor
        private set
    internal lateinit var recovery: ConnectionRecovery
        private set
    internal lateinit var transfers: TransferCoordinator
        private set

    /**
     * True while a transfer is running. Recovery watches the TV whenever the app is
     * visible or a transfer holds it; discovery still follows the app only.
     */
    internal val transferHold = MutableStateFlow(false)

    /** Incoming Android share-sheet payload (uri + mime). */
    val pendingShare = MutableStateFlow<Pair<Uri, String?>?>(null)

    /** A screen asked for the diagnostics report (from an error snackbar). */
    private val _reportRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val reportRequests = _reportRequests.asSharedFlow()

    fun requestReport() {
        _reportRequests.tryEmit(Unit)
    }

    fun init(context: Context) {
        if (::adb.isInitialized) return
        val app = context.applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val foreground = MutableStateFlow(false)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { foreground.value = true }
            override fun onStop(owner: LifecycleOwner) { foreground.value = false }
        })
        networks = LanNetworkMonitor(app)
        adb = AdbClient(app, networks)
        discovery = DeviceDiscovery(app, networks, foreground, scope)
        infoProvider = DeviceInfoProvider(adb)
        prefs = Prefs(app)
        settings = SettingsRepository(app)
        recovery = ConnectionRecovery(
            adb = adb,
            networks = networks,
            discovery = discovery,
            prefs = prefs,
            settings = settings,
            active = combine(foreground, transferHold) { visible, transferring -> visible || transferring },
            scope = scope,
        )
        playback = PlaybackController(adb)
        transfers = TransferCoordinator(
            context = app,
            adb = adb,
            recovery = recovery,
            prefs = prefs,
            transferHold = transferHold,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
    }
}
