package com.kalastime.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class QueueTask(val name: String, val mins: Int)

object TimerPrefs {
    private const val PREFS = "kala_time_prefs"
    private const val KEY_SOUND_URI = "sound_uri"
    private const val KEY_SOUND_NAME = "sound_name"
    private const val KEY_QUEUE = "task_queue"
    private const val KEY_ALARM_TIME = "alarm_time_text"
    private const val KEY_ALARM_LABEL = "alarm_label"
    private const val KEY_ALARM_ENABLED = "alarm_enabled"

    fun saveCustomSound(context: Context, uriString: String, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SOUND_URI, uriString)
            .putString(KEY_SOUND_NAME, name)
            .apply()
    }

    fun clearCustomSound(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_SOUND_URI)
            .remove(KEY_SOUND_NAME)
            .apply()
    }

    fun getCustomSoundUri(context: Context): String? {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SOUND_URI, null)
    }

    fun getCustomSoundName(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SOUND_NAME, "Phone Default Alarm Sound") ?: "Phone Default Alarm Sound"
    }

    fun getQueue(context: Context): MutableList<QueueTask> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_QUEUE, null)
        val list = mutableListOf<QueueTask>()
        if (raw == null) {
            list.add(QueueTask("Tea / Milk", 5))
            list.add(QueueTask("Take a Rest", 10))
            saveQueue(context, list)
            return list
        }
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(QueueTask(obj.getString("name"), obj.getInt("mins")))
            }
        } catch (_: Exception) {}
        return list
    }

    fun saveQueue(context: Context, list: List<QueueTask>) {
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("name", item.name)
            obj.put("mins", item.mins)
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_QUEUE, arr.toString())
            .apply()
    }

    fun saveAlarmInfo(context: Context, enabled: Boolean, timeText: String, label: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ALARM_ENABLED, enabled)
            .putString(KEY_ALARM_TIME, timeText)
            .putString(KEY_ALARM_LABEL, label)
            .apply()
    }

    fun isAlarmEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ALARM_ENABLED, false)
    }

    fun getAlarmTimeText(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ALARM_TIME, "") ?: ""
    }

    fun getAlarmLabel(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ALARM_LABEL, "Reminder for Kala") ?: "Reminder for Kala"
    }

    fun formatSeconds(sec: Long): String {
        val safe = if (sec < 0L) 0L else sec
        val h = safe / 3600
        val m = (safe % 3600) / 60
        val s = safe % 60
        return if (h > 0) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%02d:%02d", m, s)
        }
    }
}
