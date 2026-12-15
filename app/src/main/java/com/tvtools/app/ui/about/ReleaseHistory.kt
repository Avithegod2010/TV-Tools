package com.tvtools.app.ui.about

import androidx.annotation.StringRes
import com.tvtools.app.BuildConfig
import com.tvtools.app.R

object ReleaseHistory {
    val currentIsBeta: Boolean = BuildConfig.IS_BETA

    /** Version the update sheet compares against, for beta and stable alike. */
    val currentNotesVersion: String = BuildConfig.VERSION_NAME

    internal const val firstBetaVersion = "1.95"
    internal const val nextPublicVersion = "2.0.0"

    private val sharedHighlights = listOf(
        ReleaseHighlight(R.string.about_note_appearance, R.string.about_note_appearance_detail),
        ReleaseHighlight(R.string.about_note_setup, R.string.about_note_setup_detail),
        ReleaseHighlight(R.string.about_note_remote, R.string.about_note_remote_detail),
        ReleaseHighlight(R.string.about_note_music, R.string.about_note_music_detail),
    )

    private val v220Highlights = listOf(
        ReleaseHighlight(R.string.about_note_220_looks, R.string.about_note_220_looks_detail),
        ReleaseHighlight(R.string.about_note_220_settings, R.string.about_note_220_settings_detail),
        ReleaseHighlight(R.string.about_note_220_remote, R.string.about_note_220_remote_detail),
        ReleaseHighlight(R.string.about_note_220_tweaks, R.string.about_note_220_tweaks_detail),
        ReleaseHighlight(R.string.about_note_220_lists, R.string.about_note_220_lists_detail),
        ReleaseHighlight(R.string.about_note_220_speed, R.string.about_note_220_speed_detail),
    )

    private val v225Highlights = listOf(
        ReleaseHighlight(R.string.about_note_225_hero, R.string.about_note_225_hero_detail),
        ReleaseHighlight(R.string.about_note_225_dock, R.string.about_note_225_dock_detail),
        ReleaseHighlight(R.string.about_note_225_tweaks, R.string.about_note_225_tweaks_detail),
        ReleaseHighlight(R.string.about_note_225_apps, R.string.about_note_225_apps_detail),
        ReleaseHighlight(R.string.about_note_225_debloat, R.string.about_note_225_debloat_detail),
        ReleaseHighlight(R.string.about_note_225_settings, R.string.about_note_225_settings_detail),
        ReleaseHighlight(R.string.about_note_225_launchers, R.string.about_note_225_launchers_detail),
        ReleaseHighlight(R.string.about_note_225_remote_space, R.string.about_note_225_remote_space_detail),
        ReleaseHighlight(R.string.about_note_225_upload, R.string.about_note_225_upload_detail),
        ReleaseHighlight(R.string.about_note_225_sort, R.string.about_note_225_sort_detail),
    )

    private val v230Highlights = listOf(
        ReleaseHighlight(R.string.about_note_230_transfers, R.string.about_note_230_transfers_detail),
        ReleaseHighlight(R.string.about_note_230_installs, R.string.about_note_230_installs_detail),
        ReleaseHighlight(R.string.about_note_230_security, R.string.about_note_230_security_detail),
        ReleaseHighlight(R.string.about_note_230_identity, R.string.about_note_230_identity_detail),
        ReleaseHighlight(R.string.about_note_230_dock, R.string.about_note_230_dock_detail),
    )

    private val highlightsByVersion = mapOf(
        "2.3.0" to v230Highlights,
        "2.2.5" to v225Highlights,
        "2.2.0" to v220Highlights,
        firstBetaVersion to sharedHighlights,
        nextPublicVersion to sharedHighlights + listOf(
            ReleaseHighlight(R.string.about_note_security, R.string.about_note_security_detail),
            ReleaseHighlight(R.string.about_note_diagnostics, R.string.about_note_diagnostics_detail),
            ReleaseHighlight(R.string.about_note_updates, R.string.about_note_updates_detail),
        ),
    )

    internal val currentHighlights: List<ReleaseHighlight>
        get() = highlightsByVersion[BuildConfig.VERSION_NAME].orEmpty()
}

internal data class ReleaseHighlight(
    @StringRes val title: Int,
    @StringRes val detail: Int,
)
