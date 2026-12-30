package com.tomatomaster.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tomatomaster.app.timer.CompletionReason
import com.tomatomaster.app.timer.TimerOutcome
import com.tomatomaster.app.timer.TimerSnapshot
import com.tomatomaster.app.timer.TimerStatus
import com.tomatomaster.app.timer.TimerType
import com.tomatomaster.app.tasks.TaskListKind
import com.tomatomaster.app.tasks.TaskListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

@Composable
fun TimerScreen(
    modifier: Modifier = Modifier,
    snapshot: TimerSnapshot,
    nowElapsedMillis: Long,
    exactAlarmAllowed: Boolean,
    onStart: (TimerType) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onTestNotifications: () -> Unit,
    tasks: TaskListState = TaskListState(),
    sideQuests: TaskListState = TaskListState(),
    onTaskAdd: (TaskListKind, String) -> Unit = { _, _ -> },
    onTaskActivate: (TaskListKind, Long) -> Unit = { _, _ -> },
    onTaskComplete: (TaskListKind, Long) -> Unit = { _, _ -> },
    onTaskDelete: (TaskListKind, Long) -> Unit = { _, _ -> },
    onTaskMoveBefore: (TaskListKind, Long, Long) -> Unit = { _, _, _ -> },
    onTaskMoveToEnd: (TaskListKind, Long) -> Unit = { _, _ -> },
    savedNote: SavedNote? = null,
    onDismissNoteBanner: () -> Unit = {},
    themeChoice: ThemeChoice = ThemeChoice.SYSTEM,
    onThemeChoice: (ThemeChoice) -> Unit = {},
    pendingPromptTitle: String? = null,
    onSaveNote: (String) -> Unit = {},
    onSkipNote: () -> Unit = {},
    onDismissNotePrompt: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    var scrollViewport by remember { mutableStateOf(Rect.Zero) }
    val noteDraft = remember(pendingPromptTitle) { mutableStateOf("") }
    val type = snapshot.type ?: TimerType.WORK
    val remaining = snapshot.remainingAt(nowElapsedMillis)
    val progress = when (snapshot.status) {
        TimerStatus.IDLE -> if (snapshot.outcome?.reason == CompletionReason.EXPIRED) 1f else 0f
        else -> (1f - remaining.toFloat() / type.durationMillis).coerceIn(0f, 1f)
    }

    Surface(modifier = modifier.fillMaxSize(), color = colors.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { scrollViewport = it.boundsInRoot() }
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(colors.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("T", color = colors.onPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Text(
                    "TOMATO MASTER",
                    modifier = Modifier.padding(start = 12.dp),
                    color = colors.onBackground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                )
                Spacer(Modifier.weight(1f))
                Text("OFFLINE", color = colors.onSurfaceVariant, fontSize = 11.sp, letterSpacing = 1.sp)
            }
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onClick = onTestNotifications, modifier = Modifier.fillMaxWidth()) {
                Text("Test Notifications")
            }
            Text(
                when (snapshot.status) {
                    TimerStatus.IDLE -> snapshot.outcome?.let(::outcomeLabel) ?: "Ready"
                    TimerStatus.RUNNING -> "${type.label} session"
                    TimerStatus.PAUSED -> "${type.label} paused"
                },
                color = colors.onSurfaceVariant,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(12.dp))
            Box(contentAlignment = Alignment.Center) {
                Canvas(
                    modifier = Modifier
                        .size(218.dp)
                        .semantics {
                            contentDescription = "Timer progress"
                            progressBarRangeInfo =
                                androidx.compose.ui.semantics.ProgressBarRangeInfo(progress, 0f..1f)
                        },
                ) {
                    drawArc(
                        color = colors.outlineVariant,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = colors.primary,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatRemaining(remaining, snapshot.status, snapshot.outcome?.reason),
                        color = colors.onBackground,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                    )
                    Text(type.label, color = colors.onSurfaceVariant, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(20.dp))
            when (snapshot.status) {
                TimerStatus.IDLE -> {
                    Button(
                        onClick = { onStart(TimerType.WORK) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Start Work") }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onStart(TimerType.SHORT_BREAK) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Short Break") }
                        OutlinedButton(
                            onClick = { onStart(TimerType.LONG_BREAK) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Long Break") }
                    }
                }
                TimerStatus.RUNNING -> {
                    Button(onClick = onPause, modifier = Modifier.fillMaxWidth()) {
                        Text("Pause")
                    }
                    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel")
                    }
                }
                TimerStatus.PAUSED -> {
                    Button(onClick = onResume, modifier = Modifier.fillMaxWidth()) {
                        Text("Resume")
                    }
                    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel")
                    }
                }
            }
            if (snapshot.status == TimerStatus.IDLE) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Choose one session. Your timer and its state stay on this device.",
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                )
            }
            if (savedNote != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Context note", color = colors.onSurfaceVariant, fontSize = 12.sp)
                        Text(savedNote.text, color = colors.onSurface, fontSize = 14.sp)
                    }
                    TextButton(onClick = onDismissNoteBanner) { Text("Dismiss") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Appearance", color = colors.onSurfaceVariant, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ThemeChoice.entries.forEach { choice ->
                    val label = choice.name.lowercase().replaceFirstChar(Char::uppercase)
                    if (themeChoice == choice) Button(onClick = { onThemeChoice(choice) }) {
                        Text(label)
                    } else OutlinedButton(onClick = { onThemeChoice(choice) }) { Text(label) }
                }
            }
            if (!exactAlarmAllowed) {
                Spacer(Modifier.height(20.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "Exact alarm access is needed to keep a running timer on schedule.",
                        color = colors.onSurface,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButtonLabel(onClick = onOpenExactAlarmSettings)
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "A calmer way to get things done.",
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(20.dp))
            TaskListsScreen(
                tasks = tasks,
                sideQuests = sideQuests,
                sideQuestsEnabled = snapshot.status != TimerStatus.RUNNING || snapshot.type != TimerType.WORK,
                onAdd = onTaskAdd,
                onActivate = onTaskActivate,
                onComplete = onTaskComplete,
                onDelete = onTaskDelete,
                onMoveBefore = onTaskMoveBefore,
                onMoveToEnd = onTaskMoveToEnd,
                scrollState = scrollState,
                scrollViewport = scrollViewport,
            )
            if (pendingPromptTitle != null) {
                AlertDialog(
                    onDismissRequest = onDismissNotePrompt,
                    title = { Text(pendingPromptTitle) },
                    text = {
                        OutlinedTextField(
                            value = noteDraft.value,
                            onValueChange = { noteDraft.value = it.take(500) },
                            label = { Text("What was on your mind?") },
                            supportingText = { Text("${noteDraft.value.length}/500") },
                            minLines = 3,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { onSaveNote(noteDraft.value) }) { Text("Save") }
                    },
                    dismissButton = {
                        TextButton(onClick = onSkipNote) { Text("Skip") }
                    },
                )
            }
        }
    }
}

@Composable
private fun TextButtonLabel(onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick) {
        Text("Exact alarm settings")
    }
}

private fun formatRemaining(
    millis: Long,
    status: TimerStatus,
    outcome: CompletionReason?,
): String {
    val totalSeconds = if (status == TimerStatus.IDLE) {
        if (outcome == CompletionReason.EXPIRED) 0L else TimerType.WORK.durationMillis / 1_000L
    } else {
        (millis + 999L) / 1_000L
    }
    return "%02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

private fun outcomeLabel(outcome: TimerOutcome): String =
    when (outcome.reason) {
        CompletionReason.EXPIRED -> "${outcome.type.label} complete"
        CompletionReason.CANCELLED -> "${outcome.type.label} canceled"
        CompletionReason.INTERRUPTED -> "Timer interrupted"
    }
