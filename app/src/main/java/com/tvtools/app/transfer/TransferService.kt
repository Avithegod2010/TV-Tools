package com.tvtools.app.transfer

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.tvtools.app.AppServices

/**
 * Holds the data-sync foreground slot while a transfer runs. All state and work live in
 * [TransferCoordinator]; this service only keeps the process and the notification alive.
 */
class TransferService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        TransferNotifications.ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TransferNotifications.ACTION_CANCEL) {
            intent.getStringExtra(TransferNotifications.EXTRA_TASK_ID)?.let { id ->
                AppServices.transfers.cancel(id)
            }
        }
        val started = runCatching {
            startForeground(
                TransferNotifications.NOTIFICATION_ID,
                TransferNotifications.build(this, AppServices.transfers.tasks.value),
            )
        }
        if (started.isFailure) {
            // A blocked start (background restriction) must not leave a half-dead service.
            android.util.Log.w("TvToolsTransfer", "foreground start failed", started.exceptionOrNull())
            stopSelf()
            return START_NOT_STICKY
        }
        AppServices.transfers.onServiceStarted()
        return START_NOT_STICKY
    }

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, TransferService::class.java))
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, TransferService::class.java)) }
        }
    }
}