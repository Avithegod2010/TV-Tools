package com.tvtools.app

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import java.util.Locale

internal enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ENGLISH("en"),
    RUSSIAN("ru"),
    UKRAINIAN("uk"),
    SPANISH("es"),
    HINDI("hi"),
    FRENCH("fr"),
    GERMAN("de"),
    SIMPLIFIED_CHINESE("zh-Hans");

    fun nativeName(): String {
        if (this == SIMPLIFIED_CHINESE) return "简体中文"
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    }

    companion object {
        private const val PREFS = "app_language"
        private const val LEGACY_TAG = "legacy_tag"
        private const val MIGRATED = "migrated_to_locale_manager"

        internal fun fromTag(tag: String): AppLanguage {
            if (tag.isEmpty()) return SYSTEM
            val locale = Locale.forLanguageTag(tag)
            val canonical = locale.toLanguageTag()
            entries.firstOrNull { it.tag.equals(canonical, ignoreCase = true) }?.let { return it }
            if (locale.language == "zh" &&
                (locale.script == "Hans" || (locale.script.isEmpty() && locale.country in setOf("CN", "SG")))
            ) return SIMPLIFIED_CHINESE
            return entries.firstOrNull { it.tag == locale.language } ?: SYSTEM
        }

        fun selected(context: Context): AppLanguage = fromTag(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                localeManager(context).applicationLocales[0]?.toLanguageTag().orEmpty()
            } else {
                legacyTag(context)
            }
        )

        fun set(activity: Activity, language: AppLanguage) {
            val hasOverride = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                !localeManager(activity).applicationLocales.isEmpty
            } else {
                legacyTag(activity).isNotEmpty()
            }
            if (selected(activity) == language && (language != SYSTEM || !hasOverride)) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                localeManager(activity).applicationLocales = LocaleList.forLanguageTags(language.tag)
            } else {
                preferences(activity).edit().putString(LEGACY_TAG, language.tag).apply()
            }
            TvToolsApp.instance.refreshLanguage()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) activity.recreate()
        }

        fun migrateToPlatform(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
            val prefs = preferences(context)
            if (prefs.getBoolean(MIGRATED, false)) return
            val manager = localeManager(context)
            val tag = legacyTag(context)
            if (tag.isNotEmpty() && manager.applicationLocales.isEmpty) {
                manager.applicationLocales = LocaleList.forLanguageTags(tag)
            }
            prefs.edit().putBoolean(MIGRATED, true).apply()
        }

        fun wrapLegacyContext(context: Context): Context =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                withLocales(context, LocaleList.forLanguageTags(legacyTag(context)))
            } else {
                context
            }

        // Resolve the live choice even while a locale-triggered configuration change is pending.
        fun localizedContext(context: Context): Context {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return wrapLegacyContext(context)
            val manager = localeManager(context)
            val locales = manager.applicationLocales.takeUnless { it.isEmpty } ?: manager.systemLocales
            return withLocales(context, locales)
        }

        private fun withLocales(context: Context, locales: LocaleList): Context =
            if (locales.isEmpty) context
            else context.createConfigurationContext(Configuration().apply { setLocales(locales) })

        private fun preferences(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        private fun legacyTag(context: Context) = preferences(context).getString(LEGACY_TAG, "").orEmpty()

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        private fun localeManager(context: Context) = context.getSystemService(LocaleManager::class.java)!!
    }
}
