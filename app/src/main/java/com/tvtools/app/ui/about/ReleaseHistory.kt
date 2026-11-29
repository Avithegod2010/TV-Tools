package com.tvtools.app.ui.about

import androidx.annotation.StringRes
import com.tvtools.app.BuildConfig
import com.tvtools.app.R

object ReleaseHistory {
    val currentIsBeta: Boolean = BuildConfig.IS_BETA
    val currentPublicVersion: String? = BuildConfig.VERSION_NAME.takeUnless { currentIsBeta }

    internal const val firstBetaVersion = "1.95"
    internal const val nextPublicVersion = "2.0.0"

    private val sharedHighlights = listOf(
        ReleaseHighlight(R.string.about_note_appearance, R.string.about_note_appearance_detail),
        ReleaseHighlight(R.string.about_note_setup, R.string.about_note_setup_detail),
        ReleaseHighlight(R.string.about_note_remote, R.string.about_note_remote_detail),
        ReleaseHighlight(R.string.about_note_music, R.string.about_note_music_detail),
    )

    private val highlightsByVersion = mapOf(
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
