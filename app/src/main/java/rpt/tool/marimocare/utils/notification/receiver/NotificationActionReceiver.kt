package rpt.tool.marimocare.utils.notification.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import rpt.com.base.log.d
import rpt.tool.marimocare.MarimoCareApplication
import rpt.tool.marimocare.utils.AlertDataUtils
import rpt.tool.marimocare.utils.AppUtils
import rpt.tool.marimocare.utils.managers.AchievementManager
import rpt.tool.marimocare.utils.managers.RepositoryManager
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class NotificationActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_MARK_WATER_DONE = "rpt.tool.marimocare.ACTION_MARK_WATER_DONE"
        const val EXTRA_MARIMO_IDS = "extra_marimo_ids"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_MARK_WATER_DONE) return

        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (notificationId != -1) {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }

        val marimoIds = intent.getIntArrayExtra(EXTRA_MARIMO_IDS)
        if (marimoIds == null || marimoIds.isEmpty()) return

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        MarimoCareApplication.instance.applicationScope.launch(Dispatchers.IO) {
            try {
                val today = LocalDate.now()
                val todayDate = AppUtils.getCurrentDate()
                var anyEarlyBird = false
                var anyWelcomeBack = false

                marimoIds.forEach { marimoId ->
                    val marimo = RepositoryManager.marimoRepository.getMarimo(marimoId)
                        ?: return@forEach

                    if (marimo.nextChange.isNotBlank()) {
                        try {
                            val nextChangeDate = LocalDate.parse(marimo.nextChange)
                            val daysUntilDeadline = ChronoUnit.DAYS.between(today, nextChangeDate)
                            if (daysUntilDeadline >= 2) {
                                anyEarlyBird = true
                            }
                        } catch (_: Exception) {
                            // ignore
                        }
                    }

                    val previousLastChanged = marimo.lastChanged
                    if (!previousLastChanged.isNullOrBlank()) {
                        try {
                            val lastChangedDate = LocalDate.parse(previousLastChanged)
                            val daysWithoutChange = ChronoUnit.DAYS.between(lastChangedDate, today)
                            if (daysWithoutChange > 150) {
                                anyWelcomeBack = true
                            }
                        } catch (_: Exception) {
                            // ignore
                        }
                    }

                    RepositoryManager.marimoRepository.updateWaterMarimo(todayDate, marimoId)
                    RepositoryManager.marimoRepository.addWaterChanges(
                        marimoId,
                        todayDate,
                        null,
                        null,
                        false
                    )
                    RepositoryManager.marimoRepository.updateHealthScore(marimoId, todayDate, 100)
                }

                AlertDataUtils.recalc(appContext)

                val allMarimos = RepositoryManager.marimoRepository.getAllSync()
                val allChanges = RepositoryManager.marimoRepository.getAllChanges()
                var overdueTotalCount = 0

                allMarimos.forEach { m ->
                    val mChanges = allChanges.filter { it.coderMarimo == m.code.toString() }
                        .filter { !it.waterChangeData.isNullOrBlank() }
                        .sortedBy { it.waterChangeData }

                    var lastDate: LocalDate? = m.registrationDate?.let {
                        try { LocalDate.parse(it) } catch (_: Exception) { null }
                    }

                    mChanges.forEach { change ->
                        try {
                            val changeDate = LocalDate.parse(change.waterChangeData)
                            if (lastDate != null) {
                                val daysSince = ChronoUnit.DAYS.between(lastDate, changeDate)
                                if (daysSince > m.changeFrequencyDays) {
                                    overdueTotalCount++
                                }
                            }
                            lastDate = changeDate
                        } catch (_: Exception) {
                            // ignore
                        }
                    }
                }

                val meta = mutableMapOf<String, Any>()
                if (anyEarlyBird) meta["earned_early_bird"] = true
                if (overdueTotalCount >= 10) meta["overdue_log_count"] = true
                if (anyWelcomeBack) meta["welcome_back"] = true

                AchievementManager.recalculateAll(
                    showDialogEarned = false,
                    userMeta = meta,
                    context = appContext
                )

                d("NotificationActionReceiver", "Marked water changed for: ${marimoIds.joinToString()}")
            } catch (e: Exception) {
                d("NotificationActionReceiver", "Error handling Done action: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
