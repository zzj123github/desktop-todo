package com.lazasons.desktoptodo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lazasons.desktoptodo.domain.Logic
import com.lazasons.desktoptodo.domain.Project
import com.lazasons.desktoptodo.domain.Tag
import com.lazasons.desktoptodo.domain.Task

@Composable
fun Ring(pct: Int, size: Dp = 40.dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 3.dp.toPx()
            drawArc(RingTrack, 0f, 360f, false, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(
                Accent,
                -90f,
                360f * pct / 100f,
                false,
                style = Stroke(stroke, cap = StrokeCap.Round),
                size = Size(this.size.width - stroke, this.size.height - stroke),
                topLeft = Offset(stroke / 2, stroke / 2),
            )
        }
        Text("$pct%", fontSize = if (size < 36.dp) 9.sp else 11.sp, fontWeight = FontWeight.Bold, color = RingLabel)
    }
}

@Composable
fun TaskCard(
    task: Task,
    projects: List<Project>,
    tags: List<Tag>,
    now: Long,
    haptics: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onOpenLink: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val (due, over) = Logic.dueLabel(task, now)
    val project = projects.firstOrNull { it.id == task.projectId }
    Row(
        Modifier
            .fillMaxWidth()
            .background(Card)
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (task.done) Accent else androidx.compose.ui.graphics.Color.Transparent)
                .border(1.5.dp, if (task.done) Accent else CheckBorder, CircleShape)
                .clickable {
                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggle()
                },
            contentAlignment = Alignment.Center,
        ) {
            if (task.done) Icon(Icons.Outlined.Check, null, tint = OnAccent, modifier = Modifier.size(14.dp))
        }
        Column(Modifier.weight(1f).padding(start = 11.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    task.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (task.done) Faint else Ink,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                task.priority?.let { prio ->
                    val color = when (prio) { "high" -> AccentDeep; "med" -> PriorityMed; else -> Success }
                    val label = when (prio) { "high" -> "高"; "med" -> "中"; else -> "低" }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Flag, null, tint = color, modifier = Modifier.size(12.dp))
                        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (project != null || task.tagIds.isNotEmpty()) {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    project?.let { MetaChip(it.name, androidx.compose.ui.graphics.Color(it.color)) }
                    task.tagIds.mapNotNull { id -> tags.firstOrNull { it.id == id } }.forEach { MetaChip("#${it.name}", null) }
                }
            }
            if (task.dueAt != null || task.links.isNotEmpty()) {
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (task.dueAt != null) Text(due, color = if (over) AccentDeep else Muted, fontSize = 12.sp, fontWeight = if (over) FontWeight.SemiBold else FontWeight.Normal)
                    task.links.firstOrNull()?.let { link ->
                        if (task.dueAt != null) Text("  ·  ", color = Faint, fontSize = 12.sp)
                        Icon(if (link.kind == "web") Icons.Outlined.Language else Icons.Outlined.Link, null, tint = LinkBlue, modifier = Modifier.size(12.dp))
                        Text(
                            link.title,
                            color = LinkBlue,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(onClick = onOpenLink).padding(start = 3.dp),
                        )
                    }
                }
            }
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Hairline, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun MetaChip(text: String, dot: androidx.compose.ui.graphics.Color?) {
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ChipBg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Box(Modifier.padding(end = 4.dp).size(5.dp).clip(CircleShape).background(dot))
        Text(text, color = ChipInk, fontSize = 11.sp, maxLines = 1)
    }
}
