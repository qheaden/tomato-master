package com.tomatomaster.app.timer

import java.util.UUID

enum class TimerType(val durationMillis: Long, val label: String) {
    WORK(25 * 60_000L, "Work"),
    SHORT_BREAK(5 * 60_000L, "Short Break"),
    LONG_BREAK(15 * 60_000L, "Long Break"),
}

enum class TimerStatus { IDLE, RUNNING, PAUSED }

enum class CompletionReason { EXPIRED, CANCELLED, INTERRUPTED }

data class TimerOutcome(
    val sessionId: String,
    val type: TimerType,
    val reason: CompletionReason,
    val finishedAtElapsedMillis: Long,
    val alertDelivered: Boolean = false,
)

data class TimerSnapshot(
    val sessionId: String? = null,
    val type: TimerType? = null,
    val status: TimerStatus = TimerStatus.IDLE,
    val deadlineElapsedMillis: Long? = null,
    val remainingMillis: Long? = null,
    val outcome: TimerOutcome? = null,
    val bootCount: Int? = null,
) {
    fun remainingAt(nowElapsedMillis: Long): Long = when (status) {
        TimerStatus.RUNNING -> ((deadlineElapsedMillis ?: nowElapsedMillis) - nowElapsedMillis)
            .coerceAtLeast(0L)
        TimerStatus.PAUSED -> (remainingMillis ?: 0L).coerceAtLeast(0L)
        TimerStatus.IDLE -> 0L
    }
}

interface TimerClock {
    fun elapsedRealtime(): Long
}

interface TimerStore {
    fun load(): TimerSnapshot
    fun save(snapshot: TimerSnapshot)
}

/**
 * Serializes all timer transitions and persists each transition before it is exposed to callers.
 * A deadline, rather than a decrementing counter, is the source of truth while running.
 */
class TimerRepository(
    private val store: TimerStore,
    private val clock: TimerClock,
    private val newSessionId: () -> String = { UUID.randomUUID().toString() },
) {
    private var state: TimerSnapshot = store.load()

    @Synchronized
    fun snapshot(): TimerSnapshot {
        reconcileExpiredSession()
        return state
    }

    @Synchronized
    fun start(type: TimerType): Boolean {
        reconcileExpiredSession()
        if (state.status != TimerStatus.IDLE) return false
        val now = clock.elapsedRealtime()
        state = TimerSnapshot(
            sessionId = newSessionId(),
            type = type,
            status = TimerStatus.RUNNING,
            deadlineElapsedMillis = now + type.durationMillis,
            outcome = null,
            bootCount = state.bootCount,
        )
        persist()
        return true
    }

    @Synchronized
    fun pause(): TimerSnapshot {
        reconcileExpiredSession()
        if (state.status != TimerStatus.RUNNING) return state
        val remaining = state.remainingAt(clock.elapsedRealtime())
        state = state.copy(
            status = TimerStatus.PAUSED,
            deadlineElapsedMillis = null,
            remainingMillis = remaining,
        )
        persist()
        return state
    }

    @Synchronized
    fun resume(): Boolean {
        if (state.status != TimerStatus.PAUSED) return false
        val now = clock.elapsedRealtime()
        val remaining = (state.remainingMillis ?: 0L).coerceAtLeast(0L)
        if (remaining == 0L) {
            finish(CompletionReason.EXPIRED, now)
            return false
        }
        state = state.copy(
            status = TimerStatus.RUNNING,
            deadlineElapsedMillis = now + remaining,
            remainingMillis = null,
        )
        persist()
        return true
    }

    @Synchronized
    fun cancel(): TimerSnapshot {
        reconcileExpiredSession()
        if (state.status == TimerStatus.IDLE) return state
        finish(CompletionReason.CANCELLED, clock.elapsedRealtime())
        return state
    }

    /**
     * Called by the explicit alarm receiver. It only expires the exact running schedule that
     * created the alarm, and only once the monotonic deadline has actually arrived.
     */
    @Synchronized
    fun expire(sessionId: String, expectedDeadlineElapsedMillis: Long): Boolean {
        if (
            state.status != TimerStatus.RUNNING ||
            state.sessionId != sessionId ||
            state.deadlineElapsedMillis != expectedDeadlineElapsedMillis ||
            clock.elapsedRealtime() < expectedDeadlineElapsedMillis
        ) {
            return false
        }
        finish(CompletionReason.EXPIRED, clock.elapsedRealtime())
        return true
    }

    @Synchronized
    fun claimPendingExpiredAlert(): TimerOutcome? {
        val outcome = state.outcome ?: return null
        if (outcome.reason != CompletionReason.EXPIRED || outcome.alertDelivered) return null
        state = state.copy(outcome = outcome.copy(alertDelivered = true))
        persist()
        return outcome
    }

    /**
     * Reconciles persisted state after launch/return from Settings. A reboot invalidates elapsed
     * deadlines; revoked exact-alarm access turns a live run into a recoverable paused session.
     */
    @Synchronized
    fun reconcile(bootCount: Int, exactAlarmAllowed: Boolean): TimerSnapshot {
        if (state.bootCount != null && state.bootCount != bootCount &&
            state.status != TimerStatus.IDLE
        ) {
            finish(CompletionReason.INTERRUPTED, clock.elapsedRealtime())
        } else {
            reconcileExpiredSession()
            if (state.status == TimerStatus.RUNNING && !exactAlarmAllowed) {
                val remaining = state.remainingAt(clock.elapsedRealtime())
                state = state.copy(
                    status = TimerStatus.PAUSED,
                    deadlineElapsedMillis = null,
                    remainingMillis = remaining,
                )
                persist()
            }
        }
        if (state.bootCount != bootCount) {
            state = state.copy(bootCount = bootCount)
            persist()
        }
        return state
    }

    private fun reconcileExpiredSession() {
        val deadline = state.deadlineElapsedMillis
        if (state.status == TimerStatus.RUNNING && deadline != null &&
            clock.elapsedRealtime() >= deadline
        ) {
            finish(CompletionReason.EXPIRED, clock.elapsedRealtime())
        }
    }

    private fun finish(reason: CompletionReason, finishedAt: Long) {
        val id = state.sessionId ?: return
        val type = state.type ?: return
        state = TimerSnapshot(
            outcome = TimerOutcome(id, type, reason, finishedAt),
            bootCount = state.bootCount,
        )
        persist()
    }

    private fun persist() {
        store.save(state)
    }
}
