package com.tomatomaster.app

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.tomatomaster.app.tasks.TaskItem
import com.tomatomaster.app.tasks.TaskListKind
import com.tomatomaster.app.tasks.TaskListState
import kotlin.math.roundToInt
import kotlin.math.sign

private val RowShape = RoundedCornerShape(10.dp)
private val RowSpacing = 8.dp
private const val ReorderAnimationMillis = 160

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
    scrollState: ScrollState? = null,
    scrollViewport: Rect = Rect.Zero,
) {
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    if (landscape) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            TaskListCard(TaskListKind.TASKS, tasks, true, onAdd, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd, scrollState, scrollViewport, Modifier.weight(1f))
            TaskListCard(TaskListKind.SIDE_QUESTS, sideQuests, sideQuestsEnabled, onAdd, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd, scrollState, scrollViewport, Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            TaskListCard(TaskListKind.TASKS, tasks, true, onAdd, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd, scrollState, scrollViewport)
            TaskListCard(TaskListKind.SIDE_QUESTS, sideQuests, sideQuestsEnabled, onAdd, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd, scrollState, scrollViewport)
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
    scrollState: ScrollState?,
    scrollViewport: Rect,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val input = remember(kind) { androidx.compose.runtime.mutableStateOf("") }
    val inputLabel = if (kind == TaskListKind.TASKS) "New task" else "New side quest"
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(kind.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            state.activeItem?.let {
                Text(
                    (if (kind == TaskListKind.TASKS) "Working on: " else "Break plan: ") + it.text,
                    color = colors.primary,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(
                    value = input.value,
                    onValueChange = { input.value = it.take(200) },
                    enabled = enabled,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.weight(1f)
                        .background(colors.surfaceContainer, RoundedCornerShape(8.dp))
                        .padding(12.dp)
                        .semantics { contentDescription = inputLabel },
                    decorationBox = { inner ->
                        if (input.value.isEmpty()) {
                            Text(inputLabel, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                        inner()
                    },
                )
                OutlinedButton(enabled = enabled, onClick = {
                    onAdd(kind, input.value)
                    if (input.value.isNotBlank()) input.value = ""
                }) { Text(if (kind == TaskListKind.TASKS) "Add task" else "Add side quest") }
            }
            if (state.items.isEmpty()) {
                Text(
                    if (kind == TaskListKind.TASKS) "No tasks yet. Add one above!" else "No side quests yet. Add one above!",
                    color = colors.onSurfaceVariant,
                )
            }
            if (state.items.isNotEmpty()) ReorderableTaskRows(
                kind, state.items, enabled, onActivate, onComplete, onDelete, onMoveBefore, onMoveToEnd,
                scrollState, scrollViewport,
            )
        }
    }
}

private class TaskDrag(val index: Int, val centerOffset: Float, start: Offset) {
    var pointer by mutableStateOf(start)
    var releasedAt by mutableStateOf<Int?>(null)
    var settleOffset by mutableStateOf<Float?>(null)
}

@Composable
private fun ReorderableTaskRows(
    kind: TaskListKind,
    items: List<TaskItem>,
    enabled: Boolean,
    onActivate: (TaskListKind, Long) -> Unit,
    onComplete: (TaskListKind, Long) -> Unit,
    onDelete: (TaskListKind, Long) -> Unit,
    onMoveBefore: (TaskListKind, Long, Long) -> Unit,
    onMoveToEnd: (TaskListKind, Long) -> Unit,
    scrollState: ScrollState?,
    viewport: Rect,
) {
    val ids = items.map { it.id }
    val bounds = remember(ids.toSet()) { mutableStateMapOf<Long, Rect>() }
    var list by remember { mutableStateOf(Rect.Zero) }
    var drag by remember(ids, enabled) { mutableStateOf<TaskDrag?>(null) }
    val density = LocalDensity.current
    val gap = with(density) { RowSpacing.toPx() }
    val dropPadding = with(density) { 12.dp.toPx() }
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme

    fun move(from: Int, to: Int) {
        if (from == to) return
        val next = ids.getOrNull(if (to > from) to + 1 else to)
        if (next == null) onMoveToEnd(kind, ids[from]) else onMoveBefore(kind, ids[from], next)
    }

    fun destination(current: TaskDrag): Int? {
        val point = current.pointer
        if (!list.inflate(dropPadding).contains(point)) return null
        val center = point.y + current.centerOffset
        return ids.withIndex().count { (index, id) ->
            index != current.index && bounds[id]?.let { center >= it.center.y } == true
        }
    }

    val current = drag
    val source = current?.let { bounds[ids[it.index]] }
    val dropIndex = current?.let { it.releasedAt ?: destination(it) }
    val dropRow = dropIndex?.let { bounds[ids[it]] }
    val dropTop = if (source != null && dropRow != null && dropIndex > current.index) {
        dropRow.bottom - source.height
    } else {
        dropRow?.top
    }

    val releasedAt = current?.releasedAt
    LaunchedEffect(current, releasedAt) {
        if (current != null && releasedAt != null && source != null && dropTop != null) {
            animate(
                current.pointer.y + current.centerOffset - source.center.y,
                dropTop - source.top,
                animationSpec = tween(ReorderAnimationMillis),
            ) { value, _ -> current.settleOffset = value }
            drag = null
            move(current.index, releasedAt)
        }
    }

    val edge = with(density) { 64.dp.toPx() }.coerceAtMost(viewport.height / 3f)
    val speed = with(density) { 700.dp.toPx() }
    val scrollAmount = if (current != null && releasedAt == null && dropIndex != null && edge > 0f) {
        val y = current.pointer.y
        when {
            y < viewport.top + edge && list.top < viewport.top ->
                -((viewport.top + edge - y) / edge).coerceIn(0f, 1f)
            y > viewport.bottom - edge && list.bottom > viewport.bottom ->
                ((y - viewport.bottom + edge) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
    } else 0f
    val scrollDirection = scrollAmount.sign
    val latestScrollAmount by rememberUpdatedState(scrollAmount)
    val latestList by rememberUpdatedState(list)
    LaunchedEffect(scrollState, scrollDirection, viewport, current) {
        if (scrollState == null || scrollDirection == 0f) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (if (scrollDirection < 0f) scrollState.canScrollBackward else scrollState.canScrollForward) {
            val now = withFrameNanos { it }
            val seconds = ((now - previous) / 1_000_000_000f).coerceAtMost(0.05f)
            previous = now
            val remaining = if (scrollDirection < 0f) viewport.top - latestList.top else latestList.bottom - viewport.bottom
            if (remaining < 1f) break
            val distance = (speed * latestScrollAmount * seconds).coerceIn(-remaining, remaining)
            scrollState.scrollBy(distance)
        }
    }

    Box(Modifier.onGloballyPositioned { list = Rect(it.positionInRoot(), it.size.toSize()) }) {
        if (source != null && dropTop != null) {
            Box(
                Modifier.fillMaxWidth()
                    .offset { IntOffset(0, (dropTop - list.top).roundToInt()) }
                    .height(with(density) { source.height.toDp() })
                    .background(colors.primary.copy(alpha = 0.09f), RowShape)
                    .border(1.dp, colors.primary.copy(alpha = 0.65f), RowShape),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(RowSpacing)) {
            items.forEachIndexed { index, item ->
                key(item.id) {
                    val lifted = current?.index == index
                    // Keep the real layout fixed during the drag so hit testing uses the original slots.
                    val displacement = if (current != null && source != null && dropIndex != null) {
                        when {
                            index > current.index && index <= dropIndex -> -source.height - gap
                            index < current.index && index >= dropIndex -> source.height + gap
                            else -> 0f
                        }
                    } else 0f
                    val shift by key(current) {
                        animateFloatAsState(displacement, tween(ReorderAnimationMillis), label = "Task displacement")
                    }
                    Box(
                        Modifier.fillMaxWidth().zIndex(if (lifted) 1f else 0f)
                            .onGloballyPositioned { bounds[item.id] = Rect(it.positionInRoot(), it.size.toSize()) },
                    ) {
                        TaskRow(
                            item = item,
                            kind = kind,
                            enabled = enabled,
                            lifted = lifted,
                            translationY = {
                                if (lifted && current != null && source != null) {
                                    current.settleOffset ?: (current.pointer.y + current.centerOffset - source.center.y)
                                } else if (current != null) shift else 0f
                            },
                            position = index + 1,
                            count = items.size,
                            onActivate = { onActivate(kind, item.id) },
                            onComplete = { onComplete(kind, item.id) },
                            onDelete = { onDelete(kind, item.id) },
                            onMoveUp = if (index > 0) ({ move(index, index - 1) }) else null,
                            onMoveDown = if (index < items.lastIndex) ({ move(index, index + 1) }) else null,
                            onDragStart = { point ->
                                val row = bounds[item.id]
                                if (drag == null && row != null) {
                                    drag = TaskDrag(index, row.center.y - point.y, point)
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                }
                            },
                            onDrag = { point ->
                                drag?.takeIf { it.index == index && it.releasedAt == null }?.pointer = point
                            },
                            onDragEnd = { cancelled ->
                                drag?.takeIf { it.index == index && it.releasedAt == null }?.let {
                                    it.releasedAt = if (cancelled) index else destination(it) ?: index
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    item: TaskItem,
    kind: TaskListKind,
    enabled: Boolean,
    lifted: Boolean,
    translationY: () -> Float,
    position: Int,
    count: Int,
    onActivate: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val elevation by animateDpAsState(if (lifted) 8.dp else 0.dp, label = "Task elevation")
    val canReorder = enabled && count > 1
    var showMoves by remember { mutableStateOf(false) }
    var handle by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val startDrag by rememberUpdatedState(onDragStart)
    val moveDrag by rememberUpdatedState(onDrag)
    val endDrag by rememberUpdatedState(onDragEnd)
    val moves = listOfNotNull(onMoveUp?.let { "Move up" to it }, onMoveDown?.let { "Move down" to it })
    Row(
        modifier = Modifier.fillMaxWidth()
            .graphicsLayer {
                this.translationY = translationY()
                shadowElevation = elevation.toPx()
                shape = RowShape
            }
            .background(
                if (lifted || item.completed) colors.surfaceContainerHigh else colors.surfaceContainerLow,
                RowShape,
            )
            .then(if (lifted) Modifier.border(1.dp, colors.primary, RowShape) else Modifier)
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
            color = if (item.completed) colors.onSurfaceVariant else colors.onSurface,
            textDecoration = if (item.completed) TextDecoration.LineThrough else TextDecoration.None,
        )
        IconButton(enabled = enabled, onClick = onDelete, modifier = Modifier.semantics { contentDescription = "Delete ${kind.label.lowercase().removeSuffix("s")} \"${item.text}\"" }) {
            Text("×", fontWeight = FontWeight.Bold)
        }
        Box {
            IconButton(
                enabled = canReorder,
                onClick = { showMoves = true },
                modifier = Modifier.size(48.dp).onGloballyPositioned { handle = it }
                    .semantics {
                        contentDescription = "Reorder ${kind.label.lowercase().removeSuffix("s")} \"${item.text}\""
                        stateDescription = "Position $position of $count"
                        if (canReorder) customActions = moves.map { (label, move) ->
                            CustomAccessibilityAction(label) { move(); true }
                        }
                    }
                    .pointerInput(item.id, canReorder) {
                        if (!canReorder) return@pointerInput
                        detectDragGestures(
                            orientationLock = Orientation.Vertical,
                            onDragStart = { down, _, _ ->
                                handle?.takeIf { it.isAttached }?.let { startDrag(it.localToRoot(down.position)) }
                            },
                            onDragEnd = { endDrag(false) },
                            onDragCancel = { endDrag(true) },
                        ) { change, _ ->
                            handle?.takeIf { it.isAttached }?.let { moveDrag(it.localToRoot(change.position)) }
                        }
                    },
            ) {
                val gripColor = if (lifted) colors.primary else colors.onSurfaceVariant
                Canvas(Modifier.size(24.dp)) {
                    val dotColor = gripColor.copy(alpha = if (canReorder) 1f else 0.38f)
                    for (column in listOf(-1, 1)) {
                        for (row in -1..1) {
                            drawCircle(dotColor, 1.6.dp.toPx(), center + Offset(column * 3.dp.toPx(), row * 6.dp.toPx()))
                        }
                    }
                }
            }
            DropdownMenu(expanded = showMoves && canReorder, onDismissRequest = { showMoves = false }) {
                for ((label, move) in moves) {
                    DropdownMenuItem(text = { Text(label) }, onClick = {
                        showMoves = false
                        move()
                    })
                }
            }
        }
    }
}
