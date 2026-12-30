package com.tomatomaster.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.tomatomaster.app.timer.TimerCoordinator
import com.tomatomaster.app.timer.TimerSnapshot
import com.tomatomaster.app.timer.TimerType
import com.tomatomaster.app.timer.TimerAlerts
import com.tomatomaster.app.tasks.TaskListsRepository
import com.tomatomaster.app.tasks.TaskListKind
import com.tomatomaster.app.tasks.TaskListState
import com.tomatomaster.app.timer.CompletionReason

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF07865),
    onPrimary = Color(0xFF211E1B),
    background = Color(0xFF171615),
    onBackground = Color(0xFFF6F1EB),
    surface = Color(0xFF242220),
    onSurface = Color(0xFFF6F1EB),
    onSurfaceVariant = Color(0xFFAAA39B),
    surfaceContainerLow = Color(0xFF1D1C1A),
    surfaceContainer = Color(0xFF171615),
    surfaceContainerHigh = Color(0xFF302E2B),
    outlineVariant = Color(0xFF524A45),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB33E2D),
    onPrimary = Color.White,
    background = Color(0xFFFFFAF5),
    onBackground = Color(0xFF211E1B),
    surface = Color.White,
    onSurface = Color(0xFF211E1B),
    onSurfaceVariant = Color(0xFF655A52),
    surfaceContainerLow = Color(0xFFF8F2ED),
    surfaceContainer = Color(0xFFF3EBE4),
    surfaceContainerHigh = Color(0xFFEDE4DC),
    outlineVariant = Color(0xFFD6C7BC),
)

