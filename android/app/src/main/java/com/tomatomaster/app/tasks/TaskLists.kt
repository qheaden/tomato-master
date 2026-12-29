package com.tomatomaster.app.tasks

import android.content.Context

enum class TaskListKind(val storageKey: String, val label: String) {
    TASKS("tasks", "Tasks"),
    SIDE_QUESTS("side-quests", "Side Quests"),
}

data class TaskItem(
    val id: Long,
    val text: String,
    val completed: Boolean = false,
)

data class TaskListState(
    val items: List<TaskItem> = emptyList(),
    val activeId: Long? = null,
    val nextId: Long = 1,
) {
    val activeItem: TaskItem? get() = items.firstOrNull { it.id == activeId }
}

interface TaskListStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

private class PreferencesTaskListStore(context: Context) : TaskListStore {
    private val prefs = context.getSharedPreferences("task_lists", Context.MODE_PRIVATE)
    override fun get(key: String) = prefs.getString(key, null)
    override fun put(key: String, value: String) { prefs.edit().putString(key, value).apply() }
}

class TaskListsRepository(private val store: TaskListStore) {
    constructor(context: Context) : this(PreferencesTaskListStore(context))
    private val states = TaskListKind.entries.associateWith { load(it) }.toMutableMap()

    @Synchronized fun state(kind: TaskListKind) = states.getValue(kind)

    @Synchronized fun add(kind: TaskListKind, text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isBlank() || trimmed.length > 200) return false
        val old = state(kind)
        val item = TaskItem(old.nextId, trimmed)
        save(kind, old.copy(
            items = old.items + item,
            activeId = old.activeId ?: item.id,
            nextId = old.nextId + 1,
        ))
        return true
    }

    @Synchronized fun activate(kind: TaskListKind, id: Long): Boolean {
        val old = state(kind)
        val item = old.items.firstOrNull { it.id == id && !it.completed } ?: return false
        save(kind, old.copy(activeId = item.id))
        return true
    }

    @Synchronized fun complete(kind: TaskListKind, id: Long): Boolean {
        val old = state(kind)
        if (old.items.none { it.id == id }) return false
        val items = old.items.map { if (it.id == id) it.copy(completed = true) else it }
        val active = if (old.activeId == id) items.firstOrNull { !it.completed }?.id else old.activeId
        save(kind, old.copy(items = items, activeId = active))
        return true
    }

    @Synchronized fun delete(kind: TaskListKind, id: Long): Boolean {
        val old = state(kind)
        if (old.items.none { it.id == id }) return false
        val items = old.items.filterNot { it.id == id }
        val active = if (old.activeId == id) items.firstOrNull { !it.completed }?.id else old.activeId
        save(kind, old.copy(items = items, activeId = active))
        return true
    }

    @Synchronized fun moveBefore(kind: TaskListKind, id: Long, beforeId: Long): Boolean {
        val old = state(kind)
        if (id == beforeId || old.items.none { it.id == id } || old.items.none { it.id == beforeId }) return false
        val moved = old.items.first { it.id == id }
        val remaining = old.items.filterNot { it.id == id }
        val at = remaining.indexOfFirst { it.id == beforeId }
        save(kind, old.copy(items = remaining.toMutableList().apply { add(at, moved) }))
        return true
    }

    @Synchronized fun moveToEnd(kind: TaskListKind, id: Long): Boolean {
        val old = state(kind)
        val moved = old.items.firstOrNull { it.id == id } ?: return false
        if (old.items.lastOrNull()?.id == id) return false
        save(kind, old.copy(items = old.items.filterNot { it.id == id } + moved))
        return true
    }

    private fun save(kind: TaskListKind, state: TaskListState) {
        states[kind] = state
        val encoded = state.items.joinToString(";") {
            "${it.id},${if (it.completed) 1 else 0},${java.util.Base64.getEncoder().encodeToString(it.text.toByteArray(Charsets.UTF_8))}"
        }
        store.put(kind.storageKey, "${state.nextId}|${state.activeId ?: "-"}|$encoded")
    }

    private fun load(kind: TaskListKind): TaskListState = try {
        val fields = (store.get(kind.storageKey) ?: return TaskListState()).split("|", limit = 3)
        val active = fields[1].takeUnless { it == "-" }?.toLong()
        val items = fields.getOrElse(2) { "" }.split(";").filter { it.isNotEmpty() }.map { encoded ->
            val item = encoded.split(",", limit = 3)
            TaskItem(item[0].toLong(), String(java.util.Base64.getDecoder().decode(item[2]), Charsets.UTF_8), item[1] == "1")
        }
        TaskListState(items, active, fields[0].toLong())
    } catch (_: Exception) {
        TaskListState()
    }
}
