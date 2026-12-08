package com.tvtools.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tvtools.app.data.RemoteLayoutAttachment
import com.tvtools.app.ui.about.AnnouncementsScreen
import com.tvtools.app.ui.about.PublicReleaseNotesSheet
import com.tvtools.app.ui.about.ReleaseHistory
import com.tvtools.app.ui.about.ReleaseNotesScreen
import com.tvtools.app.ui.about.StartupUpdateBanner
import com.tvtools.app.ui.about.SupportScreen
import com.tvtools.app.ui.about.UpdatesScreen
import com.tvtools.app.ui.access.DeviceAccessScreen
import com.tvtools.app.ui.launchers.LaunchersScreen
import com.tvtools.app.ui.tweaks.TweaksScreen
import com.tvtools.app.ui.common.LocalHapticsEnabled
import com.tvtools.app.ui.debloat.DebloatScreen
import com.tvtools.app.ui.debloat.DebloatSourceScreen
import com.tvtools.app.ui.device.DeviceScreen
import com.tvtools.app.ui.diagnostics.DiagnosticReportScreen
import com.tvtools.app.ui.files.FileManagerScreen
import com.tvtools.app.ui.apps.BackupsScreen
import com.tvtools.app.ui.home.HomeScreen
import com.tvtools.app.ui.labs.AutomationsScreen
import com.tvtools.app.ui.labs.CastScreen
import com.tvtools.app.ui.labs.HealthScreen
import com.tvtools.app.ui.labs.IrScreen
import com.tvtools.app.ui.labs.KidsScreen
import com.tvtools.app.ui.labs.LaunchpadScreen
import com.tvtools.app.ui.labs.LiveTvScreen
import com.tvtools.app.ui.labs.MouseKeyboardScreen
import com.tvtools.app.ui.labs.SftpScreen
import com.tvtools.app.ui.labs.SpeedTestScreen
import com.tvtools.app.ui.labs.UsersScreen
import com.tvtools.app.ui.mirror.MirrorScreen
import com.tvtools.app.ui.music.MusicScreen
import com.tvtools.app.ui.onboarding.OnboardingScreen
import com.tvtools.app.ui.onboarding.WelcomeScreen
import com.tvtools.app.ui.settings.SettingsScreen
import com.tvtools.app.ui.share.ShareToTvDialog
import com.tvtools.app.ui.storage.StorageScreen
import com.tvtools.app.ui.theme.TvToolsTheme
import com.tvtools.app.ui.theme.LocalReducedMotion
import com.tvtools.app.update.StartupUpdates
import kotlinx.coroutines.launch

