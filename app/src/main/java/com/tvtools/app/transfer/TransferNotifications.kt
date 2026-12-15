package com.tvtools.app.transfer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.tvtools.app.AppLanguage
import com.tvtools.app.MainActivity
import com.tvtools.app.R
import com.tvtools.app.ui.common.formatBytes

/**
 * One summary notification for every active transfer: the current item, its stage, the
 * overall progress and a single Cancel action for the running task.
 */
internal object TransferNotifications {
    const val NOTIFICATION_ID = 7782
    const val CHANNEL_ID = "transfers"
    const val ACTION_CANCEL = "com.tvtools.app.TRANSFER_CANCEL"
    const val EXTRA_TASK_ID = "transfer_task_id"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val localized = AppLanguage.localizedContext(context)
        val channel = NotificationChannel(
            CHANNEL_ID,
            localized.getString(R.string.transfer_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = localized.getString(R.string.transfer_channel_description)
            setShowBadge(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    fun build(context: Context, tasks: List<TransferTask>): Notification {
        ensureChannel(context)
        val localized = AppLanguage.localizedContext(context)
        val active = tasks.filter { it.stage.isActive }
        val current = active.firstOrNull { it.stage == TransferStage.INSTALLING }
            ?: active.firstOrNull()
        val waiting = (active.size - 1).coerceAtLeast(0)

        val installingOnTv = current != null && current.kind == TransferKind.INSTALL &&
            current.stage.isInstalling
        val title = when {
            current == null -> localized.getString(R.string.transfer_notification_title)
            current.kind == TransferKind.INSTALL && current.stage == TransferStage.INSTALLING ->
                localized.getString(R.string.transfer_notification_installing)
            current.kind == TransferKind.INSTALL && current.stage == TransferStage.VERIFYING ->
                localized.getString(R.string.install_stage_verifying)
            current.stage == TransferStage.RECONNECTING ->
                localized.getString(R.string.transfer_notification_reconnecting)
            else -> localized.getString(R.string.transfer_notification_title)
        }
        val detail = when {
            current == null -> localized.getString(R.string.transfer_notification_working)
            current.stage == TransferStage.RECONNECTING ->
                localized.getString(R.string.transfer_notification_waiting_for_tv, current.label)
            current.totalBytes > 0L -> localized.getString(
                R.string.transfer_notification_detail,
                current.label,
                current.percent,
                formatBytes(current.doneBytes),
                formatBytes(current.totalBytes),
            )
            else -> current.label
        }
        val text = if (waiting > 0) {
            localized.getString(R.string.transfer_notification_queued, detail, waiting)
        } else detail

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openIntent(context))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)

        if (current == null || installingOnTv) {
            // The file is fully sent; the second bar is the installation itself, which
            // has no byte count and runs until the TV confirms the package.
            builder.setProgress(0, 0, true)
        } else if (current.totalBytes > 0L && current.stage != TransferStage.RECONNECTING) {
            builder.setProgress(100, current.percent, false)
        } else {
            builder.setProgress(0, 0, true)
        }

        val cancelId = current?.id
        if (cancelId != null && current.canCancel) {
            val cancel = PendingIntent.getService(
                context,
                cancelId.hashCode(),
                Intent(context, TransferService::class.java)
                    .setAction(ACTION_CANCEL)
                    .putExtra(EXTRA_TASK_ID, cancelId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(
                NotificationCompat.Action.Builder(
                    null,
                    localized.getString(R.string.transfer_notification_cancel),
                    cancel,
                ).build(),
            )
        }
        return builder.build()
    }

    /** Progress updates after the service owns the foreground notification. */
    fun update(context: Context, tasks: List<TransferTask>) {
        // A denied POST_NOTIFICATIONS must not throw; the foreground service keeps running
        // and the system simply hides the notification.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notification = build(context, tasks)
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the call.
        }
    }
    private fun openIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}