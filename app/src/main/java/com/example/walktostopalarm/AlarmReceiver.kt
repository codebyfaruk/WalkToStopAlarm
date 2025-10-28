package com.example.walktostopalarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.*

class AlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val PREFS_NAME = "AlarmPrefs"
        private const val KEY_REPEAT_TYPE = "repeat_type"
        private const val KEY_ALARM_HOUR = "alarm_hour"
        private const val KEY_ALARM_MINUTE = "alarm_minute"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val repeatType = prefs.getInt(KEY_REPEAT_TYPE, 0)

        // Check if alarm should ring based on repeat settings
        if (shouldRingAlarm(repeatType)) {
            // Start the alarm ringing activity
            val alarmIntent = Intent(context, AlarmRingingActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            context.startActivity(alarmIntent)

            // Start the alarm service for sound and step counting
            val serviceIntent = Intent(context, AlarmService::class.java)
            context.startForegroundService(serviceIntent)
        }

        // Reschedule alarm if it's repeating
        if (repeatType != 0) { // 0 = Once
            rescheduleAlarm(context, prefs)
        }
    }

    private fun shouldRingAlarm(repeatType: Int): Boolean {
        if (repeatType == 0 || repeatType == 1) {
            // Once or Daily - always ring
            return true
        }

        val calendar = Calendar.getInstance()
        val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)

        return when (repeatType) {
            2 -> dayOfWeek in Calendar.MONDAY..Calendar.FRIDAY // Weekdays
            3 -> dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY // Weekends
            else -> true
        }
    }

    private fun rescheduleAlarm(context: Context, prefs: android.content.SharedPreferences) {
        val hour = prefs.getInt(KEY_ALARM_HOUR, -1)
        val minute = prefs.getInt(KEY_ALARM_MINUTE, -1)

        if (hour == -1 || minute == -1) return

        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, 1) // Schedule for next day
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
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
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }
}