package com.tomatomaster.app.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerRepositoryTest {
    @Test
    fun usesExpectedDurationsAndAllowsOnlyOneSession() {
        assertEquals(25 * 60_000L, TimerType.WORK.durationMillis)
        assertEquals(5 * 60_000L, TimerType.SHORT_BREAK.durationMillis)
        assertEquals(15 * 60_000L, TimerType.LONG_BREAK.durationMillis)

        val fixture = Fixture()
        assertTrue(fixture.repository.start(TimerType.SHORT_BREAK))
        assertFalse(fixture.repository.start(TimerType.WORK))
        val started = fixture.repository.snapshot()
        assertEquals(TimerStatus.RUNNING, started.status)
        assertEquals(TimerType.SHORT_BREAK, started.type)
        assertEquals(5 * 60_000L, started.remainingAt(fixture.clock.now))
        assertFalse(fixture.repository.resume())
    }

    @Test
    fun pauseFreezesRemainingAndResumeUsesANewElapsedDeadline() {
        val fixture = Fixture()
        fixture.repository.start(TimerType.WORK)
        fixture.clock.now += 4 * 60_000L

        val paused = fixture.repository.pause()
        assertEquals(TimerStatus.PAUSED, paused.status)
        assertEquals(21 * 60_000L, paused.remainingMillis)
        assertNull(paused.deadlineElapsedMillis)

        fixture.clock.now += 90_000L
        assertEquals(21 * 60_000L, fixture.repository.snapshot().remainingAt(fixture.clock.now))
        assertTrue(fixture.repository.resume())
        val running = fixture.repository.snapshot()
        assertEquals(TimerStatus.RUNNING, running.status)
        assertEquals(fixture.clock.now + 21 * 60_000L, running.deadlineElapsedMillis)
        assertNull(running.remainingMillis)
    }

    @Test
    fun cancellationIsDurableAndDistinctFromNaturalExpiry() {
        val fixture = Fixture()
        fixture.repository.start(TimerType.WORK)
        fixture.clock.now += 1_000L

        val cancelled = fixture.repository.cancel()
        assertEquals(TimerStatus.IDLE, cancelled.status)
        assertEquals(CompletionReason.CANCELLED, cancelled.outcome?.reason)
        assertEquals(TimerType.WORK, cancelled.outcome?.type)
        assertFalse(
            fixture.repository.expire(
                requireNotNull(cancelled.outcome).sessionId,
                fixture.clock.now - 1L,
            ),
        )
    }

    @Test
    fun onlyMatchingAlarmCanExpireOnceAndDuplicateDeliveryIsIgnored() {
        val fixture = Fixture()
        fixture.repository.start(TimerType.SHORT_BREAK)
        val running = fixture.repository.snapshot()
        val sessionId = requireNotNull(running.sessionId)
        val deadline = requireNotNull(running.deadlineElapsedMillis)

        fixture.clock.now = deadline - 1L
        assertFalse(fixture.repository.expire(sessionId, deadline))
        fixture.clock.now = deadline
        assertFalse(fixture.repository.expire("another-session", deadline))
        assertFalse(fixture.repository.expire(sessionId, deadline - 1L))
        assertTrue(fixture.repository.expire(sessionId, deadline))
        assertFalse(fixture.repository.expire(sessionId, deadline))

        val finished = fixture.repository.snapshot()
        assertEquals(TimerStatus.IDLE, finished.status)
        assertEquals(CompletionReason.EXPIRED, finished.outcome?.reason)
        assertEquals(sessionId, finished.outcome?.sessionId)
    }

    @Test
    fun alertClaimOccursOnceForNaturalExpiryAndNeverForManualCancellation() {
        val fixture = Fixture()
        fixture.repository.start(TimerType.WORK)
        val running = fixture.repository.snapshot()
        fixture.clock.now = requireNotNull(running.deadlineElapsedMillis)
        assertEquals(CompletionReason.EXPIRED, fixture.repository.snapshot().outcome?.reason)
        assertEquals(TimerType.WORK, fixture.repository.claimPendingExpiredAlert()?.type)
        assertNull(fixture.repository.claimPendingExpiredAlert())
        assertTrue(fixture.newRepository().snapshot().outcome?.alertDelivered == true)

        val canceledFixture = Fixture()
        canceledFixture.repository.start(TimerType.SHORT_BREAK)
        canceledFixture.repository.cancel()
        assertNull(canceledFixture.repository.claimPendingExpiredAlert())
    }

    @Test
    fun pauseOrCancelAtDeadlineWinsAsNaturalExpiryRatherThanManualOutcome() {
        val pauseFixture = Fixture()
        pauseFixture.repository.start(TimerType.LONG_BREAK)
        val pauseDeadline = requireNotNull(pauseFixture.repository.snapshot().deadlineElapsedMillis)
        pauseFixture.clock.now = pauseDeadline
        assertEquals(CompletionReason.EXPIRED, pauseFixture.repository.pause().outcome?.reason)

        val cancelFixture = Fixture()
        cancelFixture.repository.start(TimerType.WORK)
        val cancelDeadline = requireNotNull(cancelFixture.repository.snapshot().deadlineElapsedMillis)
        cancelFixture.clock.now = cancelDeadline + 1L
        assertEquals(CompletionReason.EXPIRED, cancelFixture.repository.cancel().outcome?.reason)
    }

    @Test
    fun restoringAfterOrdinaryProcessDeathKeepsRunningAndPausedState() {
        val fixture = Fixture()
        fixture.repository.start(TimerType.WORK)
        fixture.clock.now += 2 * 60_000L

        val afterRunningRestart = fixture.newRepository().reconcile(bootCount = 7, exactAlarmAllowed = true)
        assertEquals(TimerStatus.RUNNING, afterRunningRestart.status)
        assertEquals(23 * 60_000L, afterRunningRestart.remainingAt(fixture.clock.now))

        fixture.repository = fixture.newRepository()
        val paused = fixture.repository.pause()
        fixture.clock.now += 10_000L
        val afterPausedRestart = fixture.newRepository().reconcile(7, exactAlarmAllowed = true)
        assertEquals(TimerStatus.PAUSED, afterPausedRestart.status)
        assertEquals(paused.remainingMillis, afterPausedRestart.remainingMillis)
    }

    @Test
    fun missingExactAlarmAccessPausesRecoverablyAndGrantDoesNotAutoResume() {
        val fixture = Fixture()
        fixture.repository.reconcile(7, exactAlarmAllowed = true)
        fixture.repository.start(TimerType.WORK)
        fixture.clock.now += 2 * 60_000L

        val revoked = fixture.repository.reconcile(7, exactAlarmAllowed = false)
        assertEquals(TimerStatus.PAUSED, revoked.status)
        assertEquals(23 * 60_000L, revoked.remainingMillis)
        assertNull(revoked.deadlineElapsedMillis)
        fixture.clock.now += 60_000L
        val granted = fixture.repository.reconcile(7, exactAlarmAllowed = true)
        assertEquals(TimerStatus.PAUSED, granted.status)
        assertEquals(23 * 60_000L, granted.remainingMillis)
        assertTrue(fixture.repository.resume())
        assertEquals(TimerStatus.RUNNING, fixture.repository.snapshot().status)
    }

    @Test
    fun wallClockJumpChangesAlarmConversionButNotMonotonicSessionRemaining() {
        val fixture = Fixture()
        fixture.repository.start(TimerType.SHORT_BREAK)
        val deadline = requireNotNull(fixture.repository.snapshot().deadlineElapsedMillis)
        val remainingBefore = fixture.repository.snapshot().remainingAt(fixture.clock.now)

        val triggerBeforeJump = AlarmClockTrigger.wallClockTimeForDeadline(
            wallClockNowMillis = 1_800_000_000_000L,
            elapsedNowMillis = fixture.clock.now,
            deadlineElapsedMillis = deadline,
        )
        val triggerAfterForwardJump = AlarmClockTrigger.wallClockTimeForDeadline(
            wallClockNowMillis = 1_800_003_600_000L,
            elapsedNowMillis = fixture.clock.now,
            deadlineElapsedMillis = deadline,
        )
        assertEquals(3_600_000L, triggerAfterForwardJump - triggerBeforeJump)
        assertEquals(remainingBefore, fixture.repository.snapshot().remainingAt(fixture.clock.now))
    }

    @Test
    fun rebootMarksAnActiveSessionInterruptedInsteadOfReusingElapsedDeadline() {
        val fixture = Fixture()
        fixture.repository.reconcile(7, exactAlarmAllowed = true)
        fixture.repository.start(TimerType.LONG_BREAK)

        val restarted = fixture.newRepository().reconcile(8, exactAlarmAllowed = true)
        assertEquals(TimerStatus.IDLE, restarted.status)
        assertEquals(CompletionReason.INTERRUPTED, restarted.outcome?.reason)
        assertEquals(TimerType.LONG_BREAK, restarted.outcome?.type)
        assertNotNull(restarted.bootCount)
        assertEquals(8, restarted.bootCount)
    }

    private class Fixture {
        val clock = FakeClock()
        private val store = MemoryStore()
        var repository = newRepository()

        fun newRepository() = TimerRepository(store, clock) { "session-${++nextId}" }

        private var nextId = 0
    }

    private class FakeClock(var now: Long = 1_000L) : TimerClock {
        override fun elapsedRealtime(): Long = now
    }

    private class MemoryStore : TimerStore {
        private var state = TimerSnapshot()
        override fun load(): TimerSnapshot = state
        override fun save(snapshot: TimerSnapshot) {
            state = snapshot
        }
    }
}
