package com.example.walktostopalarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

class AlarmService : Service(), SensorEventListener {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var sensorManager: SensorManager? = null
    private var stepSensor: Sensor? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var stepCount = 0
    private var initialStepCount = -1
    private var volumeJob: Job? = null

    companion object {
        private const val TARGET_STEPS = 100
        private const val CHANNEL_ID = "AlarmChannel"
    }

    override fun onCreate() {
        super.onCreate()

        // Create notification channel
        createNotificationChannel()

        // Start as foreground service
        startForeground(1, createNotification())

        // Acquire wake lock to keep CPU running
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AlarmApp::WakeLock")
        wakeLock?.acquire(10 * 60 * 1000L) // 10 minutes max

        // Initialize step sensor
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        stepSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        stepSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }

        // Initialize and start alarm sound
        startAlarmSound()

        // Start vibration
        vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
        vibrator?.let {
            val pattern = longArrayOf(0, 500, 500) // Vibrate 500ms, pause 500ms, repeat
            it.vibrate(pattern, 0)
        }
    }

    private fun startAlarmSound() {
        try {
            mediaPlayer = MediaPlayer.create(this, R.raw.alarm_sound)
            mediaPlayer?.apply {
                isLooping = true
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )

                // Start at low volume
                setVolume(0.1f, 0.1f)
                start()

                // Gradually increase volume
                graduallyIncreaseVolume()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun graduallyIncreaseVolume() {
        volumeJob?.cancel() // Cancel previous job if any

        volumeJob = CoroutineScope(Dispatchers.Main).launch {
            var volume = 0.1f
            while (volume < 1.0f && mediaPlayer != null && mediaPlayer!!.isPlaying) {
                mediaPlayer?.setVolume(volume, volume)
                volume += 0.05f // Increase by 5% each step
                delay(1000)     // Every 1 second
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alarm Notifications",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alarm is ringing"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val notificationIntent = Intent(this, AlarmRingingActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Alarm Ringing")
            .setContentText("Walk $TARGET_STEPS steps to stop")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_STEP_COUNTER) {
            val totalSteps = event.values[0].toInt()

            if (initialStepCount == -1) {
                initialStepCount = totalSteps
            }

            stepCount = totalSteps - initialStepCount

            // Broadcast step count update
            val intent = Intent("STEP_UPDATE").apply {
                putExtra("steps", stepCount)
            }
            sendBroadcast(intent)

            // Update notification
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Alarm Ringing")
                .setContentText("Steps: $stepCount / $TARGET_STEPS")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            notificationManager.notify(1, notification)

            // Stop alarm when target reached
            if (stepCount >= TARGET_STEPS) {
                stopSelf()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not needed
    }

    override fun onDestroy() {
        super.onDestroy()

        // Cancel gradual volume coroutine
        volumeJob?.cancel()

        // Stop media player
        mediaPlayer?.apply {
            if (isPlaying) stop()
            release()
        }
        mediaPlayer = null

        // Stop vibration
        vibrator?.cancel()

        // Unregister sensor listener
        sensorManager?.unregisterListener(this)

        // Release wake lock
        wakeLock?.let { if (it.isHeld) it.release() }
    }
}
