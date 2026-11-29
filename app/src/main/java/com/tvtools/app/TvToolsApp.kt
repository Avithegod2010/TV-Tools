package com.tvtools.app

import android.app.Application
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import com.tvtools.app.media.MediaNotificationController
import com.tvtools.app.widget.NowPlayingWidgetProvider
import com.tvtools.app.widget.RemoteWidgetProvider

class TvToolsApp : Application() {
    @Volatile private var localizedResources: Resources? = null
    private var configurationLocales: LocaleList? = null

    override fun getResources(): Resources = localizedResources ?: super.getResources()

    override fun onCreate() {
        super.onCreate()
        instance = this
        AppLanguage.migrateToPlatform(this)
        updateResources()
        configurationLocales = super.getResources().configuration.locales
        com.tvtools.app.data.Diagnostics.install(this)
        AppServices.init(this)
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
