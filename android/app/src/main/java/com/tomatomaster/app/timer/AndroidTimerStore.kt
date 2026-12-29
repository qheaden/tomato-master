package com.tomatomaster.app.timer

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

class SharedPreferencesTimerStore(context: Context) : TimerStore {
    private val preferences: SharedPreferences =
        context.getSharedPreferences("pomodoro_timer", Context.MODE_PRIVATE)

    override fun load(): TimerSnapshot = synchronized(preferences) {
        val raw = preferences.getString(KEY_STATE, null) ?: return@synchronized TimerSnapshot()
        runCatching { decode(JSONObject(raw)) }.getOrElse { TimerSnapshot() }
    }

    override fun save(snapshot: TimerSnapshot) {
        val value = encode(snapshot).toString()
        check(preferences.edit().putString(KEY_STATE, value).commit()) {
            "Could not persist timer state"
        }
    }

    private fun encode(snapshot: TimerSnapshot) = JSONObject().apply {
        put("sessionId", snapshot.sessionId)
        put("type", snapshot.type?.name)
        put("status", snapshot.status.name)
        put("deadlineElapsedMillis", snapshot.deadlineElapsedMillis)
        put("remainingMillis", snapshot.remainingMillis)
        put("bootCount", snapshot.bootCount)
        snapshot.outcome?.let { outcome ->
            put("outcome", JSONObject().apply {
                put("sessionId", outcome.sessionId)
                put("type", outcome.type.name)
                put("reason", outcome.reason.name)
                put("finishedAtElapsedMillis", outcome.finishedAtElapsedMillis)
                put("alertDelivered", outcome.alertDelivered)
            })
        }
    }

    private fun decode(json: JSONObject): TimerSnapshot {
        val outcomeJson = json.optJSONObject("outcome")
        val outcome = outcomeJson?.let {
            TimerOutcome(
                sessionId = it.getString("sessionId"),
                type = TimerType.valueOf(it.getString("type")),
                reason = CompletionReason.valueOf(it.getString("reason")),
                finishedAtElapsedMillis = it.getLong("finishedAtElapsedMillis"),
                alertDelivered = it.optBoolean("alertDelivered", false),
            )
        }
        return TimerSnapshot(
            sessionId = json.optString("sessionId").takeIf(String::isNotEmpty),
            type = json.optString("type").takeIf(String::isNotEmpty)?.let(TimerType::valueOf),
            status = json.optString("status", TimerStatus.IDLE.name)
                .let(TimerStatus::valueOf),
            deadlineElapsedMillis = json.nullableLong("deadlineElapsedMillis"),
            remainingMillis = json.nullableLong("remainingMillis"),
            outcome = outcome,
            bootCount = json.nullableLong("bootCount")?.toInt(),
        )
    }

    private fun JSONObject.nullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else getLong(key)

    private companion object {
        const val KEY_STATE = "state"
    }
}

class AndroidTimerClock : TimerClock {
    override fun elapsedRealtime(): Long = android.os.SystemClock.elapsedRealtime()
}