class MainActivity : ComponentActivity() {
    private lateinit var coordinator: TimerCoordinator
    private lateinit var taskLists: TaskListsRepository
    private lateinit var notes: NotePreferences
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
    private var notificationsEnabled by mutableStateOf(false)
    private val notificationPermissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            refreshNotificationPermission()
        }
    private var taskState by mutableStateOf(TaskListState())
    private var sideQuestState by mutableStateOf(TaskListState())
    private var savedNote by mutableStateOf<SavedNote?>(null)
    private var themeChoice by mutableStateOf(ThemeChoice.SYSTEM)
    private var noteBannerDismissed by mutableStateOf(false)
    private var pendingPromptTitle by mutableStateOf<String?>(null)
    private var pendingPromptSession by mutableStateOf<String?>(null)
    private var dismissedPromptSession by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        coordinator = TimerCoordinator(this)
        taskLists = TaskListsRepository(this)
        notes = NotePreferences(SharedPreferencesNoteStore(this))
        savedNote = notes.note()
        themeChoice = notes.theme()
        refreshTasks()
        refreshState(reconcile = true)
        setContent {
            val systemDark = isSystemInDarkTheme()
            val dark = when (themeChoice) {
                ThemeChoice.SYSTEM -> systemDark
                ThemeChoice.DARK -> true
                ThemeChoice.LIGHT -> false
            }
            val colors = if (dark) DarkColors else LightColors
            SideEffect { updateSystemBars(dark, colors.background) }
            MaterialTheme(colorScheme = colors) {
                TimerScreen(
                    modifier = androidx.compose.ui.Modifier.testTag(
                        if (dark) "observed-theme-dark" else "observed-theme-light",
                    ),
                    snapshot = snapshot,
                    nowElapsedMillis = nowElapsedMillis,
                    exactAlarmAllowed = exactAlarmAllowed,
                    onStart = ::startTimer,
                    onPause = { update(coordinator.pause()) },
                    onResume = ::resumeTimer,
                    onCancel = { update(coordinator.cancel()) },
                    onOpenExactAlarmSettings = ::openExactAlarmSettings,
                    onEnableNotifications = if (notificationsEnabled) null else ::enableNotifications,
                    tasks = taskState,
                    sideQuests = sideQuestState,
                    onTaskAdd = { kind, text -> if (taskLists.add(kind, text)) refreshTasks() },
                    onTaskActivate = { kind, id -> if (taskLists.activate(kind, id)) refreshTasks() },
                    onTaskComplete = { kind, id -> if (taskLists.complete(kind, id)) refreshTasks() },
                    onTaskDelete = { kind, id -> if (taskLists.delete(kind, id)) refreshTasks() },
                    onTaskMoveBefore = { kind, id, before -> if (taskLists.moveBefore(kind, id, before)) refreshTasks() },
                    onTaskMoveToEnd = { kind, id -> if (taskLists.moveToEnd(kind, id)) refreshTasks() },
                    savedNote = savedNote.takeUnless { noteBannerDismissed },
                    onDismissNoteBanner = { noteBannerDismissed = true },
                    themeChoice = themeChoice,
                    onThemeChoice = { themeChoice = it; notes.setTheme(it) },
                    pendingPromptTitle = pendingPromptTitle,
                    onSaveNote = { text -> resolveNote(text) },
                    onSkipNote = { resolveNote("") },
                    onDismissNotePrompt = { dismissedPromptSession = pendingPromptSession; pendingPromptTitle = null },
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

    @Suppress("DEPRECATION")
    private fun updateSystemBars(dark: Boolean, background: Color) {
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (dark) 0 else lightBars, lightBars)
        if (Build.VERSION.SDK_INT < 35) {
            window.statusBarColor = background.toArgb()
            window.navigationBarColor = background.toArgb()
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        refreshState(reconcile = true)
    }

    override fun onPause() {
        tickerHandler.removeCallbacks(timerTicker)
        super.onPause()
    }

    private fun refreshState(reconcile: Boolean) {
        if (!::coordinator.isInitialized) return
        refreshNotificationPermission()
        exactAlarmAllowed = coordinator.canScheduleExactAlarms()
        update(if (reconcile) coordinator.reconcile() else coordinator.refresh())
        deliverPendingExpiredAlert()
    }

    private fun update(next: TimerSnapshot) {
        snapshot = next
        nowElapsedMillis = SystemClock.elapsedRealtime()
        val outcome = next.outcome
        if (outcome != null && shouldRequestWorkNote(outcome.type, outcome.reason)) {
            notes.observeWorkOutcome(outcome.sessionId)
            showPendingNotePrompt()
        }
    }

    private fun refreshTasks() {
        taskState = taskLists.state(TaskListKind.TASKS)
        sideQuestState = taskLists.state(TaskListKind.SIDE_QUESTS)
    }

    private fun startTimer(type: TimerType) {
        exactAlarmAllowed = coordinator.canScheduleExactAlarms()
        when (coordinator.start(type)) {
            TimerCoordinator.StartResult.STARTED -> update(coordinator.snapshot())
            TimerCoordinator.StartResult.NEEDS_EXACT_ALARM -> showExactAlarmDialog = true
            TimerCoordinator.StartResult.ALREADY_ACTIVE -> update(coordinator.snapshot())
        }
    }

    private fun refreshNotificationPermission() {
        notificationsEnabled = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    private fun enableNotifications() {
        refreshNotificationPermission()
        if (notificationsEnabled) return

        TimerAlerts(this).ensureChannel()
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val preferences = getPreferences(MODE_PRIVATE)
        val previouslyRequested = preferences.getBoolean(NOTIFICATION_PERMISSION_REQUESTED, false)
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED &&
            (!previouslyRequested || shouldShowRequestPermissionRationale(permission))
        ) {
            preferences.edit().putBoolean(NOTIFICATION_PERMISSION_REQUESTED, true).apply()
            notificationPermissionRequest.launch(permission)
        } else {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
            )
        }
    }

    private fun deliverPendingExpiredAlert() {
        coordinator.claimExpiredAlert()?.let { TimerAlerts(this).deliver(it) }
    }

    private fun showPendingNotePrompt() {
        val session = notes.pendingPrompt() ?: return
        if (dismissedPromptSession == session) return
        val outcome = snapshot.outcome?.takeIf { it.sessionId == session } ?: return
        pendingPromptSession = session
        pendingPromptTitle = if (outcome.reason == CompletionReason.CANCELLED) {
            "Work session canceled"
        } else {
            "Work session complete"
        }
    }

    private fun resolveNote(text: String) {
        savedNote = notes.saveNote(text, System.currentTimeMillis())
        pendingPromptSession?.let(notes::resolvePrompt)
        pendingPromptSession = null
        pendingPromptTitle = null
        dismissedPromptSession = null
        noteBannerDismissed = false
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

    private companion object {
        const val NOTIFICATION_PERMISSION_REQUESTED = "notification_permission_requested"
    }
}

