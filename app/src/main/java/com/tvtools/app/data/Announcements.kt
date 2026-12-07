package com.tvtools.app.data

import android.content.res.Resources
import com.tvtools.app.BuildConfig
import com.tvtools.app.R

/**
 * A local beta test announcement. The remote [AnnouncementFeed] stays the long-term
 * source; this is the immediate notice shown in beta builds.
 * Named LocalAnnouncement so it does not clash with the remote-feed model.
 */
data class LocalAnnouncement(
    val id: String,
    val title: String,
    val body: String,
    val url: String,
    val urlLabel: String,
)

/** Local beta test announcement. A future remote feed can replace it. */
val BETA_TEST_ANNOUNCEMENT = LocalAnnouncement(
    id = "beta-telegram-test-1",
    title = "Join the TV Tools Telegram group",
    body = "This is a testing prompt. Join our Telegram channel to follow beta builds, report issues, and send feedback.",
    url = "https://t.me/avithegod_github",
    urlLabel = "Join @avithegod_github",
)

/** Beta builds only: the announcement is absent from stable builds. */
fun currentAnnouncement(): LocalAnnouncement? = if (BuildConfig.IS_BETA) BETA_TEST_ANNOUNCEMENT else null

/** Same gate as [currentAnnouncement], with the visible text translated for the current locale. */
fun currentAnnouncement(res: Resources): LocalAnnouncement? = if (BuildConfig.IS_BETA) {
    BETA_TEST_ANNOUNCEMENT.copy(
        title = res.getString(R.string.announcement_beta_title),
        body = res.getString(R.string.announcement_beta_body),
        urlLabel = res.getString(R.string.announcement_beta_join),
    )
} else {
    null
}
