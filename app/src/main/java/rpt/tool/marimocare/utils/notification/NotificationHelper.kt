package rpt.tool.marimocare.utils.notification

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresPermission
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import rpt.tool.marimocare.MainActivity
import rpt.tool.marimocare.R
import rpt.tool.marimocare.utils.notification.receiver.NotificationActionReceiver

class NotificationHelper(private val context: Context) {

    companion object {
        const val RECOVERY_NOTIFICATION_ID = 9001
        const val TODAY_NOTIFICATION_ID = 9002
        const val OVERDUE_NOTIFICATION_ID = 9003
        const val SOON_NOTIFICATION_ID = 9004
    }

    private val CHANNEL_ID = "auto_notify_channel"
    private val RECOVERY_CHANNEL_ID = "recovery_notify_channel"

    init {
        createNotificationChannel()
    }

    private fun buildDoneAction(
        marimoIds: IntArray,
        notificationId: Int
    ): NotificationCompat.Action {
        val doneIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_MARK_WATER_DONE
            putExtra(NotificationActionReceiver.EXTRA_MARIMO_IDS, marimoIds)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val donePendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Action.Builder(
            R.drawable.ic_check_mark,
            context.getString(R.string.done),
            donePendingIntent
        ).build()
    }

    fun sendNotification(
        title: String,
        message: String,
        notificationId: Int = System.currentTimeMillis().toInt(),
        marimoIds: IntArray? = null
    ) {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (marimoIds != null && marimoIds.isNotEmpty()) {
            builder.addAction(buildDoneAction(marimoIds, notificationId))
        }

        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    }

    fun sendGentleNotification(
        title: String,
        message: String,
        marimoIds: IntArray? = null
    ): Boolean {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, RECOVERY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (marimoIds != null && marimoIds.isNotEmpty()) {
            builder.addAction(buildDoneAction(marimoIds, RECOVERY_NOTIFICATION_ID))
        }

        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        NotificationManagerCompat.from(context).notify(RECOVERY_NOTIFICATION_ID, builder.build())
        return true
    }

    fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager: NotificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val name = "Canale Notifiche Automatiche"
            val descriptionText = "Notifiche automatiche per i Marimo"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            notificationManager.createNotificationChannel(channel)

            val recoveryName = context.getString(R.string.recovery_channel_name)
            val recoveryDesc = context.getString(R.string.recovery_channel_description)
            val recoveryChannel = NotificationChannel(
                RECOVERY_CHANNEL_ID,
                recoveryName,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = recoveryDesc
            }
            notificationManager.createNotificationChannel(recoveryChannel)
        }
    }
}