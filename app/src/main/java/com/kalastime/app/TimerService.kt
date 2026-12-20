package com.kalastime.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.CountDownTimer
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat

class TimerService : Service() {

    companion object {
        const val CHANNEL_TIMER = "kala_timer_channel"
        const val CHANNEL_ALARM = "kala_alarm_channel"
        const val NOTIF_ID_TIMER = 1001
        const val NOTIF_ID_ALARM = 1002

        const val ACTION_START = "com.kalastime.ACTION_START"
        const val ACTION_TOGGLE = "com.kalastime.ACTION_TOGGLE"
        const val ACTION_ADD_5 = "com.kalastime.ACTION_ADD_5"
        const val ACTION_SUB_5 = "com.kalastime.ACTION_SUB_5"
        const val ACTION_RESET = "com.kalastime.ACTION_RESET"
        const val ACTION_STOP_ALL = "com.kalastime.ACTION_STOP_ALL"
        const val ACTION_TRIGGER_ALARM = "com.kalastime.ACTION_TRIGGER_ALARM"
        const val ACTION_START_NEXT = "com.kalastime.ACTION_START_NEXT"
        const val ACTION_TEST_SOUND = "com.kalastime.ACTION_TEST_SOUND"

        const val EXTRA_MINUTES = "extra_minutes"
        const val EXTRA_TASK_NAME = "extra_task_name"
        const val BROADCAST_UPDATE = "com.kalastime.TIMER_UPDATE"

        @Volatile var currentTaskName: String = "Quick Timer"
        @Volatile var totalSeconds: Long = 600L
        @Volatile var remainingSeconds: Long = 600L
        @Volatile var isRunning: Boolean = false
        @Volatile var isRinging: Boolean = false
        @Volatile var ringingMessage: String = "Time's Up, Kala!"
    }

