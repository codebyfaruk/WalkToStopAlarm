package com.example.walktostopalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class AlarmRingingActivity : AppCompatActivity() {

    private lateinit var stepCountText: TextView
    private lateinit var progressText: TextView
    private lateinit var motivationText: TextView
    private lateinit var progressBar: ProgressBar

    private var currentSteps = 0

    companion object {
        private const val TARGET_STEPS = 100
    }

    private val stepUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == "STEP_UPDATE") {
                currentSteps = intent.getIntExtra("steps", 0)
                updateStepDisplay()

                // Check if target reached
                if (currentSteps >= TARGET_STEPS) {
                    stopAlarm()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_alarm_ringing)

        // Initialize views
        stepCountText = findViewById(R.id.stepCountText)
        progressText = findViewById(R.id.progressText)
        motivationText = findViewById(R.id.motivationText)
        progressBar = findViewById(R.id.progressBar)

        // Make sure the screen turns on and shows over lock screen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        // Register broadcast receiver for step updates
        val filter = IntentFilter("STEP_UPDATE")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stepUpdateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(stepUpdateReceiver, filter)
        }

        // Initialize display
        updateStepDisplay()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(stepUpdateReceiver)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Disable back button - user must walk to stop alarm
        // Intentionally not calling super to prevent back navigation
    }

    private fun updateStepDisplay() {
        stepCountText.text = currentSteps.toString()
        progressBar.progress = currentSteps

        // Update motivational text based on progress
        motivationText.text = when {
            currentSteps == 0 -> "Start walking!"
            currentSteps < 25 -> "Keep going! 🚶"
            currentSteps < 50 -> "You're doing great! 💪"
            currentSteps < 75 -> "Almost halfway there!"
            currentSteps < 100 -> "Almost done! Keep walking! 🎯"
            else -> "Target reached! 🎉"
        }
    }

    private fun stopAlarm() {
        // Stop the alarm service
        val serviceIntent = Intent(this, AlarmService::class.java)
        stopService(serviceIntent)

        // Close this activity
        finish()
    }
}