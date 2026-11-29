package com.tvtools.app.ui.about

import androidx.annotation.StringRes
import com.tvtools.app.BuildConfig
import com.tvtools.app.R

object ReleaseHistory {
    val currentIsBeta: Boolean = BuildConfig.IS_BETA
    val currentPublicVersion: String? = BuildConfig.VERSION_NAME.takeUnless { currentIsBeta }

    internal const val firstBetaVersion = "1.95"
    internal const val nextPublicVersion = "2.00"

    // Keep one entry per version. Older beta notes remain available in the timeline.
    private val highlightsByVersion = mapOf(
        firstBetaVersion to listOf(
            ReleaseHighlight(R.string.about_note_appearance, R.string.about_note_appearance_detail),
            ReleaseHighlight(R.string.about_note_setup, R.string.about_note_setup_detail),
            ReleaseHighlight(R.string.about_note_remote, R.string.about_note_remote_detail),
            ReleaseHighlight(R.string.about_note_music, R.string.about_note_music_detail),
        ),
    )

    internal val currentHighlights: List<ReleaseHighlight>
        get() = highlightsByVersion[BuildConfig.VERSION_NAME].orEmpty()
}

internal data class ReleaseHighlight(
    @StringRes val title: Int,
    @StringRes val detail: Int,
)
