package com.example.walktostopalarm

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var timeDisplay: TextView
    private lateinit var statusText: TextView
    private lateinit var setTimeButton: Button
    private lateinit var toggleAlarmButton: Button
    private lateinit var repeatGroup: RadioGroup

    private lateinit var prefs: SharedPreferences
    private lateinit var alarmManager: AlarmManager

    private var selectedHour = -1
    private var selectedMinute = -1
    private var isAlarmSet = false

    companion object {
        private const val PREFS_NAME = "AlarmPrefs"
        private const val KEY_ALARM_SET = "alarm_set"
        private const val KEY_ALARM_HOUR = "alarm_hour"
        private const val KEY_ALARM_MINUTE = "alarm_minute"
        private const val KEY_REPEAT_TYPE = "repeat_type"
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            Toast.makeText(this, "Permission granted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Permission needed for step counting", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize views
        timeDisplay = findViewById(R.id.timeDisplay)
        statusText = findViewById(R.id.statusText)
        setTimeButton = findViewById(R.id.setTimeButton)
        toggleAlarmButton = findViewById(R.id.toggleAlarmButton)
        repeatGroup = findViewById(R.id.repeatGroup)

        // Initialize preferences and alarm manager
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // Request permissions
        requestPermissions()

        // Load saved alarm data
        loadAlarmData()

        // Set button listeners
        setTimeButton.setOnClickListener { showTimePicker() }
        toggleAlarmButton.setOnClickListener { toggleAlarm() }

        // Update UI
        updateUI()
    }

    private fun requestPermissions() {
        // Request Activity Recognition permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION)
                != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }
        }

        // Request exact alarm permission for Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                AlertDialog.Builder(this)
                    .setTitle("Permission Required")
                    .setMessage("This app needs permission to set exact alarms. Please grant this permission in settings.")
                    .setPositiveButton("Open Settings") { _, _ ->
                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        startActivity(intent)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }

        // Request notification permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun showTimePicker() {
        val calendar = Calendar.getInstance()
        val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
        val currentMinute = calendar.get(Calendar.MINUTE)

        TimePickerDialog(
            this,
            { _, hourOfDay, minute ->
                selectedHour = hourOfDay
                selectedMinute = minute
                updateTimeDisplay()
            },
            if (selectedHour != -1) selectedHour else currentHour,
            if (selectedMinute != -1) selectedMinute else currentMinute,
            true
        ).show()
    }

    private fun updateTimeDisplay() {
        timeDisplay.text = if (selectedHour != -1 && selectedMinute != -1) {
            String.format(Locale.getDefault(), "%02d:%02d", selectedHour, selectedMinute)
        } else {
            "--:--"
        }
    }

    private fun toggleAlarm() {
        if (isAlarmSet) {
            cancelAlarm()
        } else {
            if (selectedHour == -1 || selectedMinute == -1) {
                Toast.makeText(this, "Please set a time first", Toast.LENGTH_SHORT).show()
                return
            }
            setAlarm()
        }
    }

    private fun setAlarm() {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, selectedHour)
            set(Calendar.MINUTE, selectedMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        // If time has passed today, schedule for tomorrow
        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }

        val intent = Intent(this, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                pendingIntent
            )

            // Save alarm data
            isAlarmSet = true
            val repeatType = getSelectedRepeatType()
            saveAlarmData(selectedHour, selectedMinute, repeatType)

            updateUI()
            Toast.makeText(this, "Alarm set successfully", Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(this, "Unable to set alarm. Please grant exact alarm permission.", Toast.LENGTH_LONG).show()
        }
    }

    private fun cancelAlarm() {
        val intent = Intent(this, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()

        // Clear alarm data
        isAlarmSet = false
        clearAlarmData()

        updateUI()
        Toast.makeText(this, "Alarm cancelled", Toast.LENGTH_SHORT).show()
    }

    private fun getSelectedRepeatType(): Int {
        return when (repeatGroup.checkedRadioButtonId) {
            R.id.repeatOnce -> 0
            R.id.repeatDaily -> 1
            R.id.repeatWeekdays -> 2
            R.id.repeatWeekends -> 3
            else -> 0
        }
    }

    private fun updateUI() {
        updateTimeDisplay()

        if (isAlarmSet) {
            toggleAlarmButton.text = "CANCEL ALARM"
            toggleAlarmButton.backgroundTintList = ContextCompat.getColorStateList(this, android.R.color.holo_red_dark)

            val repeatType = getRepeatTypeString()
            val statusMessage = "Alarm set for ${String.format(Locale.getDefault(), "%02d:%02d", selectedHour, selectedMinute)} - $repeatType"
            statusText.text = statusMessage
        } else {
            toggleAlarmButton.text = "SET ALARM"
            toggleAlarmButton.backgroundTintList = ContextCompat.getColorStateList(this, android.R.color.holo_green_dark)
            statusText.text = "No alarm set"
        }
    }

    private fun getRepeatTypeString(): String {
        val repeatType = prefs.getInt(KEY_REPEAT_TYPE, 0)
        return when (repeatType) {
            1 -> "Daily"
            2 -> "Weekdays"
            3 -> "Weekends"
            else -> "Once"
        }
    }

    private fun saveAlarmData(hour: Int, minute: Int, repeatType: Int) {
        prefs.edit().apply {
            putBoolean(KEY_ALARM_SET, true)
            putInt(KEY_ALARM_HOUR, hour)
            putInt(KEY_ALARM_MINUTE, minute)
            putInt(KEY_REPEAT_TYPE, repeatType)
            apply()
        }
    }

    private fun clearAlarmData() {
        prefs.edit().apply {
            putBoolean(KEY_ALARM_SET, false)
            apply()
        }
    }

    private fun loadAlarmData() {
        isAlarmSet = prefs.getBoolean(KEY_ALARM_SET, false)
        if (isAlarmSet) {
            selectedHour = prefs.getInt(KEY_ALARM_HOUR, -1)
            selectedMinute = prefs.getInt(KEY_ALARM_MINUTE, -1)
            val repeatType = prefs.getInt(KEY_REPEAT_TYPE, 0)

            // Set radio button
            when (repeatType) {
                1 -> repeatGroup.check(R.id.repeatDaily)
                2 -> repeatGroup.check(R.id.repeatWeekdays)
                3 -> repeatGroup.check(R.id.repeatWeekends)
                else -> repeatGroup.check(R.id.repeatOnce)
            }
        }
    }
}