package com.tomatomaster.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.tomatomaster.app.timer.TimerCoordinator
import com.tomatomaster.app.timer.TimerSnapshot
import com.tomatomaster.app.timer.TimerType

private val Tomato = Color(0xFFE45A46)
private val Canvas = Color(0xFF171615)
private val Muted = Color(0xFFAAA39B)

class MainActivity : ComponentActivity() {
    private lateinit var coordinator: TimerCoordinator
    private val tickerHandler = Handler(Looper.getMainLooper())
    private val timerTicker = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            update(coordinator.refresh())
            tickerHandler.postDelayed(this, 1_000L)
        }
    }
    private var snapshot by mutableStateOf(TimerSnapshot())
    private var nowElapsedMillis by mutableLongStateOf(0L)
    private var exactAlarmAllowed by mutableStateOf(false)
    private var showExactAlarmDialog by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        coordinator = TimerCoordinator(this)
        refreshState(reconcile = true)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Tomato,
                background = Canvas,
                surface = Color(0xFF242220),
                onPrimary = Color.White,
                onBackground = Color(0xFFF6F1EB),
                onSurface = Color(0xFFF6F1EB),
            )) {
                TimerScreen(
                    snapshot = snapshot,
                    nowElapsedMillis = nowElapsedMillis,
                    exactAlarmAllowed = exactAlarmAllowed,
                    onStart = ::startTimer,
                    onPause = { update(coordinator.pause()) },
                    onResume = ::resumeTimer,
                    onCancel = { update(coordinator.cancel()) },
                    onOpenExactAlarmSettings = ::openExactAlarmSettings,
                )
                if (showExactAlarmDialog) {
                    AlertDialog(
                        onDismissRequest = { showExactAlarmDialog = false },
                        title = { Text("Allow exact alarms") },
                        text = {
                            Text(
                                "Tomato Master needs exact-alarm access to wake your device " +
                                    "near the end of a timer, including during Doze. Your timer " +
                                    "has not started or resumed.",
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showExactAlarmDialog = false
                                openExactAlarmSettings()
                            }) { Text("Open Settings") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showExactAlarmDialog = false }) {
                                Text("Not now")
                            }
                        },
                    )
                }

            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::coordinator.isInitialized) {
            refreshState(reconcile = true)
            tickerHandler.removeCallbacks(timerTicker)
            tickerHandler.postDelayed(timerTicker, 1_000L)
        }
    }

    override fun onPause() {
        tickerHandler.removeCallbacks(timerTicker)
        super.onPause()
    }

    private fun refreshState(reconcile: Boolean) {
        if (!::coordinator.isInitialized) return
        exactAlarmAllowed = coordinator.canScheduleExactAlarms()
        update(if (reconcile) coordinator.reconcile() else coordinator.refresh())
    }

    private fun update(next: TimerSnapshot) {
        snapshot = next
        nowElapsedMillis = SystemClock.elapsedRealtime()
    }

    private fun startTimer(type: TimerType) {
        exactAlarmAllowed = coordinator.canScheduleExactAlarms()
        when (coordinator.start(type)) {
            TimerCoordinator.StartResult.STARTED -> update(coordinator.snapshot())
            TimerCoordinator.StartResult.NEEDS_EXACT_ALARM -> showExactAlarmDialog = true
            TimerCoordinator.StartResult.ALREADY_ACTIVE -> update(coordinator.snapshot())
        }
    }

    private fun resumeTimer() {
        exactAlarmAllowed = coordinator.canScheduleExactAlarms()
        when (coordinator.resume()) {
            TimerCoordinator.StartResult.STARTED -> update(coordinator.snapshot())
            TimerCoordinator.StartResult.NEEDS_EXACT_ALARM -> showExactAlarmDialog = true
            TimerCoordinator.StartResult.ALREADY_ACTIVE -> update(coordinator.snapshot())
        }
    }

    private fun openExactAlarmSettings() {
        startActivity(
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(Uri.parse("package:$packageName")),
        )
    }
}

