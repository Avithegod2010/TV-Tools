package com.tvtools.app.transfer

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The foreground service cannot be started from a headless instrumentation run (Android
 * blocks background foreground-service starts), so this checks the pieces that decide what
 * the user sees: the channel, the summary content, progress and the cancel action.
 */
@RunWith(AndroidJUnit4::class)
class TransferServiceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun channelExistsWithLowImportance() {
        TransferNotifications.ensureChannel(context)
        val channel = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(TransferNotifications.CHANNEL_ID)
        assertNotNull("transfer channel missing", channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    }

    @Test
    fun summaryShowsTheCurrentFilePercentageAndQueuedCount() {
        val sending = TransferTask(
            id = "a",
            kind = TransferKind.INSTALL,
            label = "Demo.apk",
            stage = TransferStage.SENDING,
            totalBytes = 200,
            doneBytes = 90,
        )
        val queued = sending.copy(id = "b", stage = TransferStage.PREPARING)
        val notification = TransferNotifications.build(context, listOf(sending, queued))
        val text = notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertTrue("file name missing from '$text'", text.contains("Demo.apk"))
        assertTrue("percentage missing from '$text'", text.contains("45"))
        assertTrue("queued count missing from '$text'", text.contains("1"))
        val progress = notification.extras.getInt(NotificationCompat.EXTRA_PROGRESS_MAX)
        assertEquals(100, progress)
        assertEquals(45, notification.extras.getInt(NotificationCompat.EXTRA_PROGRESS))
        assertTrue("cancel action missing", notification.actions.orEmpty().isNotEmpty())
    }

    @Test
    fun reconnectingUsesAnIndeterminateProgress() {
        val task = TransferTask(
            id = "c",
            kind = TransferKind.UPLOAD,
            label = "clip.mp4",
            stage = TransferStage.RECONNECTING,
            totalBytes = 200,
            doneBytes = 40,
        )
        val notification = TransferNotifications.build(context, listOf(task))
        assertEquals(0, notification.extras.getInt(NotificationCompat.EXTRA_PROGRESS_MAX))
    }

    @Test
    fun noCancelActionOnceThePackageManagerOwnsTheInstall() {
        val installing = TransferTask(
            id = "d",
            kind = TransferKind.INSTALL,
            label = "Demo.apk",
            stage = TransferStage.INSTALLING,
            totalBytes = 200,
            doneBytes = 200,
        )
        val notification = TransferNotifications.build(context, listOf(installing))
        assertTrue(notification.actions.orEmpty().isEmpty())
    }
}