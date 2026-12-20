package rpt.tool.marimocare.utils.notification

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import rpt.tool.marimocare.R
import rpt.tool.marimocare.utils.AlertDataUtils
import rpt.tool.marimocare.utils.AppUtils
import rpt.com.base.log.d
import rpt.tool.marimocare.utils.managers.SharedPreferencesManager
import rpt.tool.marimocare.utils.widget.MarimoWidgetProvider
import java.time.LocalTime

class NotifyWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    @RequiresApi(Build.VERSION_CODES.O)
    override suspend fun doWork(): androidx.work.ListenableWorker.Result {

        d("NotifyWorker", "Worker START")

        val notificationHelper = NotificationHelper(applicationContext)
        val todayDate = AppUtils.getCurrentDate()
        val currentHour = LocalTime.now().hour

        // Today Notifications - Fires every hour if water is not changed
        if (SharedPreferencesManager.showAlertToday) {
            val marimosToday = AlertDataUtils.getMarimosToNotifyToday()
            if (marimosToday.isNotEmpty()) {
                val names = marimosToday.joinToString(", ") { it.name }
                notificationHelper.sendNotification(
                    title = applicationContext.getString(R.string.water_change_today),
                    message = applicationContext.getString(R.string.today_marimo_list, names),
                    notificationId = NotificationHelper.TODAY_NOTIFICATION_ID,
                    marimoIds = marimosToday.map { it.code }.toIntArray()
                )
            }
        }

        // Overdue and Due Soon Notifications - Once per day around 9:00 AM
        if (currentHour >= 9 && SharedPreferencesManager.lastDailyNotificationDate != todayDate) {
            
            val marimosLate = AlertDataUtils.getMarimosLate()

            // Standard Overdue Notifications (stop repeating daily once a marimo enters recovery)
            if (SharedPreferencesManager.showAlertOverdue) {
                val standardLate = marimosLate.filter {
                    AlertDataUtils.getDaysOverdue(it) < AlertDataUtils.RECOVERY_FIRST_DAYS
                }
                if (standardLate.isNotEmpty()) {
                    val names = standardLate.joinToString(", ") { it.name }
                    notificationHelper.sendNotification(
                        title = applicationContext.getString(R.string.attention),
                        message = applicationContext.getString(R.string.overdue_marimo, names),
                        notificationId = NotificationHelper.OVERDUE_NOTIFICATION_ID,
                        marimoIds = standardLate.map { it.code }.toIntArray()
                    )
                }
            }

            // Gentle Recovery Notifications - Spaced prompts at 21, 60, and 120 days overdue
            val recovery = AlertDataUtils.evaluateRecoveryNotification(marimosLate)
            if (recovery != null) {
                val names = recovery.marimos.joinToString(", ") { it.name }
                val isSingle = recovery.marimos.size == 1
                val (titleRes, messageRes) = when (recovery.stage) {
                    3 -> R.string.recovery_title_final to
                        if (isSingle) R.string.recovery_message_final_one
                        else R.string.recovery_message_final_many
                    2 -> R.string.recovery_title_checkin to
                        if (isSingle) R.string.recovery_message_checkin_one
                        else R.string.recovery_message_checkin_many
                    else -> R.string.recovery_title_gentle to
                        if (isSingle) R.string.recovery_message_gentle_one
                        else R.string.recovery_message_gentle_many
                }

                val sent = notificationHelper.sendGentleNotification(
                    title = applicationContext.getString(titleRes),
                    message = applicationContext.getString(messageRes, names),
                    marimoIds = recovery.marimos.map { it.code }.toIntArray()
                )
                if (sent) {
                    SharedPreferencesManager.recoveryNotificationState = recovery.updatedState
                }
            }

            // Due Soon Notifications
            if (SharedPreferencesManager.showAlertSoon) {
                val marimosSoon = AlertDataUtils.getMarimosDueSoon(1)
                if (marimosSoon.isNotEmpty()) {
                    val names = marimosSoon.joinToString(", ") { it.name }
                    val title = applicationContext.getString(R.string.due_soon)
                    val message = if (marimosSoon.size == 1)
                        applicationContext.getString(R.string.soon_marimo_one, names)
                    else
                        applicationContext.getString(R.string.soon_marimo, names)

                    notificationHelper.sendNotification(
                        title = title,
                        message = message,
                        notificationId = NotificationHelper.SOON_NOTIFICATION_ID,
                        marimoIds = marimosSoon.map { it.code }.toIntArray()
                    )
                }
            }

            // Mark daily notifications as sent for today
            SharedPreferencesManager.lastDailyNotificationDate = todayDate
        }

        MarimoWidgetProvider.requestUpdate(applicationContext)

        return androidx.work.ListenableWorker.Result.success()
    }
}