package rpt.tool.marimocare.utils

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import rpt.tool.marimocare.R
import rpt.tool.marimocare.utils.data.appmodels.Marimo
import rpt.tool.marimocare.utils.managers.RepositoryManager
import rpt.tool.marimocare.utils.managers.SharedPreferencesManager
import rpt.tool.marimocare.utils.widget.MarimoWidgetProvider
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

object AlertDataUtils {

    const val RECOVERY_FIRST_DAYS = 21L
    const val RECOVERY_SECOND_DAYS = 60L
    const val RECOVERY_FINAL_DAYS = 120L

    data class RecoveryEvaluation(
        val marimos: List<Marimo>,
        val stage: Int,
        val updatedState: String
    )

    @RequiresApi(Build.VERSION_CODES.O)
    private fun parse(date: String): LocalDate {
        return try {
            LocalDate.parse(date, DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        } catch (_: Exception) {
            LocalDate.now()
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun calculateNextChange(marimo: Marimo): LocalDate {
        val dateString = if (marimo.lastChanged.isNullOrBlank()) {
            LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        } else {
            marimo.lastChanged!!
        }
        val lastChangeDate = parse(dateString)
        return lastChangeDate.plusDays(marimo.changeFrequencyDays.toLong())
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun getDaysOverdue(marimo: Marimo, today: LocalDate = LocalDate.now()): Long {
        val next = calculateNextChange(marimo)
        return ChronoUnit.DAYS.between(next, today)
    }

    fun getRecoveryStage(daysOverdue: Long): Int = when {
        daysOverdue >= RECOVERY_FINAL_DAYS -> 3
        daysOverdue >= RECOVERY_SECOND_DAYS -> 2
        daysOverdue >= RECOVERY_FIRST_DAYS -> 1
        else -> 0
    }

    private fun parseRecoveryState(raw: String): MutableMap<String, Int> {
        val map = mutableMapOf<String, Int>()
        if (raw.isBlank()) return map
        raw.split(",").forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 3) {
                val stage = parts[2].toIntOrNull() ?: return@forEach
                map["${parts[0]}:${parts[1]}"] = stage
            }
        }
        return map
    }

    private fun serializeRecoveryState(map: Map<String, Int>): String {
        return map.entries.joinToString(",") { "${it.key}:${it.value}" }
    }

    /**
     * Evaluates overdue marimos for spaced gentle recovery reminders (21, 60, and 120 days).
     * State is keyed by `code:nextChangeDate` so logging a water change resets that marimo
     * automatically, and stale entries for watered or deleted marimos are pruned.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    fun evaluateRecoveryNotification(
        overdueMarimos: List<Marimo>,
        today: LocalDate = LocalDate.now()
    ): RecoveryEvaluation? {
        val previousState = parseRecoveryState(SharedPreferencesManager.recoveryNotificationState)
        val updatedState = mutableMapOf<String, Int>()
        val toNotify = mutableListOf<Marimo>()
        var highestStageToSend = 0

        overdueMarimos.forEach { marimo ->
            val next = calculateNextChange(marimo)
            val daysOverdue = ChronoUnit.DAYS.between(next, today)
            val targetStage = getRecoveryStage(daysOverdue)
            if (targetStage == 0) return@forEach

            val key = "${marimo.code}:$next"
            val sentStage = previousState[key] ?: 0
            if (targetStage > sentStage) {
                toNotify.add(marimo)
                if (targetStage > highestStageToSend) {
                    highestStageToSend = targetStage
                }
                updatedState[key] = targetStage
            } else {
                updatedState[key] = sentStage
            }
        }

        val serialized = serializeRecoveryState(updatedState)
        if (toNotify.isEmpty()) {
            if (serialized != SharedPreferencesManager.recoveryNotificationState) {
                SharedPreferencesManager.recoveryNotificationState = serialized
            }
            return null
        }

        return RecoveryEvaluation(
            marimos = toNotify,
            stage = highestStageToSend,
            updatedState = serialized
        )
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun getMarimosLate(): List<Marimo> {
        return RepositoryManager.marimoRepository.getAllSync()
            .filter {
                val next = calculateNextChange(it)
                next.isBefore(LocalDate.now())
            }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun getMarimosDueSoon(days: Int): List<Marimo> {
        return RepositoryManager.marimoRepository.getAllSync()
            .filter {
                val next = calculateNextChange(it)
                val diff = ChronoUnit.DAYS.between(LocalDate.now(),
                    next)
                diff in 1..days
            }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun getMarimosToNotifyToday(): List<Marimo> {
        return RepositoryManager.marimoRepository.getAllSync()
            .filter {
                val next = calculateNextChange(it)
                next.isEqual(LocalDate.now())
            }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun recalc(context: Context) {
        val marimosLate = getMarimosLate()
        val marimosToday = getMarimosToNotifyToday()
        val marimosSoon = getMarimosDueSoon(1)

        val combinedSoon = marimosToday + marimosSoon

        val overdueNames = marimosLate.joinToString(", ") { it.name }
        val soonNames = combinedSoon.joinToString(", ") { it.name }

        SharedPreferencesManager.alertOverdueCounter = marimosLate.size

        SharedPreferencesManager.alertOverdue =
            if (marimosLate.isNotEmpty())
                context.getString(R.string.overdue_marimo, overdueNames)
            else ""

        SharedPreferencesManager.alertSoon =
            if (combinedSoon.isNotEmpty())
                if(combinedSoon.size == 1)
                    context.getString(R.string.soon_marimo_one, soonNames)
                else context.getString(R.string.soon_marimo, soonNames)
            else ""

        MarimoWidgetProvider.requestUpdate(context)
    }
}