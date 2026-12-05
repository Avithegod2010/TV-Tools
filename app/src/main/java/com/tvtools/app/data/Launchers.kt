package com.tvtools.app.data

import androidx.annotation.StringRes
import com.tvtools.app.R

/** What the card can actually do on the TV. */
enum class LauncherKind {
    /** Declares the HOME intent and can become the TV's home screen. */
    LAUNCHER,

    /** A phone-side helper that changes the TV's home screen; never set as home itself. */
    COMPANION,
}

/**
 * One curated recommendation. Only the official page is opened; the app never
 * downloads or redistributes an APK.
 */
data class RecommendedLauncher(
    val id: String,
    val name: String,
    val packageName: String,
    @StringRes val description: Int,
    val homepage: String,
    @StringRes val source: Int,
    val license: String,
    val kind: LauncherKind,
    val latestVersion: String? = null,
)

object LauncherCatalog {

    val recommended: List<RecommendedLauncher> = listOf(
        RecommendedLauncher(
            id = "projectivy",
            name = "Projectivy Launcher",
            packageName = "com.spocky.projengmenu",
            description = R.string.launchers_225_projectivy_description,
            homepage = "https://play.google.com/store/apps/details?id=com.spocky.projengmenu",
            source = R.string.launchers_225_source_play,
            license = "Proprietary · free + premium",
            kind = LauncherKind.LAUNCHER,
        ),
        RecommendedLauncher(
            id = "tvos",
            name = "tvOS Launcher",
            packageName = "com.techgenius.tvoslauncher",
            description = R.string.launchers_225_tvos_description,
            homepage = "https://github.com/techgenius1/tvOS-Launcher",
            source = R.string.launchers_225_source_github,
            license = "Apache-2.0",
            kind = LauncherKind.LAUNCHER,
            latestVersion = "2.3.0",
        ),
        RecommendedLauncher(
            id = "cleanyourtv",
            name = "Clean YourTV",
            packageName = "tv.cleanyour.app",
            description = R.string.launchers_225_cleanyourtv_description,
            homepage = "https://f-droid.org/en/packages/tv.cleanyour.app/",
            source = R.string.launchers_225_source_fdroid,
            license = "MIT",
            kind = LauncherKind.COMPANION,
            latestVersion = "0.4.8",
        ),
    )

    fun byPackage(packageName: String?): RecommendedLauncher? =
        recommended.firstOrNull { it.packageName == packageName }
}
