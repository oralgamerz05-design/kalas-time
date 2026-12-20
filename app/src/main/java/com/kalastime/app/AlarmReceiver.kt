package com.kalastime.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val label = intent.getStringExtra(TimerService.EXTRA_TASK_NAME) ?: "Scheduled Reminder for Kala"
        val svc = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_TRIGGER_ALARM
            putExtra(TimerService.EXTRA_TASK_NAME, label)
        }
        context.startForegroundService(svc)
    }
}
