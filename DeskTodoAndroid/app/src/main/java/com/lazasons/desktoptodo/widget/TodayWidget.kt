package com.lazasons.desktoptodo.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.lazasons.desktoptodo.MainActivity
import com.lazasons.desktoptodo.data.Repo
import com.lazasons.desktoptodo.domain.Logic
import com.lazasons.desktoptodo.domain.Task
import com.lazasons.desktoptodo.domain.hm

private val Paper = Color(0xFFFFFDFA)
private val Ink = Color(0xFF1F1E1D)
private val Muted = Color(0xFF8B8474)
private val Accent = Color(0xFFD97757)
private val AccentDeep = Color(0xFFC4553B)

data class WidgetSnap(val pending: Int, val overdue: Int, val pct: Int, val rows: List<Pair<String, String>>)

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Repo.get(context).ensureSeed()
        val (tasks, _, _) = Repo.get(context).snapshot()
        val now = System.currentTimeMillis()
        val today = tasks.filter { Logic.inView(it, "today", now) }
        val pending = Logic.sortTasks(today.filter { !it.done })
        val done = today.count { it.done }
        val snap = WidgetSnap(
            pending = pending.size,
            overdue = pending.count { Logic.isOverdue(it, now) },
            pct = if (today.isEmpty()) 0 else done * 100 / today.size,
            rows = pending.take(3).map { it.title to (it.dueAt?.let { due -> hm(due) } ?: "") },
        )
        provideContent { WidgetBody(snap) }
    }
}

@androidx.compose.runtime.Composable
private fun WidgetBody(snap: WidgetSnap) {
    val wide = LocalSize.current.width >= 180.dp
    Column(
        GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Paper))
            .cornerRadius(22.dp)
            .clickable(actionStartActivity(Intent(LocalContext.current, MainActivity::class.java)))
            .padding(12.dp),
    ) {
        if (wide) Medium(snap) else Small(snap)
    }
}

@androidx.compose.runtime.Composable
private fun Small(snap: WidgetSnap) {
    Text("今天", style = TextStyle(color = ColorProvider(Ink), fontSize = 16.sp, fontWeight = FontWeight.Medium))
    Spacer(GlanceModifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(ringBitmap(snap.pct)), contentDescription = "${snap.pct}%", modifier = GlanceModifier.size(36.dp))
        Spacer(GlanceModifier.width(8.dp))
        Column {
            Text("${snap.pending} 项待办", style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp))
            if (snap.overdue > 0) {
                Text("${snap.overdue} 项逾期", style = TextStyle(color = ColorProvider(AccentDeep), fontSize = 12.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun Medium(snap: WidgetSnap) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text("今天", style = TextStyle(color = ColorProvider(Ink), fontSize = 16.sp, fontWeight = FontWeight.Medium))
            val sub = if (snap.overdue > 0) "${snap.pending} 项待办 · ${snap.overdue} 项逾期" else "${snap.pending} 项待办"
            Text(sub, style = TextStyle(color = ColorProvider(if (snap.overdue > 0) AccentDeep else Muted), fontSize = 11.sp))
        }
        Image(ImageProvider(ringBitmap(snap.pct)), contentDescription = "${snap.pct}%", modifier = GlanceModifier.size(32.dp))
    }
    Spacer(GlanceModifier.height(6.dp))
    if (snap.rows.isEmpty()) {
        Text("今天没有待办", style = TextStyle(color = ColorProvider(Muted), fontSize = 12.sp))
    } else {
        snap.rows.forEach { (title, time) ->
            Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = TextStyle(color = ColorProvider(Ink), fontSize = 13.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                if (time.isNotBlank()) Text(time, style = TextStyle(color = ColorProvider(AccentDeep), fontSize = 11.sp))
            }
        }
    }
}

private fun ringBitmap(pct: Int): Bitmap {
    val size = 128
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 12f
        strokeCap = Paint.Cap.ROUND
    }
    val rect = RectF(14f, 14f, size - 14f, size - 14f)
    paint.color = Color(0xFFEBE5D8).toArgb()
    canvas.drawArc(rect, 0f, 360f, false, paint)
    paint.color = Accent.toArgb()
    canvas.drawArc(rect, -90f, 360f * pct / 100f, false, paint)
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color(0xFF6F695B).toArgb()
        textSize = 32f
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    canvas.drawText("$pct%", size / 2f, size / 2f + 12f, text)
    return bitmap
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}
