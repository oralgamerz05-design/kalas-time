package com.kalastime.app

import android.Manifest
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvGreetingSub: TextView
    private lateinit var tvGreeting: TextView
    private lateinit var tvClock: TextView
    private lateinit var tvTimerStatus: TextView
    private lateinit var tvTimerDigits: TextView
    private lateinit var tvTaskName: TextView
    private lateinit var timerRingView: LinearLayout
    private lateinit var btnToggleTimer: Button
    private lateinit var ringingBanner: LinearLayout
    private lateinit var tvRingingMsg: TextView
    private lateinit var btnStartNextFromRing: Button
    private lateinit var queueListContainer: LinearLayout
    private lateinit var presetListContainer: LinearLayout
    private lateinit var tvAlarmInfo: TextView
    private lateinit var btnCancelAlarm: Button
    private lateinit var tvCustomSound: TextView

    private lateinit var quickButtons: List<Pair<Button, Int>>

    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            updateHeaderClock()
            clockHandler.postDelayed(this, 15000L)
        }
    }

    private val timerUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshTimerUI()
            renderQueue()
        }
    }

    private val pickAudioLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}

            val (fileName, fileSize) = queryFileMeta(uri)
            val maxBytes = 100L * 1024L * 1024L
            if (fileSize > maxBytes) {
                Toast.makeText(this, "Please choose an audio file under 100 MB", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            TimerPrefs.saveCustomSound(this, uri.toString(), fileName)
            refreshSoundUI()
            Toast.makeText(this, "Saved custom sound: $fileName", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        requestNotificationPermissionIfNeeded()
        bindViews()
        setupListeners()
        renderPresets()
        renderQueue()
        refreshAlarmUI()
        refreshSoundUI()
        refreshTimerUI()
        updateHeaderClock()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(TimerService.BROADCAST_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(timerUpdateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(timerUpdateReceiver, filter)
        }
        clockHandler.post(clockRunnable)
        refreshTimerUI()
        renderQueue()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(timerUpdateReceiver)
        } catch (_: Exception) {}
        clockHandler.removeCallbacks(clockRunnable)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    101
                )
            }
        }
    }

    private fun bindViews() {
        tvGreetingSub = findViewById(R.id.tvGreetingSub)
        tvGreeting = findViewById(R.id.tvGreeting)
        tvClock = findViewById(R.id.tvClock)
        tvTimerStatus = findViewById(R.id.tvTimerStatus)
        tvTimerDigits = findViewById(R.id.tvTimerDigits)
        tvTaskName = findViewById(R.id.tvTaskName)
        timerRingView = findViewById(R.id.timerRingView)
        btnToggleTimer = findViewById(R.id.btnToggleTimer)
        ringingBanner = findViewById(R.id.ringingBanner)
        tvRingingMsg = findViewById(R.id.tvRingingMsg)
        btnStartNextFromRing = findViewById(R.id.btnStartNextFromRing)
        queueListContainer = findViewById(R.id.queueListContainer)
        presetListContainer = findViewById(R.id.presetListContainer)
        tvAlarmInfo = findViewById(R.id.tvAlarmInfo)
        btnCancelAlarm = findViewById(R.id.btnCancelAlarm)
        tvCustomSound = findViewById(R.id.tvCustomSound)

        quickButtons = listOf(
            Pair(findViewById(R.id.btnQuick10), 10),
            Pair(findViewById(R.id.btnQuick20), 20),
            Pair(findViewById(R.id.btnQuick30), 30),
            Pair(findViewById(R.id.btnQuick60), 60),
            Pair(findViewById(R.id.btnQuick120), 120)
        )
    }

    private fun setupListeners() {
        for ((btn, mins) in quickButtons) {
            btn.setOnClickListener {
                val label = if (mins >= 60) "${mins / 60} Hour Timer" else "$mins Min Timer"
                sendServiceCommand(TimerService.ACTION_START, mins, label)
                Toast.makeText(this, "Started $label", Toast.LENGTH_SHORT).show()
            }
        }

        btnToggleTimer.setOnClickListener {
            sendServiceCommand(TimerService.ACTION_TOGGLE)
        }

        findViewById<Button>(R.id.btnSubFive).setOnClickListener {
            sendServiceCommand(TimerService.ACTION_SUB_5)
            Toast.makeText(this, "Backward 5 min", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnAddFive).setOnClickListener {
            sendServiceCommand(TimerService.ACTION_ADD_5)
            Toast.makeText(this, "Forward 5 min", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnReset).setOnClickListener {
            sendServiceCommand(TimerService.ACTION_RESET)
            Toast.makeText(this, "Timer reset", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnStopRinging).setOnClickListener {
            sendServiceCommand(TimerService.ACTION_STOP_ALL)
        }

        btnStartNextFromRing.setOnClickListener {
            sendServiceCommand(TimerService.ACTION_START_NEXT)
        }

        findViewById<Button>(R.id.btnAddQueueTask).setOnClickListener {
            showAddQueueDialog()
        }

        findViewById<Button>(R.id.btnSetAlarm).setOnClickListener {
            showAlarmPicker()
        }

        btnCancelAlarm.setOnClickListener {
            cancelScheduledAlarm()
        }

        findViewById<Button>(R.id.btnPickSound).setOnClickListener {
            pickAudioLauncher.launch(arrayOf("audio/*"))
        }

        findViewById<Button>(R.id.btnTestSound).setOnClickListener {
            sendServiceCommand(TimerService.ACTION_TEST_SOUND)
        }

        findViewById<Button>(R.id.btnResetSound).setOnClickListener {
            TimerPrefs.clearCustomSound(this)
            refreshSoundUI()
            Toast.makeText(this, "Using phone default alarm sound", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sendServiceCommand(action: String, mins: Int? = null, taskName: String? = null) {
        val intent = Intent(this, TimerService::class.java).apply {
            this.action = action
            if (mins != null) putExtra(TimerService.EXTRA_MINUTES, mins)
            if (taskName != null) putExtra(TimerService.EXTRA_TASK_NAME, taskName)
        }
        startService(intent)
    }

    private fun updateHeaderClock() {
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val (sub, greet) = when {
            hour < 12 -> Pair("FRESH MORNING", "Good Morning, Kala")
            hour < 17 -> Pair("CALM AFTERNOON", "Good Afternoon, Kala")
            else -> Pair("PEACEFUL EVENING", "Good Evening, Kala")
        }
        tvGreetingSub.text = sub
        tvGreeting.text = greet
        tvClock.text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
    }

    private fun refreshTimerUI() {
        val formatted = TimerPrefs.formatSeconds(TimerService.remainingSeconds)
        tvTimerDigits.text = formatted
        tvTimerDigits.textSize = if (formatted.length > 5) 32f else 40f
        tvTaskName.text = TimerService.currentTaskName

        if (TimerService.isRinging) {
            ringingBanner.visibility = View.VISIBLE
            tvRingingMsg.text = TimerService.ringingMessage
            val queue = TimerPrefs.getQueue(this)
            if (queue.isNotEmpty()) {
                btnStartNextFromRing.visibility = View.VISIBLE
                btnStartNextFromRing.text = "Next: ${queue[0].name}"
            } else {
                btnStartNextFromRing.visibility = View.GONE
            }
        } else {
            ringingBanner.visibility = View.GONE
        }

        if (TimerService.isRunning) {
            tvTimerStatus.text = "Running in Notification Bar"
            timerRingView.setBackgroundResource(R.drawable.bg_ring_running)
            btnToggleTimer.text = "Pause"
            btnToggleTimer.setBackgroundResource(R.drawable.bg_btn_sage)
        } else {
            tvTimerStatus.text = if (TimerService.remainingSeconds < TimerService.totalSeconds) {
                "Paused"
            } else {
                "Ready — Tap a time or Start"
            }
            timerRingView.setBackgroundResource(R.drawable.bg_ring)
            btnToggleTimer.text = if (TimerService.remainingSeconds < TimerService.totalSeconds && TimerService.remainingSeconds > 0) "Resume" else "Start"
            btnToggleTimer.setBackgroundResource(R.drawable.bg_btn_primary)
        }

        for ((btn, mins) in quickButtons) {
            val active = TimerService.totalSeconds == mins * 60L
            btn.setBackgroundResource(if (active) R.drawable.bg_pill_active else R.drawable.bg_pill)
            btn.setTextColor(ContextCompat.getColor(this, if (active) R.color.primary_dark else R.color.text_main))
        }
    }

    private fun renderQueue() {
        queueListContainer.removeAllViews()
        val queue = TimerPrefs.getQueue(this)
        if (queue.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No upcoming tasks yet. Tap + Add Next above."
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                textSize = 14f
                setPadding(8, 12, 8, 12)
            }
            queueListContainer.addView(empty)
            return
        }

        queue.forEachIndexed { index, task ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 10, 8, 10)
            }

            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = "${index + 1}. ${task.name} (${task.mins} min)"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_main))
                textSize = 15f
            }

            val startBtn = Button(this).apply {
                text = "Start"
                textSize = 12f
                isAllCaps = false
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.white))
                setBackgroundResource(R.drawable.bg_btn_primary)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36))
                lp.marginEnd = dp(6)
                layoutParams = lp
                setOnClickListener {
                    val q = TimerPrefs.getQueue(this@MainActivity)
                    if (index < q.size) {
                        val picked = q.removeAt(index)
                        TimerPrefs.saveQueue(this@MainActivity, q)
                        renderQueue()
                        sendServiceCommand(TimerService.ACTION_START, picked.mins, picked.name)
                    }
                }
            }

            val delBtn = Button(this).apply {
                text = "X"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.danger))
                setBackgroundResource(R.drawable.bg_btn_soft)
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(36))
                setOnClickListener {
                    val q = TimerPrefs.getQueue(this@MainActivity)
                    if (index < q.size) {
                        q.removeAt(index)
                        TimerPrefs.saveQueue(this@MainActivity, q)
                        renderQueue()
                    }
                }
            }

            row.addView(tv)
            row.addView(startBtn)
            row.addView(delBtn)
            queueListContainer.addView(row)
        }
    }

    private fun renderPresets() {
        presetListContainer.removeAllViews()
        val presets = listOf(
            QueueTask("Cooking / Stove", 15),
            QueueTask("Tea / Milk", 5),
            QueueTask("Pooja / Calm", 15),
            QueueTask("House Chores", 25),
            QueueTask("Take a Rest", 10),
            QueueTask("Evening Walk", 20)
        )

        for (p in presets) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = dp(8)
                layoutParams = lp
            }

            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = "${p.name}  •  ${p.mins} min"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_main))
                textSize = 15f
            }

            val btnStart = Button(this).apply {
                text = "Start"
                textSize = 13f
                isAllCaps = false
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.white))
                setBackgroundResource(R.drawable.bg_btn_primary)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(38))
                lp.marginEnd = dp(6)
                layoutParams = lp
                setOnClickListener {
                    sendServiceCommand(TimerService.ACTION_START, p.mins, p.name)
                    Toast.makeText(this@MainActivity, "Started ${p.name}", Toast.LENGTH_SHORT).show()
                }
            }

            val btnQueue = Button(this).apply {
                text = "+ Next"
                textSize = 12f
                isAllCaps = false
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_main))
                setBackgroundResource(R.drawable.bg_btn_soft)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(38))
                setOnClickListener {
                    val q = TimerPrefs.getQueue(this@MainActivity)
                    q.add(p)
                    TimerPrefs.saveQueue(this@MainActivity, q)
                    renderQueue()
                    Toast.makeText(this@MainActivity, "Added ${p.name} to Up Next", Toast.LENGTH_SHORT).show()
                }
            }

            card.addView(tv)
            card.addView(btnStart)
            card.addView(btnQueue)
            presetListContainer.addView(card)
        }
    }

    private fun showAddQueueDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val etName = EditText(this).apply { hint = "Task name (e.g., Pressure Cooker)" }
        val etMins = EditText(this).apply {
            hint = "Minutes (e.g., 15)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        layout.addView(etName)
        layout.addView(etMins)

        AlertDialog.Builder(this)
            .setTitle("Add to Up Next")
            .setView(layout)
            .setPositiveButton("Add") { _, _ ->
                val name = etName.text.toString().trim().ifEmpty { "Custom Task" }
                val mins = etMins.text.toString().toIntOrNull()?.coerceIn(1, 300) ?: 15
                val q = TimerPrefs.getQueue(this)
                q.add(QueueTask(name, mins))
                TimerPrefs.saveQueue(this, q)
                renderQueue()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAlarmPicker() {
        val now = Calendar.getInstance()
        TimePickerDialog(this, { _, hourOfDay, minute ->
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hourOfDay)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                if (before(Calendar.getInstance())) {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(cal.time)
            scheduleAlarm(cal.timeInMillis, timeStr, "Reminder for Kala ($timeStr)")
        }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), false).show()
    }

    private fun scheduleAlarm(triggerAtMillis: Long, timeStr: String, label: String) {
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, AlarmReceiver::class.java).apply {
            putExtra(TimerService.EXTRA_TASK_NAME, label)
        }
        val pi = PendingIntent.getBroadcast(
            this, 501, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
        TimerPrefs.saveAlarmInfo(this, true, timeStr, label)
        refreshAlarmUI()
        Toast.makeText(this, "Alarm set for $timeStr", Toast.LENGTH_SHORT).show()
    }

    private fun cancelScheduledAlarm() {
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, AlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            this, 501, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(pi)
        TimerPrefs.saveAlarmInfo(this, false, "", "")
        refreshAlarmUI()
        Toast.makeText(this, "Alarm turned off", Toast.LENGTH_SHORT).show()
    }

    private fun refreshAlarmUI() {
        if (TimerPrefs.isAlarmEnabled(this)) {
            tvAlarmInfo.text = "Scheduled for ${TimerPrefs.getAlarmTimeText(this)} — ${TimerPrefs.getAlarmLabel(this)}"
            btnCancelAlarm.visibility = View.VISIBLE
        } else {
            tvAlarmInfo.text = "No alarm scheduled yet."
            btnCancelAlarm.visibility = View.GONE
        }
    }

    private fun refreshSoundUI() {
        tvCustomSound.text = "Selected: ${TimerPrefs.getCustomSoundName(this)}"
    }

    private fun queryFileMeta(uri: Uri): Pair<String, Long> {
        var name = "Custom Audio"
        var size = 0L
        var cursor: Cursor? = null
        try {
            cursor = contentResolver.query(uri, null, null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        } catch (_: Exception) {
        } finally {
            cursor?.close()
        }
        return Pair(name, size)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