private const val ACCESS_LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
private const val REQUEST_ACCESS_LOCAL_NETWORK = 3701
// Android 17 is API 37; compileSdk 35 has no Build.VERSION_CODES constant for it.
private const val ANDROID_17_API = 37

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrapLegacyContext(newBase))
    }

    private var frameCallback: Choreographer.FrameCallback? = null
    private var lastFrameNanos = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        val processStart = Process.getStartUptimeMillis()
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        AppServices.init(applicationContext)
        if (Build.VERSION.SDK_INT >= ANDROID_17_API &&
            checkSelfPermission(ACCESS_LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED
        ) {
            // Android 17 requires this for local-network (mDNS/ADB) traffic. Ask once per
            // install; a denial must not block the UI, and Add by IP stays usable.
            val asked = getSharedPreferences("permissions", MODE_PRIVATE)
            if (!asked.getBoolean("asked_local_network", false)) {
                asked.edit().putBoolean("asked_local_network", true).apply()
                requestPermissions(arrayOf(ACCESS_LOCAL_NETWORK_PERMISSION), REQUEST_ACCESS_LOCAL_NETWORK)
            }
        }
        splash.setKeepOnScreenCondition { !AppServices.settings.loaded.value }
        handleShareIntent(intent)
        enableEdgeToEdge()
        setContent {
            val settings by AppServices.settings.state.collectAsState()
            val settingsLoaded by AppServices.settings.loaded.collectAsState()
            // Update checks are opt-in: no GitHub request happens unless the user enabled it.
            LaunchedEffect(settingsLoaded, settings.checkUpdatesOnStartup) {
                if (settingsLoaded && settings.checkUpdatesOnStartup) {
                    StartupUpdates.start(applicationContext)
                }
            }
            TvToolsTheme(settings = settings) {
                CompositionLocalProvider(LocalHapticsEnabled provides settings.haptics) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        if (settingsLoaded) {
                            AppNav(
                                setupCompleted = settings.onboardingDone,
                                lastSeenPublicNotesVersion = settings.lastSeenPublicNotesVersion,
                                guestMode = settings.guestMode,
                            )
                        }
                    }
                }
            }
        }
        recordFirstFrame(processStart)
    }

    /**
     * Lightweight frame-time tracker. A frame slower than ~42 fps counts as jank.
     * This is more portable than JankStats on vendor Android builds and costs only
     * one Choreographer callback while the activity is resumed.
     */
    override fun onResume() {
        super.onResume()
        lastFrameNanos = 0L
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (lastFrameNanos != 0L) {
                    val delta = frameTimeNanos - lastFrameNanos
                    com.tvtools.app.data.Performance.onFrame(delta > 24_000_000L)
                }
                lastFrameNanos = frameTimeNanos
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
        frameCallback = callback
        Choreographer.getInstance().postFrameCallback(callback)
    }

    override fun onPause() {
        frameCallback?.let { Choreographer.getInstance().removeFrameCallback(it) }
        frameCallback = null
        com.tvtools.app.data.Performance.flush(this)
        super.onPause()
    }

    /** Record process start → first drawn frame, locally and without telemetry. */
    private fun recordFirstFrame(processStart: Long) {
        window.decorView.doOnPreDraw {
            com.tvtools.app.data.Performance.recordStartup(
                this@MainActivity,
                SystemClock.uptimeMillis() - processStart,
            )
            reportFullyDrawn()
        }
    }

    override fun onStop() {
        com.tvtools.app.data.Performance.flush(this)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val extra = try {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        } catch (_: RuntimeException) {
            null
        }
        val uri = extra?.takeIf { it.scheme == "content" }
            ?: intent.data?.takeIf { it.scheme == "content" } ?: return
        AppServices.pendingShare.value = uri to intent.type
    }

}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun AppNav(setupCompleted: Boolean, lastSeenPublicNotesVersion: String?, guestMode: Boolean) {
    val nav = rememberNavController()
    LaunchedEffect(Unit) {
        AppServices.reportRequests.collect {
            nav.navigate("diagnostics") { launchSingleTop = true }
        }
    }
    val hostLifecycle = LocalLifecycleOwner.current.lifecycle
    val navigationScope = rememberCoroutineScope()
    val didCompleteSetup by rememberUpdatedState(setupCompleted)
    val pendingShare by AppServices.pendingShare.collectAsState()
    val reducedMotion = LocalReducedMotion.current
    val destination by nav.currentBackStackEntryAsState()
    val startupOffer by StartupUpdates.offer.collectAsState()
    val notesVersion = ReleaseHistory.currentNotesVersion
    val pendingPublicNotes = notesVersion
        .takeIf { setupCompleted && pendingShare == null && it != lastSeenPublicNotesVersion }
    val route = destination?.destination?.route
    val visibleOffer = startupOffer?.takeIf {
        setupCompleted && !guestMode && pendingShare == null && pendingPublicNotes == null &&
            (route == "home" || route == "device/{name}?remote={remote}")
    }

    Column(
        modifier = Modifier.fillMaxSize().then(
            if (visibleOffer != null) Modifier.navigationBarsPadding() else Modifier,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    androidx.compose.animation.SharedTransitionLayout(modifier = Modifier.weight(1f)) {
    NavHost(
        navController = nav,
        startDestination = "home",
        modifier = Modifier.fillMaxSize(),
        enterTransition = {
            if (reducedMotion) androidx.compose.animation.EnterTransition.None
            else fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 10 }
        },
        exitTransition = {
            if (reducedMotion) androidx.compose.animation.ExitTransition.None else fadeOut(tween(160))
        },
        popEnterTransition = {
            if (reducedMotion) androidx.compose.animation.EnterTransition.None else fadeIn(tween(160))
        },
        popExitTransition = {
            if (reducedMotion) androidx.compose.animation.ExitTransition.None
            else fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { it / 10 }
        },
    ) {
        composable("home") { homeEntry ->
            if (didCompleteSetup) {
                HomeScreen(
                    sharedScope = this@SharedTransitionLayout,
                    animatedScope = this,
                    onOpenTool = { route -> nav.navigate(route) },
                    onOpenSetup = { nav.navigate("setup") },
                    onConnected = { device ->
                        navigationScope.launch {
                            // A buffered connection can arrive while Navigation dispatches ON_RESUME.
                            withFrameNanos { }
                            if (hostLifecycle.currentState == Lifecycle.State.RESUMED &&
                                nav.currentBackStackEntry === homeEntry
                            ) {
                                nav.navigate("device/${Uri.encode(device.name)}")
                            }
                        }
                    },
                )
            } else {
                WelcomeScreen(
                    onContinue = { nav.navigate("initial-setup") { launchSingleTop = true } },
                    onOpenSupport = { nav.navigate("support") },
                )
            }
        }
        composable("initial-setup") {
            OnboardingScreen(
                onSkip = {
                    AppServices.settings.setOnboardingDone()
                    // A fresh install should not meet the "what's new" sheet; only a
                    // version change after setup does.
                    AppServices.settings.acknowledgePublicReleaseNotes(
                        ReleaseHistory.currentNotesVersion,
                    )
                    nav.popBackStack("home", inclusive = false)
                },
                onOpenRemote = { name ->
                    AppServices.settings.setOnboardingDone()
                    AppServices.settings.acknowledgePublicReleaseNotes(
                        ReleaseHistory.currentNotesVersion,
                    )
                    nav.navigate("device/${Uri.encode(name)}?remote=true") { popUpTo("home") }
                },
                onBackToWelcome = { nav.popBackStack() },
                onOpenSupport = { nav.navigate("support") },
                onOpenDebloat = { nav.navigate("debloat") },
            )
        }
        composable("setup") {
            OnboardingScreen(
                onSkip = { nav.popBackStack() },
                onOpenRemote = { name ->
                    nav.navigate("device/${Uri.encode(name)}?remote=true") { popUpTo("home") }
                },
                onOpenSupport = { nav.navigate("support") },
                onOpenDebloat = { nav.navigate("debloat") },
            )
        }
        composable(
            route = "device/{name}?remote={remote}&tab={tab}",
            arguments = listOf(
                navArgument("name") { type = NavType.StringType },
                navArgument("remote") {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument("tab") {
                    type = NavType.StringType
                    defaultValue = "tools"
                },
            ),
        ) { backStackEntry ->
            val name = backStackEntry.arguments?.getString("name") ?: "Device"
            DeviceScreen(
                deviceName = name,
                openRemoteOnStart = backStackEntry.arguments?.getBoolean("remote") == true,
                initialTab = backStackEntry.arguments?.getString("tab") ?: "tools",
                sharedScope = this@SharedTransitionLayout,
                animatedScope = this,
                onBack = { nav.popBackStack("home", inclusive = false) },
                onOpenFiles = { nav.navigate("files") },
                onOpenTweaks = { nav.navigate("tweaks") },
                onOpenMirror = { nav.navigate("mirror/${Uri.encode(name)}") },
                onOpenBackups = { nav.navigate("backups") },
                onOpenStorage = { nav.navigate("storage") },
                onOpenMusic = { nav.navigate("music") },
                onOpenGallery = { nav.navigate("gallery") },
                onOpenLab = { route -> nav.navigate(route) },
                onOpenSettings = { nav.navigate("settings") },
                onAttachToDiagnostics = { layout ->
                    val snapshot = Uri.encode(RemoteLayoutAttachment.encode(layout))
                    nav.navigate("diagnostics?layout=$snapshot") { launchSingleTop = true }
                },
            )
        }
        composable("settings") {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenSetup = { nav.navigate("setup") },
                onOpenSupport = { nav.navigate("support") },
                onOpenDiagnostics = { nav.navigate("diagnostics") },
                onOpenAccess = { nav.navigate("access") },
                onOpenDebloatSource = { nav.navigate("debloat-source") },
            )
        }
        composable("support") {
            SupportScreen(
                onBack = { nav.popBackStack() },
                onOpenReleaseNotes = { nav.navigate("release-notes") },
                onOpenUpdates = { nav.navigate("updates") },
                onOpenAnnouncements = { nav.navigate("announcements") },
                onOpenDiagnostics = { nav.navigate("diagnostics") },
            )
        }
        composable(
            route = "diagnostics?layout={layout}",
            arguments = listOf(navArgument("layout") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }),
        ) { entry ->
            DiagnosticReportScreen(
                onBack = { nav.popBackStack() },
                layoutSnapshot = entry.arguments?.getString("layout"),
            )
        }
        composable("updates") { UpdatesScreen(onBack = { nav.popBackStack() }) }
        composable("announcements") { AnnouncementsScreen(onBack = { nav.popBackStack() }) }
        composable("release-notes") {
            ReleaseNotesScreen(onBack = { nav.popBackStack() })
        }
        composable("debloat") { DebloatScreen(onBack = { nav.popBackStack() }, onOpenSource = { nav.navigate("debloat-source") }) }
        composable("debloat-source") { DebloatSourceScreen(onBack = { nav.popBackStack() }) }
        composable("tweaks") { TweaksScreen(onBack = { nav.popBackStack() }) }
        composable("launchers") { LaunchersScreen(onBack = { nav.popBackStack() }) }
        composable("access") { DeviceAccessScreen(onBack = { nav.popBackStack() }) }
        composable(
            "files?path={path}",
            arguments = listOf(
                navArgument("path") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            FileManagerScreen(
                onBack = { nav.popBackStack() },
                initialPath = entry.arguments?.getString("path"),
            )
        }
        composable("backups") {
            BackupsScreen(onBack = { nav.popBackStack() })
        }
        composable("storage") {
            StorageScreen(
                onBack = { nav.popBackStack() },
                onOpenFolder = { path -> nav.navigate("files?path=${Uri.encode(path)}") },
            )
        }
        composable("music") {
            MusicScreen(onBack = { nav.popBackStack() })
        }
        composable("gallery") {
            com.tvtools.app.ui.gallery.GalleryScreen(onBack = { nav.popBackStack() })
        }
        composable("qr") {
            com.tvtools.app.ui.connect.QrHandoffScreen(
                onBack = { nav.popBackStack() },
                onConnected = { name ->
                    nav.navigate("device/${Uri.encode(name)}") { popUpTo("home") }
                },
            )
        }
        composable("netmap") {
            com.tvtools.app.ui.connect.NetworkMapScreen(
                onBack = { nav.popBackStack() },
                onConnected = { name ->
                    nav.navigate("device/${Uri.encode(name)}") { popUpTo("home") }
                },
            )
        }
        composable("hotspot") {
            com.tvtools.app.ui.connect.HotspotGuideScreen(onBack = { nav.popBackStack() })
        }
        composable("rooms") {
            com.tvtools.app.ui.connect.RoomsScreen(onBack = { nav.popBackStack() })
        }
        composable("doctor") {
            com.tvtools.app.ui.connect.ConnectionDoctorScreen(
                onBack = { nav.popBackStack() },
                onConnected = { name ->
                    nav.navigate("device/${Uri.encode(name)}") { popUpTo("home") }
                },
            )
        }
        composable("mdns") {
            com.tvtools.app.ui.connect.MdnsBrowserScreen(onBack = { nav.popBackStack() })
        }
        composable("cast") { CastScreen(onBack = { nav.popBackStack() }) }
        composable("speed") { SpeedTestScreen(onBack = { nav.popBackStack() }) }
        composable("livetv") { LiveTvScreen(onBack = { nav.popBackStack() }) }
        composable("mouse") { MouseKeyboardScreen(onBack = { nav.popBackStack() }) }
        composable("health") { HealthScreen(onBack = { nav.popBackStack() }) }
        composable("users") { UsersScreen(onBack = { nav.popBackStack() }) }
        composable("sftp") { SftpScreen(onBack = { nav.popBackStack() }) }
        composable("ir") { IrScreen(onBack = { nav.popBackStack() }) }
        composable("kids") { KidsScreen(onBack = { nav.popBackStack() }) }
        composable("launchpad") { LaunchpadScreen(onBack = { nav.popBackStack() }) }
        composable("automations") { AutomationsScreen(onBack = { nav.popBackStack() }) }
        composable(
            route = "mirror/{name}",
            arguments = listOf(navArgument("name") { type = NavType.StringType }),
        ) { entry ->
            MirrorScreen(
                deviceName = entry.arguments?.getString("name") ?: "TV",
                onBack = { nav.popBackStack() },
            )
        }
    }
    } // SharedTransitionLayout
    visibleOffer?.let { update ->
        StartupUpdateBanner(
            update = update,
            onOpenUpdates = {
                StartupUpdates.dismiss()
                nav.navigate("updates") { launchSingleTop = true }
            },
            onDismiss = StartupUpdates::dismiss,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
    }

    pendingPublicNotes?.let { version ->
        PublicReleaseNotesSheet(
            onDismiss = { AppServices.settings.acknowledgePublicReleaseNotes(version) },
            onOpenSupport = {
                AppServices.settings.acknowledgePublicReleaseNotes(version)
                nav.navigate("support") { launchSingleTop = true }
            },
        )
    }

    pendingShare?.takeIf { setupCompleted }?.let { (uri, mime) ->
        ShareToTvDialog(
            uri = uri,
            mime = mime,
            onDismiss = { AppServices.pendingShare.value = null },
            onOpenDevices = {
                AppServices.pendingShare.value = null
                nav.navigate("home") { popUpTo("home") { inclusive = true } }
            },
        )
    }
}
