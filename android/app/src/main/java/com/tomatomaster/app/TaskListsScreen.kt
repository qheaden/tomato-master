package com.tomatomaster.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.tomatomaster.app.tasks.TaskItem
import com.tomatomaster.app.tasks.TaskListKind
import com.tomatomaster.app.tasks.TaskListState

@Composable
fun TaskListsScreen(
    tasks: TaskListState,
    sideQuests: TaskListState,
    sideQuestsEnabled: Boolean,
    onAdd: (TaskListKind, String) -> Unit,
    onActivate: (TaskListKind, Long) -> Unit,
    onComplete: (TaskListKind, Long) -> Unit,
    onDelete: (TaskListKind, Long) -> Unit,
    onMoveBefore: (TaskListKind, Long, Long) -> Unit,
    onMoveToEnd: (TaskListKind, Long) -> Unit,
) {
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    if (landscape) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            TaskListCard(TaskListKind.TASKS, tasks, true, onAdd, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd, Modifier.weight(1f))
            TaskListCard(TaskListKind.SIDE_QUESTS, sideQuests, sideQuestsEnabled, onAdd, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd, Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            TaskListCard(TaskListKind.TASKS, tasks, true, onAdd, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd)
            TaskListCard(TaskListKind.SIDE_QUESTS, sideQuests, sideQuestsEnabled, onAdd, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd)
        }
    }
}

@Composable
private fun TaskListCard(
    kind: TaskListKind,
    state: TaskListState,
    enabled: Boolean,
    onAdd: (TaskListKind, String) -> Unit,
    onActivate: (TaskListKind, Long) -> Unit,
    onComplete: (TaskListKind, Long) -> Unit,
    onDelete: (TaskListKind, Long) -> Unit,
    onMoveBefore: (TaskListKind, Long, Long) -> Unit,
    onMoveToEnd: (TaskListKind, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var input = remember(kind) { androidx.compose.runtime.mutableStateOf("") }
    val bounds = remember(kind) { mutableStateMapOf<Long, Rect>() }
    var listBounds = remember(kind) { androidx.compose.runtime.mutableStateOf(Rect.Zero) }
    Surface(
        color = Color(0xFF242220),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth().onGloballyPositioned { listBounds.value = it.boundsInRoot() },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(kind.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            state.activeItem?.let {
                Text(
                    (if (kind == TaskListKind.TASKS) "Working on: " else "Break plan: ") + it.text,
                    color = Color(0xFFE45A46),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(
                    value = input.value,
                    onValueChange = { input.value = it.take(200) },
                    enabled = enabled,
                    singleLine = true,
                    // The input background stays dark in both themes.
                    textStyle = TextStyle(color = Color(0xFFF6F1EB)),
                    modifier = Modifier.weight(1f).background(Color(0xFF171615), RoundedCornerShape(8.dp)).padding(12.dp)
                        .semantics { contentDescription = if (kind == TaskListKind.TASKS) "New task" else "New side quest" },
                    decorationBox = { inner -> if (input.value.isEmpty()) Text(if (kind == TaskListKind.TASKS) "New task" else "New side quest", color = Color(0xFFAAA39B)); inner() },
                )
                OutlinedButton(enabled = enabled, onClick = {
                    onAdd(kind, input.value)
                    if (input.value.isNotBlank()) input.value = ""
                }) { Text(if (kind == TaskListKind.TASKS) "Add task" else "Add side quest") }
            }
            if (state.items.isEmpty()) Text(if (kind == TaskListKind.TASKS) "No tasks yet. Add one above!" else "No side quests yet. Add one above!", color = Color(0xFFAAA39B))
            state.items.forEach { item ->
                TaskRow(
                    item = item,
                    kind = kind,
                    enabled = enabled,
                    onActivate = { onActivate(kind, item.id) },
                    onComplete = { onComplete(kind, item.id) },
                    onDelete = { onDelete(kind, item.id) },
                    onDragFinished = { point ->
                        if (!enabled) return@TaskRow
                        val target = bounds.entries.firstOrNull { (id, rect) -> id != item.id && rect.contains(point) }
                        if (target != null) onMoveBefore(kind, item.id, target.key)
                        else if (listBounds.value.contains(point) && bounds.values.none { it.contains(point) }) onMoveToEnd(kind, item.id)
                    },
                    onBounds = { bounds[item.id] = it },
                )
            }
        }
    }
}

@Composable
private fun TaskRow(
    item: TaskItem,
    kind: TaskListKind,
    enabled: Boolean,
    onActivate: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    onDragFinished: (Offset) -> Unit,
    onBounds: (Rect) -> Unit,
) {
    var dragPosition = remember(item.id) { androidx.compose.runtime.mutableStateOf(Offset.Zero) }
    var handleBounds = remember(item.id) { androidx.compose.runtime.mutableStateOf(Rect.Zero) }
    Row(
        modifier = Modifier.fillMaxWidth().onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .background(if (item.completed) Color(0xFF302E2B) else Color(0xFF1D1C1A), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = item.completed, enabled = enabled && !item.completed, onCheckedChange = { onComplete() },
            modifier = Modifier.semantics { contentDescription = "Mark \"${item.text}\" as complete" })
        Text(
            item.text,
            modifier = Modifier.weight(1f).padding(vertical = 10.dp).then(
                if (!item.completed && enabled) Modifier.clickable(onClick = onActivate) else Modifier,
            ),
            color = if (item.completed) Color(0xFFAAA39B) else MaterialTheme.colorScheme.onSurface,
            textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None,
        )
        IconButton(enabled = enabled, onClick = onDelete, modifier = Modifier.semantics { contentDescription = "Delete ${kind.label.lowercase().removeSuffix("s")} \"${item.text}\"" }) {
            Text("×", fontWeight = FontWeight.Bold)
        }
        IconButton(
            enabled = enabled,
            onClick = {},
            modifier = Modifier.size(48.dp).onGloballyPositioned { handleBounds.value = it.boundsInRoot() }
                .semantics { contentDescription = "Reorder ${kind.label.lowercase().removeSuffix("s")} \"${item.text}\"" }
                .pointerInput(item.id, enabled) {
                    if (enabled) detectDragGesturesAfterLongPress(
                        onDragEnd = { onDragFinished(dragPosition.value) },
                        onDragCancel = {},
                    ) { change, _ ->
                        dragPosition.value = Offset(handleBounds.value.left + change.position.x, handleBounds.value.top + change.position.y)
                        change.consume()
                    }
                },
        ) { Text("⋮", fontWeight = FontWeight.Bold) }
    }
}