    private var countDownTimer: CountDownTimer? = null
    private var mediaPlayer: MediaPlayer? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                stopAlarmAudio()
                val mins = intent.getIntExtra(EXTRA_MINUTES, 10).coerceAtLeast(1)
                val name = intent.getStringExtra(EXTRA_TASK_NAME) ?: "$mins Min Timer"
                currentTaskName = name
                totalSeconds = mins * 60L
                remainingSeconds = totalSeconds
                startCountdown()
            }
            ACTION_TOGGLE -> {
                if (isRinging) {
                    stopAlarmAudio()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    broadcastAndRefreshWidget()
                } else if (isRunning) {
                    pauseCountdown()
                } else {
                    if (remainingSeconds <= 0L) remainingSeconds = totalSeconds
                    startCountdown()
                }
            }
            ACTION_ADD_5 -> {
                totalSeconds += 300L
                remainingSeconds += 300L
                if (isRunning) startCountdown() else {
                    startForeground(NOTIF_ID_TIMER, buildTimerNotification())
                    broadcastAndRefreshWidget()
                }
            }
            ACTION_SUB_5 -> {
                val next = (remainingSeconds - 300L).coerceAtLeast(60L)
                val diff = remainingSeconds - next
                remainingSeconds = next
                if (!isRunning) {
                    totalSeconds = (totalSeconds - diff).coerceAtLeast(60L)
                }
                if (isRunning) startCountdown() else {
                    startForeground(NOTIF_ID_TIMER, buildTimerNotification())
                    broadcastAndRefreshWidget()
                }
            }
            ACTION_RESET -> {
                stopAlarmAudio()
                countDownTimer?.cancel()
                isRunning = false
                remainingSeconds = totalSeconds
                stopForeground(STOP_FOREGROUND_REMOVE)
                broadcastAndRefreshWidget()
            }
            ACTION_STOP_ALL -> {
                startForeground(NOTIF_ID_TIMER, buildTimerNotification())
                stopAlarmAudio()
                countDownTimer?.cancel()
                isRunning = false
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIF_ID_ALARM)
                stopForeground(STOP_FOREGROUND_REMOVE)
                broadcastAndRefreshWidget()
                stopSelf()
            }
            ACTION_TRIGGER_ALARM -> {
                val label = intent.getStringExtra(EXTRA_TASK_NAME) ?: "Scheduled Reminder for Kala"
                triggerRinging(label)
            }
            ACTION_START_NEXT -> {
                stopAlarmAudio()
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIF_ID_ALARM)
                val queue = TimerPrefs.getQueue(this)
                if (queue.isNotEmpty()) {
                    val next = queue.removeAt(0)
                    TimerPrefs.saveQueue(this, queue)
                    currentTaskName = next.name
                    totalSeconds = next.mins * 60L
                    remainingSeconds = totalSeconds
                    startCountdown()
                } else {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    broadcastAndRefreshWidget()
                }
            }
            ACTION_TEST_SOUND -> {
                if (mediaPlayer != null && mediaPlayer?.isPlaying == true) {
                    stopAlarmAudio()
                } else {
                    playSelectedAudio(loop = false)
                }
            }
        }
        return START_STICKY
    }

    private fun startCountdown() {
        countDownTimer?.cancel()
        isRunning = true
        isRinging = false
        startForeground(NOTIF_ID_TIMER, buildTimerNotification())
        broadcastAndRefreshWidget()

        countDownTimer = object : CountDownTimer(remainingSeconds * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingSeconds = (millisUntilFinished + 999L) / 1000L
                updateRunningNotification()
                broadcastAndRefreshWidget()
            }

            override fun onFinish() {
                remainingSeconds = 0L
                isRunning = false
                triggerRinging("Time's Up: $currentTaskName")
            }
        }.start()
    }

    private fun pauseCountdown() {
        countDownTimer?.cancel()
        isRunning = false
        updateRunningNotification()
        broadcastAndRefreshWidget()
    }

    private fun triggerRinging(message: String) {
        isRinging = true
        ringingMessage = message
        playSelectedAudio(loop = true)
        vibratePhone()
        startForeground(NOTIF_ID_TIMER, buildRingingNotification(message))
        broadcastAndRefreshWidget()
    }

    private fun playSelectedAudio(loop: Boolean) {
        stopAlarmAudio()
        try {
            val customUriStr = TimerPrefs.getCustomSoundUri(this)
            val uri: Uri = if (!customUriStr.isNullOrEmpty()) {
                Uri.parse(customUriStr)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }

            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(applicationContext, uri)
                isLooping = loop
                prepare()
                start()
            }
        } catch (_: Exception) {
            // Fallback to default alarm tone if custom URI cannot be read
            try {
                val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(applicationContext, fallback)
                    isLooping = loop
                    prepare()
                    start()
                }
            } catch (_: Exception) {}
        }
    }

    private fun stopAlarmAudio() {
        isRinging = false
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
    }

    private fun vibratePhone() {
        try {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            vibrator.vibrate(VibrationEffect.createOneShot(900L, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val timerChannel = NotificationChannel(
            CHANNEL_TIMER,
            "Active Timer",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows Kala's live countdown timer in the notification bar"
            setShowBadge(false)
        }
        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM,
            "Timer & Alarm Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts Kala when a timer or alarm finishes"
            enableVibration(true)
        }
        nm.createNotificationChannel(timerChannel)
        nm.createNotificationChannel(alarmChannel)
    }

    private fun servicePendingIntent(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, TimerService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this, reqCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildTimerNotification(): Notification {
        val timeStr = TimerPrefs.formatSeconds(remainingSeconds)
        val status = if (isRunning) "Running" else "Paused"
        val toggleLabel = if (isRunning) "Pause" else "Resume"

        return NotificationCompat.Builder(this, CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$currentTaskName • $timeStr")
            .setContentText("Kala's Time ($status)")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppPendingIntent())
            .addAction(0, toggleLabel, servicePendingIntent(ACTION_TOGGLE, 11))
            .addAction(0, "+5m", servicePendingIntent(ACTION_ADD_5, 12))
            .addAction(0, "Stop", servicePendingIntent(ACTION_STOP_ALL, 13))
            .build()
    }

    private fun buildRingingNotification(message: String): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Kala's Time — Ringing!")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openAppPendingIntent())
            .addAction(0, "Stop Alarm", servicePendingIntent(ACTION_STOP_ALL, 21))

        val queue = TimerPrefs.getQueue(this)
        if (queue.isNotEmpty()) {
            builder.addAction(0, "Start Next: ${queue[0].name}", servicePendingIntent(ACTION_START_NEXT, 22))
        }
        return builder.build()
    }

    private fun updateRunningNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (isRinging) {
            nm.notify(NOTIF_ID_TIMER, buildRingingNotification(ringingMessage))
        } else if (isRunning || remainingSeconds < totalSeconds) {
            nm.notify(NOTIF_ID_TIMER, buildTimerNotification())
        }
    }

    private fun broadcastAndRefreshWidget() {
        val intent = Intent(BROADCAST_UPDATE).setPackage(packageName)
        sendBroadcast(intent)
        KalaTimerWidget.refreshAllWidgets(this)
    }

    override fun onDestroy() {
        countDownTimer?.cancel()
        stopAlarmAudio()
        super.onDestroy()
    }
}
