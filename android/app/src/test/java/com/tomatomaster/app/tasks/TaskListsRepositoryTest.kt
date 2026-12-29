package com.tomatomaster.app.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskListsRepositoryTest {
    @Test
    fun listsPersistSeparatelyAndRejectBlankOrOverlongInput() {
        val store = MemoryTaskStore()
        val repo = TaskListsRepository(store)
        assertFalse(repo.add(TaskListKind.TASKS, "   "))
        assertFalse(repo.add(TaskListKind.SIDE_QUESTS, "x".repeat(201)))
        assertTrue(repo.add(TaskListKind.TASKS, "  Write tests  "))
        assertTrue(repo.add(TaskListKind.SIDE_QUESTS, "Stretch"))
        val restored = TaskListsRepository(store)
        assertEquals(listOf("Write tests"), restored.state(TaskListKind.TASKS).items.map { it.text })
        assertEquals(listOf("Stretch"), restored.state(TaskListKind.SIDE_QUESTS).items.map { it.text })
        assertEquals(1L, restored.state(TaskListKind.TASKS).activeId)
        assertEquals(1L, restored.state(TaskListKind.SIDE_QUESTS).activeId)
    }

    @Test
    fun completionDeletionChooseFirstIncompleteInCurrentOrder() {
        val repo = TaskListsRepository(MemoryTaskStore())
        repo.add(TaskListKind.TASKS, "First")
        repo.add(TaskListKind.TASKS, "Second")
        repo.add(TaskListKind.TASKS, "Third")
        assertTrue(repo.complete(TaskListKind.TASKS, 1))
        assertEquals(2L, repo.state(TaskListKind.TASKS).activeId)
        assertTrue(repo.delete(TaskListKind.TASKS, 2))
        assertEquals(3L, repo.state(TaskListKind.TASKS).activeId)
        assertTrue(repo.complete(TaskListKind.TASKS, 3))
        assertNull(repo.state(TaskListKind.TASKS).activeId)
    }

    @Test
    fun completedItemsReorderButSelectionDoesNotChangeAndCrossListIdsAreRejected() {
        val repo = TaskListsRepository(MemoryTaskStore())
        repo.add(TaskListKind.TASKS, "A")
        repo.add(TaskListKind.TASKS, "B")
        repo.add(TaskListKind.TASKS, "C")
        repo.complete(TaskListKind.TASKS, 3)
        assertTrue(repo.activate(TaskListKind.TASKS, 2))
        assertTrue(repo.moveBefore(TaskListKind.TASKS, 3, 1))
        assertEquals(listOf("C", "A", "B"), repo.state(TaskListKind.TASKS).items.map { it.text })
        assertEquals(2L, repo.state(TaskListKind.TASKS).activeId)
        repo.add(TaskListKind.SIDE_QUESTS, "Other")
        assertFalse(repo.moveBefore(TaskListKind.TASKS, 1, 1_000))
        assertFalse(repo.moveToEnd(TaskListKind.TASKS, 1_000))
        assertTrue(repo.moveToEnd(TaskListKind.TASKS, 3))
        assertEquals(listOf("A", "B", "C"), repo.state(TaskListKind.TASKS).items.map { it.text })
        assertEquals(2L, repo.state(TaskListKind.TASKS).activeId)
    }

    private class MemoryTaskStore : TaskListStore {
        private val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String) { values[key] = value }
    }
}
