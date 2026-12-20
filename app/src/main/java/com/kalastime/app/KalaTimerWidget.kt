package com.kalastime.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class KalaTimerWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun refreshAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, KalaTimerWidget::class.java))
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun startTimerPendingIntent(context: Context, mins: Int, reqCode: Int): PendingIntent {
            val label = if (mins >= 60) "${mins / 60} Hour Timer" else "$mins Min Timer"
            val intent = Intent(context, TimerService::class.java).apply {
                action = TimerService.ACTION_START
                putExtra(TimerService.EXTRA_MINUTES, mins)
                putExtra(TimerService.EXTRA_TASK_NAME, label)
            }
            return PendingIntent.getForegroundService(
                context, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun actionPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, TimerService::class.java).apply { this.action = action }
            return PendingIntent.getForegroundService(
                context, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_kala_timer)

            val timeText = TimerPrefs.formatSeconds(TimerService.remainingSeconds)
            views.setTextViewText(R.id.widgetCountdown, timeText)
            views.setTextViewText(
                R.id.widgetTaskName,
                if (TimerService.isRinging) "Time's Up! Tap Stop" else TimerService.currentTaskName
            )
            views.setTextViewText(
                R.id.wBtnToggle,
                when {
                    TimerService.isRinging -> "Stop"
                    TimerService.isRunning -> "Pause"
                    else -> "Start"
                }
            )

            // Open app when tapping the title or countdown
            val openAppIntent = Intent(context, MainActivity::class.java)
            val openAppPi = PendingIntent.getActivity(
                context, 100, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetCountdown, openAppPi)
            views.setOnClickPendingIntent(R.id.widgetTaskName, openAppPi)

            // Quick duration buttons
            views.setOnClickPendingIntent(R.id.wBtn10m, startTimerPendingIntent(context, 10, 201))
            views.setOnClickPendingIntent(R.id.wBtn20m, startTimerPendingIntent(context, 20, 202))
            views.setOnClickPendingIntent(R.id.wBtn30m, startTimerPendingIntent(context, 30, 203))
            views.setOnClickPendingIntent(R.id.wBtn1h, startTimerPendingIntent(context, 60, 204))
            views.setOnClickPendingIntent(R.id.wBtn2h, startTimerPendingIntent(context, 120, 205))

            // Controls
            views.setOnClickPendingIntent(R.id.wBtnSub5, actionPendingIntent(context, TimerService.ACTION_SUB_5, 206))
            views.setOnClickPendingIntent(R.id.wBtnToggle, actionPendingIntent(context, TimerService.ACTION_TOGGLE, 207))
            views.setOnClickPendingIntent(R.id.wBtnAdd5, actionPendingIntent(context, TimerService.ACTION_ADD_5, 208))
            views.setOnClickPendingIntent(R.id.wBtnStop, actionPendingIntent(context, TimerService.ACTION_STOP_ALL, 209))

            manager.updateAppWidget(widgetId, views)
        }
    }
}
