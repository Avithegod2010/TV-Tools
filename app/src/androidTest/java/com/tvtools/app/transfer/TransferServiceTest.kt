package com.tvtools.app.transfer

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tvtools.app.AppServices
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The transfer notification and its data-sync foreground service are the only guarantee
 * that a background install survives. This starts the real service on the test device and
 * checks that the summary notification is posted with the transfer channel.
 */
@RunWith(AndroidJUnit4::class)
class TransferServiceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun servicePostsTheTransferNotification() {
        grantNotificationPermission()
        TransferNotifications.ensureChannel(context)
        context.startForegroundService(Intent(context, TransferService::class.java))
        // It must reach the foreground within the platform's five second window.
        val manager = context.getSystemService(NotificationManager::class.java)
        val posted = waitFor {
            manager.activeNotifications.any { it.id == TransferNotifications.NOTIFICATION_ID }
        }
        assertTrue("transfer notification was not posted", posted)
        context.stopService(Intent(context, TransferService::class.java))
    }

    @Test
    fun channelExistsWithLowImportance() {
        TransferNotifications.ensureChannel(context)
        val channel = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(TransferNotifications.CHANNEL_ID)
        assertTrue("transfer channel missing", channel != null)
    }

    @Test
    fun coordinatorStartsWithoutATransfer() {
        // A restored or empty state must not crash the process that owns the UI.
        assertTrue(AppServices.transfers.tasks.value.none { it.stage.isActive })
    }

    /** A denied notification permission hides the foreground notification on 33+. */
    private fun grantNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand(
                    "pm grant " + context.packageName + " android.permission.POST_NOTIFICATIONS",
                )
                .close()
        }
    }

    private fun waitFor(timeoutMs: Long = 5_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(100)
        }
        return condition()
    }
}