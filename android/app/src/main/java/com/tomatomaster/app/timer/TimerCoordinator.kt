package com.tomatomaster.app.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import com.tomatomaster.app.MainActivity

class TimerCoordinator(context: Context) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)
    private val repository = TimerRepository(
        SharedPreferencesTimerStore(appContext),
        AndroidTimerClock(),
    )
    private var lastObservedState = repository.snapshot()

    enum class StartResult { STARTED, NEEDS_EXACT_ALARM, ALREADY_ACTIVE }

    fun canScheduleExactAlarms(): Boolean =
        alarmManager.canScheduleExactAlarms()

    fun snapshot(): TimerSnapshot = repository.snapshot()

    fun refresh(): TimerSnapshot {
        val after = repository.snapshot()
        if (lastObservedState != after) {
            synchronizeAlarm(after)
            lastObservedState = after
        }
        return after
    }

    fun reconcile(): TimerSnapshot {
        val state = repository.reconcile(
            currentBootCount(),
            canScheduleExactAlarms(),
        )
        synchronizeAlarm(state)
        lastObservedState = state
        return state
    }

    fun start(type: TimerType): StartResult {
        if (!canScheduleExactAlarms()) return StartResult.NEEDS_EXACT_ALARM
        if (!repository.start(type)) return StartResult.ALREADY_ACTIVE
        lastObservedState = repository.snapshot()
        synchronizeAlarm(lastObservedState)
        return StartResult.STARTED
    }

    fun pause(): TimerSnapshot {
        val state = repository.pause()
        synchronizeAlarm(state)
        lastObservedState = state
        return state
    }

    fun resume(): StartResult {
        if (!canScheduleExactAlarms()) {
            val state = repository.reconcile(currentBootCount(), exactAlarmAllowed = false)
            synchronizeAlarm(state)
            lastObservedState = state
            return StartResult.NEEDS_EXACT_ALARM
        }
        if (!repository.resume()) {
            synchronizeAlarm(repository.snapshot())
            return StartResult.ALREADY_ACTIVE
        }
        val state = repository.snapshot()
        synchronizeAlarm(state)
        lastObservedState = state
        return StartResult.STARTED
    }

    fun cancel(): TimerSnapshot {
        val state = repository.cancel()
        synchronizeAlarm(state)
        lastObservedState = state
        return state
    }

    fun onAlarm(sessionId: String, deadlineElapsedMillis: Long): Boolean {
        val completed = repository.expire(sessionId, deadlineElapsedMillis)
        lastObservedState = repository.snapshot()
        synchronizeAlarm(lastObservedState)
        return completed
    }

    fun claimExpiredAlert(): TimerOutcome? = repository.claimPendingExpiredAlert()

    private fun synchronizeAlarm(state: TimerSnapshot) {
        val knownSession = state.sessionId ?: state.outcome?.sessionId
        if (knownSession != null) cancelAlarm(knownSession)
        if (state.status != TimerStatus.RUNNING) return

        if (!canScheduleExactAlarms()) {
            val paused = repository.reconcile(currentBootCount(), exactAlarmAllowed = false)
            lastObservedState = paused
            synchronizeAlarm(paused)
            return
        }
        val sessionId = requireNotNull(state.sessionId)
        val deadline = requireNotNull(state.deadlineElapsedMillis)
        val triggerAtWallClock = AlarmClockTrigger.wallClockTimeForDeadline(
            wallClockNowMillis = System.currentTimeMillis(),
            elapsedNowMillis = SystemClock.elapsedRealtime(),
            deadlineElapsedMillis = deadline,
        )
        val alarmIntent = alarmIntent(sessionId, deadline)
        val showIntent = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAtWallClock, showIntent),
                PendingIntent.getBroadcast(
                    appContext,
                    0,
                    alarmIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        } catch (_: SecurityException) {
            // Access may be revoked between the capability check and this system call.
            val paused = repository.reconcile(currentBootCount(), exactAlarmAllowed = false)
            cancelAlarm(sessionId)
            lastObservedState = paused
        }
    }

    private fun cancelAlarm(sessionId: String) {
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            0,
            alarmIntent(sessionId, 0L),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun alarmIntent(sessionId: String, deadlineElapsedMillis: Long) =
        Intent(appContext, TimerAlarmReceiver::class.java).apply {
            action = ACTION_TIMER_ALARM
            data = Uri.parse("tomatomaster://timer/$sessionId")
            putExtra(EXTRA_SESSION_ID, sessionId)
            putExtra(EXTRA_DEADLINE, deadlineElapsedMillis)
        }

    private fun currentBootCount(): Int =
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0)

    companion object {
        const val ACTION_TIMER_ALARM = "com.phaseshiftsoftware.tomatomaster.action.TIMER_ALARM"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_DEADLINE = "deadline_elapsed_millis"
    }
}

object AlarmClockTrigger {
    fun wallClockTimeForDeadline(
        wallClockNowMillis: Long,
        elapsedNowMillis: Long,
        deadlineElapsedMillis: Long,
    ): Long = wallClockNowMillis + (deadlineElapsedMillis - elapsedNowMillis).coerceAtLeast(0L)
}

