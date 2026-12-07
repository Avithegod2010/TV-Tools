package com.tvtools.app

import android.app.Application
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import com.tvtools.app.data.Diagnostics
import com.tvtools.app.media.MediaNotificationController
import com.tvtools.app.widget.NowPlayingWidgetProvider
import com.tvtools.app.widget.RemoteWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TvToolsApp : Application() {
    @Volatile private var localizedResources: Resources? = null
    private var configurationLocales: LocaleList? = null
    private val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun getResources(): Resources = localizedResources ?: super.getResources()

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppLanguage.migrateToPlatform(this)
        updateResources()
        configurationLocales = super.getResources().configuration.locales
        Diagnostics.install(this)
        AppServices.init(this)
        Diagnostics.record(
            "startup",
            "TV Tools ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        )
        // Connection changes and their reasons are the first thing a report needs.
        processScope.launch {
            AppServices.adb.connections.collect { device ->
                Diagnostics.record(
                    "adb",
                    if (device == null) {
                        "disconnected"
                    } else {
                        "connected ${device.host}:${device.port}"
                    },
                )
            }
        }
        processScope.launch {
            AppServices.recovery.status.collect { status ->
                Diagnostics.record("adb", "status ${status.name}")
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (configurationLocales != newConfig.locales) {
            configurationLocales = newConfig.locales
            refreshLanguage()
        }
    }

    internal fun refreshLanguage() {
        updateResources()
        NowPlayingWidgetProvider.render(this)
        RemoteWidgetProvider.refresh(this)
        MediaNotificationController.refreshLanguage(this)
    }

    private fun updateResources() {
        val localizedContext = AppLanguage.wrapLegacyContext(baseContext)
        localizedResources = localizedContext.takeUnless { it === baseContext }?.resources
    }

    companion object {
        lateinit var instance: TvToolsApp
            private set
    }
}
