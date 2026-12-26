package rpt.tool.marimocare.utils.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import rpt.com.base.log.d
import rpt.tool.marimocare.MainActivity
import rpt.tool.marimocare.MarimoCareApplication
import rpt.tool.marimocare.R
import rpt.tool.marimocare.utils.AlertDataUtils
import rpt.tool.marimocare.utils.managers.RepositoryManager
import java.time.LocalDate

class MarimoWidgetProvider : AppWidgetProvider() {

    companion object {
        fun requestUpdate(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, MarimoWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            if (appWidgetIds.isEmpty()) return

            val intent = Intent(context, MarimoWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, appWidgetIds)
            }
            context.sendBroadcast(intent)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        MarimoCareApplication.instance.applicationScope.launch(Dispatchers.IO) {
            try {
                val views = buildRemoteViews(appContext)
                appWidgetIds.forEach { appWidgetId ->
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            } catch (e: Exception) {
                d("MarimoWidgetProvider", "Error updating widget: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_marimo_counter)

        val launchIntent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widgetRoot, pendingIntent)

        val marimos = RepositoryManager.marimoRepository.getAllSync()
        val total = marimos.size

        var overdue = 0
        var dueToday = 0
        var dueSoon = 0

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val today = LocalDate.now()
            marimos.forEach { marimo ->
                when {
                    AlertDataUtils.getDaysOverdue(marimo, today) > 0L -> overdue++
                    AlertDataUtils.getDaysOverdue(marimo, today) == 0L -> dueToday++
                    AlertDataUtils.getDaysOverdue(marimo, today) == -1L -> dueSoon++
                }
            }
        }

        views.setTextViewText(R.id.widgetTotalCount, total.toString())

        val (pillBg, dropIcon, accentColor, statusText, subtitleText) = when {
            total == 0 -> WidgetState(
                pillBg = R.drawable.bg_widget_count_neutral,
                dropIcon = R.drawable.ic_water_drop_grey,
                accentColor = R.color.marimo_text_stats,
                statusText = context.getString(R.string.widget_status_empty),
                subtitleText = context.getString(R.string.add_marimo)
            )
            overdue > 0 -> WidgetState(
                pillBg = R.drawable.bg_widget_count_red,
                dropIcon = R.drawable.ic_water_drop_red,
                accentColor = R.color.marimo_red,
                statusText = context.getString(R.string.widget_status_overdue, overdue),
                subtitleText = when {
                    dueToday > 0 -> context.getString(R.string.widget_status_due_today, dueToday)
                    dueSoon > 0 -> context.getString(R.string.widget_status_due_soon, dueSoon)
                    else -> null
                }
            )
            dueToday > 0 -> WidgetState(
                pillBg = R.drawable.bg_widget_count_orange,
                dropIcon = R.drawable.ic_water_drop_orange,
                accentColor = R.color.marimo_text_orange,
                statusText = context.getString(R.string.widget_status_due_today, dueToday),
                subtitleText = if (dueSoon > 0) {
                    context.getString(R.string.widget_status_due_soon, dueSoon)
                } else {
                    null
                }
            )
            dueSoon > 0 -> WidgetState(
                pillBg = R.drawable.bg_widget_count_orange,
                dropIcon = R.drawable.ic_water_drop_orange,
                accentColor = R.color.marimo_text_orange,
                statusText = context.getString(R.string.widget_status_due_soon, dueSoon),
                subtitleText = null
            )
            else -> WidgetState(
                pillBg = R.drawable.bg_widget_count_green,
                dropIcon = R.drawable.ic_water_drop_green,
                accentColor = R.color.marimo_text_primary,
                statusText = context.getString(R.string.widget_status_all_good),
                subtitleText = null
            )
        }

        val resolvedColor = ContextCompat.getColor(context, accentColor)
        views.setInt(R.id.widgetCountPill, "setBackgroundResource", pillBg)
        views.setImageViewResource(R.id.widgetDropIcon, dropIcon)
        views.setTextColor(R.id.widgetTotalCount, resolvedColor)
        views.setTextViewText(R.id.widgetStatus, statusText)
        views.setTextColor(R.id.widgetStatus, resolvedColor)
        views.setContentDescription(
            R.id.widgetRoot,
            context.getString(R.string.widget_accessibility_description, total, statusText)
        )

        if (subtitleText != null) {
            views.setViewVisibility(R.id.widgetSubtitle, View.VISIBLE)
            views.setTextViewText(R.id.widgetSubtitle, subtitleText)
        } else {
            views.setViewVisibility(R.id.widgetSubtitle, View.GONE)
        }

        return views
    }

    private data class WidgetState(
        val pillBg: Int,
        val dropIcon: Int,
        val accentColor: Int,
        val statusText: String,
        val subtitleText: String?
    )
}
