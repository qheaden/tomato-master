package com.tomatomaster.app

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.tomatomaster.app.tasks.TaskItem
import com.tomatomaster.app.tasks.TaskListKind
import com.tomatomaster.app.tasks.TaskListState
import com.tomatomaster.app.tasks.TaskListsRepository
import androidx.test.platform.app.InstrumentationRegistry
import com.tomatomaster.app.timer.TimerSnapshot
import com.tomatomaster.app.timer.TimerStatus
import com.tomatomaster.app.timer.TimerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TaskListsScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun typedNamesHaveReadableContrastInDarkMode() {
        lateinit var focusManager: FocusManager
        composeRule.setContent {
            focusManager = LocalFocusManager.current
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    TaskListsScreen(
                        TaskListState(), TaskListState(), true,
                        onAdd = { _, _ -> },
                        onActivate = { _, _ -> },
                        onComplete = { _, _ -> },
                        onDelete = { _, _ -> },
                        onMoveBefore = { _, _, _ -> },
                        onMoveToEnd = { _, _ -> },
                    )
                }
            }
        }

        val unreadableFields = listOf("New task", "New side quest").filter { label ->
            val field = composeRule.onNodeWithContentDescription(label).performScrollTo()
            field.performTextInput("Read this")
            field.assertTextEquals("Read this")
            composeRule.runOnIdle { focusManager.clearFocus() }

            val pixels = field.captureToImage().toPixelMap()
            // The top center is field background; clearing focus keeps the caret out of the image.
            val background = pixels[pixels.width / 2, 0].luminance()
            (0 until pixels.height).none { y ->
                (0 until pixels.width).any { x ->
                    (pixels[x, y].luminance() + 0.05f) / (background + 0.05f) >= 4.5f
                }
            }
        }
        assertTrue("Typed text lacks contrast in: $unreadableFields", unreadableFields.isEmpty())
    }

    @Test
    fun bothListsRenderBannersSupportEditingAndExposeAccessibleControls() {
        var tasks by mutableStateOf(TaskListState())
        var quests by mutableStateOf(TaskListState())
        composeRule.setContent {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                TaskListsScreen(
                    tasks, quests, true,
                onAdd = { kind, text ->
                    val next = if (kind == TaskListKind.TASKS) tasks else quests
                    val item = TaskItem(next.nextId, text.trim())
                    val changed = next.copy(items = next.items + item, activeId = next.activeId ?: item.id, nextId = next.nextId + 1)
                    if (kind == TaskListKind.TASKS) tasks = changed else quests = changed
                },
                onActivate = { kind, id ->
                    if (kind == TaskListKind.TASKS) tasks = tasks.copy(activeId = id) else quests = quests.copy(activeId = id)
                },
                onComplete = { kind, id ->
                    if (kind == TaskListKind.TASKS) {
                        val items = tasks.items.map { if (it.id == id) it.copy(completed = true) else it }
                        tasks = tasks.copy(items = items, activeId = if (tasks.activeId == id) items.firstOrNull { !it.completed }?.id else tasks.activeId)
                    } else {
                        val items = quests.items.map { if (it.id == id) it.copy(completed = true) else it }
                        quests = quests.copy(items = items, activeId = if (quests.activeId == id) items.firstOrNull { !it.completed }?.id else quests.activeId)
                    }
                },
                onDelete = { kind, id ->
                    if (kind == TaskListKind.TASKS) tasks = tasks.copy(items = tasks.items.filterNot { it.id == id }, activeId = tasks.items.firstOrNull { it.id != id && !it.completed }?.id)
                    else quests = quests.copy(items = quests.items.filterNot { it.id == id }, activeId = quests.items.firstOrNull { it.id != id && !it.completed }?.id)
                },
                onMoveBefore = { kind, id, before ->
                    if (kind == TaskListKind.TASKS) tasks = move(tasks, id, before) else quests = move(quests, id, before)
                },
                onMoveToEnd = { kind, id ->
                    if (kind == TaskListKind.TASKS) tasks = tasks.copy(items = tasks.items.filterNot { it.id == id } + tasks.items.first { it.id == id })
                    else quests = quests.copy(items = quests.items.filterNot { it.id == id } + quests.items.first { it.id == id })
                },
                )
            }
        }
        composeRule.onNodeWithContentDescription("New task").performTextInput("  Write  ")
        composeRule.onNodeWithText("Add task").performClick()
        composeRule.onNodeWithContentDescription("New task").performTextInput("Review")
        composeRule.onNodeWithText("Add task").performClick()
        composeRule.onNodeWithContentDescription("New side quest").performTextInput("Stretch")
        composeRule.onNodeWithText("Add side quest").performClick()
        composeRule.onNodeWithContentDescription("New side quest").performTextInput("Plan lunch")
        composeRule.onNodeWithText("Add side quest").performClick()
        composeRule.onNodeWithContentDescription("New side quest").performTextInput("Walk")
        composeRule.onNodeWithText("Add side quest").performClick()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Working on: Write").performScrollTo()
        composeRule.onNodeWithText("Working on: Write").assertIsDisplayed()
        composeRule.onNodeWithText("Break plan: Stretch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Plan lunch").performScrollTo().performClick()
        composeRule.onNodeWithText("Break plan: Plan lunch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Mark \"Plan lunch\" as complete").performScrollTo().performClick()
        composeRule.onNodeWithText("Break plan: Stretch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Delete side quest \"Stretch\"").performScrollTo().performClick()
        composeRule.onNodeWithText("Break plan: Walk").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Reorder side quest \"Walk\"").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Delete side quest \"Walk\"").performScrollTo().performClick()
        assertTrue(composeRule.onAllNodesWithText("Break plan: Walk").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Walk").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Review").performClick()
        composeRule.onNodeWithContentDescription("Mark \"Write\" as complete").performClick()
        composeRule.onNodeWithContentDescription("Delete task \"Review\"").performClick()
        composeRule.runOnIdle {
            assertEquals(listOf("Write"), tasks.items.map { it.text })
            assertEquals(null, tasks.activeId)
            assertEquals(listOf(TaskItem(id = 2, text = "Plan lunch", completed = true)), quests.items)
            assertEquals(null, quests.activeId)
        }
        composeRule.onNodeWithContentDescription("Reorder task \"Write\"").assertIsDisplayed()
    }

    @Test
    fun sideQuestControlsAreDisabledOnlyDuringRunningWorkAndEnabledForOtherTimerStates() {
        var snapshot by mutableStateOf(
            TimerSnapshot(sessionId = "work", type = TimerType.WORK, status = TimerStatus.RUNNING, deadlineElapsedMillis = 1_500_000L),
        )
        composeRule.setContent {
            TimerScreen(
                snapshot = snapshot,
                nowElapsedMillis = 0L,
                exactAlarmAllowed = true,
                onStart = {},
                onPause = {},
                onResume = {},
                onCancel = {},
                onOpenExactAlarmSettings = {},
                onTestNotifications = {},
            )
        }
        val add = composeRule.onNodeWithText("Add side quest")
        val input = composeRule.onNodeWithContentDescription("New side quest")
        add.assertIsNotEnabled()
        input.assertIsNotEnabled()

        snapshot = snapshot.copy(status = TimerStatus.PAUSED, deadlineElapsedMillis = null, remainingMillis = 900_000L)
        composeRule.waitForIdle()
        add.assertIsEnabled()
        input.assertIsEnabled()

        snapshot = TimerSnapshot()
        composeRule.waitForIdle()
        add.assertIsEnabled()
        input.assertIsEnabled()

        snapshot = TimerSnapshot(sessionId = "short-break", type = TimerType.SHORT_BREAK, status = TimerStatus.RUNNING, deadlineElapsedMillis = 300_000L)
        composeRule.waitForIdle()
        add.assertIsEnabled()
        input.assertIsEnabled()

        snapshot = TimerSnapshot(sessionId = "long-break", type = TimerType.LONG_BREAK, status = TimerStatus.RUNNING, deadlineElapsedMillis = 900_000L)
        composeRule.waitForIdle()
        add.assertIsEnabled()
        input.assertIsEnabled()
    }

    @Test
    fun realTouchDragReordersBothListsIncludingCompletedRowsAndRejectsCrossList() {
        var tasks by mutableStateOf(TaskListState(items = listOf(TaskItem(1, "One"), TaskItem(2, "Two"), TaskItem(3, "Three")), activeId = 1, nextId = 4))
        var quests by mutableStateOf(TaskListState(items = listOf(TaskItem(1, "Quest A"), TaskItem(2, "Quest B"), TaskItem(3, "Quest C")), activeId = 1, nextId = 4))
        composeRule.setContent {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                TaskListsScreen(tasks, quests, true, { _, _ -> }, { _, _ -> },
                { kind, id ->
                    if (kind == TaskListKind.TASKS) tasks = tasks.copy(items = tasks.items.map { if (it.id == id) it.copy(completed = true) else it })
                    else quests = quests.copy(items = quests.items.map { if (it.id == id) it.copy(completed = true) else it })
                }, { _, _ -> },
                { kind, id, before ->
                    if (kind == TaskListKind.TASKS) tasks = move(tasks, id, before) else quests = move(quests, id, before)
                },
                { kind, id ->
                    if (kind == TaskListKind.TASKS) tasks = tasks.copy(items = tasks.items.filterNot { it.id == id } + tasks.items.first { it.id == id })
                    else quests = quests.copy(items = quests.items.filterNot { it.id == id } + quests.items.first { it.id == id })
                })
            }
        }
        composeRule.onNodeWithContentDescription("Mark \"Three\" as complete").performClick()
        val three = composeRule.onNodeWithContentDescription("Reorder task \"Three\"")
        three.performScrollTo()
        val start = three.fetchSemanticsNode().boundsInRoot.center
        val two = composeRule.onNodeWithText("Two")
        val twoTop = two.fetchSemanticsNode().boundsInRoot.top
        val destination = Offset(start.x, two.fetchSemanticsNode().boundsInRoot.center.y - 10f)
        composeRule.onRoot().performTouchInput {
            down(start)
            moveTo(destination)
        }
        composeRule.waitForIdle()
        assertEquals(destination.y, three.fetchSemanticsNode().boundsInRoot.center.y, 2f)
        assertTrue("The neighboring row should make room before release", two.fetchSemanticsNode().boundsInRoot.top > twoTop)
        composeRule.runOnIdle { assertEquals(listOf("One", "Two", "Three"), tasks.items.map { it.text }) }
        composeRule.onRoot().performTouchInput { cancel() }
        assertRenderedOrder(listOf("One", "Two", "Three"))

        drag("Reorder task \"Three\"", "Two")
        assertRenderedOrder(listOf("One", "Three", "Two"))
        composeRule.runOnIdle { assertEquals(listOf("One", "Three", "Two"), tasks.items.map { it.text }) }

        drag("Reorder side quest \"Quest C\"", "Quest A")
        assertRenderedOrder(listOf("Quest C", "Quest A", "Quest B"))
        composeRule.runOnIdle { assertEquals(listOf("Quest C", "Quest A", "Quest B"), quests.items.map { it.text }) }

        // Keep a possible move within Tasks while making both lists visible on compact displays.
        tasks = TaskListState(items = listOf(TaskItem(1, "One"), TaskItem(2, "Two")), activeId = 1, nextId = 3)
        quests = TaskListState(items = listOf(TaskItem(1, "Quest A")), activeId = 1, nextId = 2)
        composeRule.waitForIdle()
        drag("Reorder task \"One\"", "Quest A")
        assertRenderedOrder(listOf("One", "Two"))
        composeRule.runOnIdle {
            assertEquals(listOf("One", "Two"), tasks.items.map { it.text })
            assertEquals(listOf("Quest A"), quests.items.map { it.text })
        }

        tasks = TaskListState(items = listOf(TaskItem(1, "One"), TaskItem(3, "Three"), TaskItem(2, "Two")), activeId = 1, nextId = 4)
        quests = TaskListState(items = listOf(TaskItem(3, "Quest C"), TaskItem(1, "Quest A"), TaskItem(2, "Quest B")), activeId = 1, nextId = 4)
        composeRule.waitForIdle()

        dragToEnd("Reorder task \"One\"", "Two")
        assertRenderedOrder(listOf("Three", "Two", "One"))
        composeRule.runOnIdle {
            assertEquals(listOf("Three", "Two", "One"), tasks.items.map { it.text })
            assertEquals(1L, tasks.activeId)
        }
        dragToEnd("Reorder side quest \"Quest C\"", "Quest B")
        assertRenderedOrder(listOf("Quest A", "Quest B", "Quest C"))
        composeRule.runOnIdle { assertEquals(listOf("Quest A", "Quest B", "Quest C"), quests.items.map { it.text }) }

        val questB = composeRule.onNodeWithContentDescription("Reorder side quest \"Quest B\"")
        questB.performScrollTo().performClick()
        composeRule.onNodeWithText("Move up").performClick()
        assertRenderedOrder(listOf("Quest B", "Quest A", "Quest C"))
        val actions = questB.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        composeRule.runOnIdle {
            assertEquals(listOf("Move down"), actions.map { it.label })
            assertTrue(actions.single().action())
        }
        assertRenderedOrder(listOf("Quest A", "Quest B", "Quest C"))
    }

    @Test
    fun holdingDraggedTaskAtViewportEdgeScrollsAndDropsPastInitiallyVisibleRows() {
        var tasks by mutableStateOf(TaskListState(items = (1L..18L).map { TaskItem(it, "Task $it") }))
        composeRule.setContent {
            TimerScreen(
                snapshot = TimerSnapshot(),
                nowElapsedMillis = 0L,
                exactAlarmAllowed = true,
                onStart = {},
                onPause = {},
                onResume = {},
                onCancel = {},
                onOpenExactAlarmSettings = {},
                onTestNotifications = {},
                tasks = tasks,
                onTaskMoveBefore = { _, id, before -> tasks = move(tasks, id, before) },
                onTaskMoveToEnd = { _, id ->
                    tasks = tasks.copy(items = tasks.items.filterNot { it.id == id } + tasks.items.first { it.id == id })
                },
            )
        }
        composeRule.onNodeWithText("Task 5").performScrollTo()
        val first = composeRule.onNodeWithContentDescription("Reorder task \"Task 1\"").assertIsDisplayed()
        val start = first.fetchSemanticsNode().boundsInRoot.center
        val bottom = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        val edge = Offset(start.x, bottom - with(composeRule.density) { 24.dp.toPx() })
        composeRule.onRoot().performTouchInput {
            down(start)
            moveTo(edge)
        }
        try {
            composeRule.waitUntil(7000) {
                composeRule.onNodeWithText("Task 18").isDisplayed()
            }
        } finally {
            composeRule.onRoot().performTouchInput { up() }
        }
        composeRule.runOnIdle {
            assertTrue("The task should drop beyond the original viewport", tasks.items.indexOfFirst { it.id == 1L } >= 14)
        }
    }

    @Test
    fun savedOrderIsDisplayedAfterRepositoryAndScreenRecreation() {
        // Keep this persistence test isolated from the installed app's user task data.
        val context = InstrumentationRegistry.getInstrumentation().context
        context.getSharedPreferences("task_lists", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        val firstRepository = TaskListsRepository(context)
        firstRepository.add(TaskListKind.TASKS, "Persist A")
        firstRepository.add(TaskListKind.TASKS, "Persist B")
        firstRepository.moveBefore(TaskListKind.TASKS, 2, 1)

        val relaunchedRepository = TaskListsRepository(context)
        val restored = relaunchedRepository.state(TaskListKind.TASKS)
        composeRule.setContent {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                TaskListsScreen(restored, relaunchedRepository.state(TaskListKind.SIDE_QUESTS), true,
                    { _, _ -> }, { _, _ -> }, { _, _ -> }, { _, _ -> }, { _, _, _ -> }, { _, _ -> })
            }
        }
        composeRule.onNodeWithText("Persist A").performScrollTo()
        composeRule.onNodeWithText("Persist B").performScrollTo()
        val a = composeRule.onNodeWithText("Persist A").fetchSemanticsNode().boundsInRoot
        val b = composeRule.onNodeWithText("Persist B").fetchSemanticsNode().boundsInRoot
        assertEquals(listOf("Persist B", "Persist A"), restored.items.map { it.text })
        org.junit.Assert.assertTrue("Persist B should be displayed above Persist A", b.top < a.top)
    }

    private fun drag(handleLabel: String, targetText: String) {
        composeRule.onNodeWithText(targetText).performScrollTo()
        composeRule.onNodeWithContentDescription(handleLabel).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(targetText).assertIsDisplayed()
        val handle = composeRule.onNodeWithContentDescription(handleLabel).fetchSemanticsNode().boundsInRoot
        val target = composeRule.onNodeWithText(targetText).fetchSemanticsNode().boundsInRoot
        composeRule.onRoot().performTouchInput {
            down(handle.center)
            moveTo(Offset(handle.center.x, target.center.y - 10f))
            up()
        }
        composeRule.waitForIdle()
    }

    private fun dragToEnd(handleLabel: String, lastRowText: String) {
        val lastHandleLabel = if (lastRowText.startsWith("Quest")) {
            "Reorder side quest \"$lastRowText\""
        } else {
            "Reorder task \"$lastRowText\""
        }
        composeRule.onNodeWithContentDescription(lastHandleLabel).performScrollTo()
        composeRule.onNodeWithContentDescription(handleLabel).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(lastHandleLabel).assertIsDisplayed()
        val handle = composeRule.onNodeWithContentDescription(handleLabel).fetchSemanticsNode().boundsInRoot
        val lastRow = composeRule.onNodeWithContentDescription(lastHandleLabel).fetchSemanticsNode().boundsInRoot
        composeRule.onRoot().performTouchInput {
            down(handle.center)
            moveTo(Offset(lastRow.center.x, lastRow.bottom + 8f))
            up()
        }
        composeRule.waitForIdle()
    }

    private fun assertRenderedOrder(expected: List<String>) {
        val actual = expected.map { text ->
            text to composeRule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
        }.sortedBy { it.second }.map { it.first }
        assertEquals(expected, actual)
    }

    private fun move(state: TaskListState, id: Long, before: Long): TaskListState {
        val moved = state.items.first { it.id == id }
        val remaining = state.items.filterNot { it.id == id }
        val index = remaining.indexOfFirst { it.id == before }
        return state.copy(items = remaining.toMutableList().apply { add(index, moved) })
    }
}
