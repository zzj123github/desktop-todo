package com.lazasons.desktoptodo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lazasons.desktoptodo.domain.Task

@Composable
fun SwipeTask(
    task: Task,
    haptics: Boolean,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val state = rememberSwipeToDismissBoxState(
        positionalThreshold = { threshold },
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onComplete()
                }
                SwipeToDismissBoxValue.EndToStart -> onDelete()
                else -> Unit
            }
            false
        },
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val delete = state.targetValue == SwipeToDismissBoxValue.EndToStart
            Box(Modifier.fillMaxSize().background(if (delete) AccentDeep else Success)) {
                Text(
                    if (delete) "删除" else if (task.done) "标为待办" else "完成",
                    color = OnAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .align(if (delete) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 18.dp),
                )
            }
        },
        content = { content() },
    )
}
