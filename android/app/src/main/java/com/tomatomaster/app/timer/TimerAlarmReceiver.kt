package com.tomatomaster.app.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TimerCoordinator.ACTION_TIMER_ALARM) return
        val sessionId = intent.getStringExtra(TimerCoordinator.EXTRA_SESSION_ID) ?: return
        if (!intent.hasExtra(TimerCoordinator.EXTRA_DEADLINE)) return
        val deadline = intent.getLongExtra(TimerCoordinator.EXTRA_DEADLINE, Long.MIN_VALUE)
        val accepted = TimerCoordinator(context).onAlarm(sessionId, deadline)
        // The deadline may have been reconciled by another app process (or won a
        // pause/cancel race). Claim only a persisted natural-expiry outcome.
        TimerCoordinator(context).claimExpiredAlert()?.let { TimerAlerts(context).deliver(it) }
        Log.i(
            TAG,
            "Timer alarm accepted=$accepted session=$sessionId deadlineElapsed=$deadline",
        )
    }

    private companion object {
        const val TAG = "TomatoTimer"
    }
}

class ClockChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_TIME_CHANGED) {
            TimerCoordinator(context).reconcile()
        }
    }
}
