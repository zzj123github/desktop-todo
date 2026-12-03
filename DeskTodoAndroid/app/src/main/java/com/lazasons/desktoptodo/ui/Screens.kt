package com.lazasons.desktoptodo.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lazasons.desktoptodo.domain.Logic
import com.lazasons.desktoptodo.domain.Task
import com.lazasons.desktoptodo.domain.md
import com.lazasons.desktoptodo.domain.weekday
import java.io.File

@Composable
fun ListPage(state: UiState, model: DeskModel, key: String) {
    val now = System.currentTimeMillis()
    val base = Logic.sortTasks(Logic.applyFilters(state.tasks.filter { Logic.inView(it, key, now) }, state.filters, now))
    val pending = base.filter { !it.done }
    val done = base.filter { it.done }
    val showPending = state.status != "done"
    val showDone = state.status != "pend"
    val overdue = pending.count { Logic.isOverdue(it, now) }
    val pct = if (base.isEmpty()) 0 else done.size * 100 / base.size
    val title = viewTitle(key, state)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            if (state.viewKey != null) {
                Text(
                    "‹  视图",
                    color = AccentDeep,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable { model.back() }.padding(top = 8.dp, bottom = 2.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = androidx.compose.material3.MaterialTheme.typography.headlineLarge)
                    val sub = if (key == "today") "${md(now)} ${weekday(now)}  ·  ${pending.size} 项待办" else "${pending.size} 项待办  ·  ${done.size} 项已完成"
                    Text(sub, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    if (overdue > 0) Text("$overdue 项逾期", color = AccentDeep, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Ring(pct)
                Box(Modifier.padding(start = 4.dp).size(34.dp).clip(RoundedCornerShape(9.dp)).clickable { model.openFilter() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Tune, "筛选", tint = if (state.filters.count() > 0) AccentDeep else Muted)
                }
            }
            if (key != "done") {
                Row(Modifier.padding(top = 14.dp).clip(RoundedCornerShape(10.dp)).background(TabBg).padding(2.dp)) {
                    StatusChip("全部", base.size, state.status == "all") { model.setStatus("all") }
                    StatusChip("待办", pending.size, state.status == "pend") { model.setStatus("pend") }
                    StatusChip("已完成", done.size, state.status == "done") { model.setStatus("done") }
                }
            }
            FilterChips(state, model)
            TextField(
                value = state.filters.keyword,
                onValueChange = model::setKeyword,
                placeholder = { Text("搜索任务", color = Faint) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Faint) },
                singleLine = true,
                colors = fieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
        if (base.isEmpty()) {
            item { Empty(if (state.filters.count() > 0) "没有符合筛选条件的任务" else "点下方 ＋ 添加第一条任务", "这里空空如也") }
        } else if (key == "done") {
            item { GroupLabel("已完成", done.size) }
            items(done, key = { it.id }) { TaskLine(it, state, model, now) }
        } else {
            if (showPending && pending.isNotEmpty()) {
                item { GroupLabel("待办", pending.size) }
                items(pending, key = { it.id }) { TaskLine(it, state, model, now) }
            }
            if (showDone && done.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("已完成", color = Muted, fontSize = 13.sp)
                        Count(done.size)
                        Spacer(Modifier.weight(1f))
                        Icon(
                            Icons.Outlined.KeyboardArrowDown,
                            "折叠",
                            tint = Faint,
                            modifier = Modifier.rotate(if (state.doneOpen || state.status == "done") 0f else -90f).clickable { model.toggleDoneGroup() },
                        )
                    }
                }
                if (state.doneOpen || state.status == "done") items(done, key = { it.id }) { TaskLine(it, state, model, now) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun TaskLine(task: Task, state: UiState, model: DeskModel, now: Long) {
    val context = LocalContext.current
    Box(Modifier.padding(bottom = 0.dp).clip(RoundedCornerShape(if (false) 0.dp else 0.dp))) {
        SwipeTask(task, state.settings.haptics, { model.toggleDone(task.id) }, { model.deleteFromSwipe(task.id) }) {
            TaskCard(task, state.projects, state.tags, now, state.settings.haptics, { model.openEdit(task.id) }, { model.toggleDone(task.id) }) {
                val link = task.links.firstOrNull() ?: return@TaskCard
                val http = link.kind == "web" || link.url.startsWith("http://", true) || link.url.startsWith("https://", true)
                if (!http && !File(link.url).exists()) {
                    model.note("只能在电脑上打开")
                    return@TaskCard
                }
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (link.url.startsWith("/")) "file://${link.url}" else link.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { model.note(if (http) "找不到该位置" else "只能在电脑上打开") }
            }
        }
    }
}

@Composable
fun ViewsPage(state: UiState, model: DeskModel) {
    val now = System.currentTimeMillis()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Text("视图", style = androidx.compose.material3.MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 12.dp))
            Text("全部清单 · 项目 · 标签", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            SectionTitle("清单")
        }
        val rows = listOf(
            Triple("today", "今天", Icons.Outlined.WbSunny),
            Triple("inbox", "收件箱", Icons.Outlined.Inbox),
            Triple("overdue", "已逾期", Icons.Outlined.WarningAmber),
            Triple("upcoming", "即将到期", Icons.Outlined.CalendarMonth),
            Triple("done", "已完成", Icons.Outlined.CheckCircle),
        )
        item {
            CardColumn {
                rows.forEachIndexed { index, (key, name, icon) ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(HairlineSoft))
                    val n = if (key == "done") state.tasks.count { it.done } else state.tasks.count { Logic.inView(it, key, now) && !it.done }
                    NavRow(name, n.toString(), icon, n > 0 && key == "overdue") { model.openView(key) }
                }
            }
        }
        item { SectionTitle("项目", onEdit = { model.openManage("proj") }) }
        item {
            CardColumn {
                state.projects.forEachIndexed { index, project ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(HairlineSoft))
                    val n = state.tasks.count { it.projectId == project.id && !it.done }
                    NavRow(project.name, n.toString(), dot = Color(project.color)) { model.openView("proj:${project.id}") }
                }
            }
        }
        item { SectionTitle("标签", onEdit = { model.openManage("tag") }) }
        item {
            CardColumn {
                state.tags.forEachIndexed { index, tag ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(HairlineSoft))
                    val n = state.tasks.count { tag.id in it.tagIds && !it.done }
                    NavRow("# ${tag.name}", n.toString()) { model.openView("tag:${tag.id}") }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun SettingsPage(state: UiState, model: DeskModel, onNotify: (Boolean) -> Unit, onPinWidget: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Text("设置", style = androidx.compose.material3.MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 12.dp))
            Text("提醒 · 数据 · 关于", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            SectionTitle("提醒")
            SettingRow("到期提醒通知", "到期时发送本地通知", state.settings.notify) { onNotify(it) }
            SettingRow("提醒声音", "通知到达时播放提示音", state.settings.sound) { model.setSetting("sound", it) }
            SettingRow("完成触感反馈", "勾选任务时短振动", state.settings.haptics) { model.setSetting("haptics", it) }
            SectionTitle("数据")
            SyncCard(state.syncing, state.lastSyncAt, model)
            ActionRow("项目与标签") { model.openManage("all") }
            ActionRow("导出数据", "JSON · 调起系统分享") { model.export() }
            ActionRow("重置演示数据", danger = true) { model.askReset() }
            SectionTitle("关于")
            ActionRow("主屏幕小组件", "把「今天」加到主屏幕") { onPinWidget() }
            ActionRow("使用说明") { model.openHelp() }
            Text(
                "桌面待办 · Android 1.0.6",
                color = Faint,
                fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SettingRow(title: String, desc: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = Ink)
            Text(desc, fontSize = 11.sp, color = Faint, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(checked = on, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = OnAccent))
    }
}

@Composable
private fun SyncCard(syncing: Boolean, lastSyncAt: Long, model: DeskModel) {
    var url by remember { mutableStateOf(model.syncServerUrl()) }
    var token by remember { mutableStateOf("") }
    val tokenSaved = model.syncTokenSaved()
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Card).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("云同步", fontSize = 15.sp, color = Ink)
                Text(formatSyncTime(lastSyncAt), fontSize = 11.sp, color = Faint, modifier = Modifier.padding(top = 2.dp))
            }
            Text(
                if (syncing) "同步中" else "立即同步",
                fontSize = 15.sp,
                color = if (syncing) Faint else Accent,
                modifier = Modifier.clickable(enabled = !syncing) { model.syncNow() },
            )
        }
        TextField(
            value = url,
            onValueChange = { url = it },
            placeholder = { Text("同步地址", color = Faint) },
            singleLine = true,
            colors = fieldColors(),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        TextField(
            value = token,
            onValueChange = { token = it },
            placeholder = { Text(if (tokenSaved) "令牌已保存，留空则不修改" else "同步令牌", color = Faint) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            colors = fieldColors(),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        Text(
            "保存",
            fontSize = 15.sp,
            color = Accent,
            modifier = Modifier.padding(top = 8.dp).clickable { model.saveSync(url, token) },
        )
    }
}

private fun formatSyncTime(at: Long): String {
    if (at <= 0L) return "尚未同步"
    val calendar = java.util.Calendar.getInstance()
    calendar.timeInMillis = at
    return "上次同步 %02d-%02d %02d:%02d".format(
        calendar.get(java.util.Calendar.MONTH) + 1,
        calendar.get(java.util.Calendar.DAY_OF_MONTH),
        calendar.get(java.util.Calendar.HOUR_OF_DAY),
        calendar.get(java.util.Calendar.MINUTE),
    )
}

@Composable
private fun ActionRow(title: String, desc: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Card).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = if (danger) AccentDeep else Ink)
            if (desc != null) Text(desc, fontSize = 11.sp, color = Faint, modifier = Modifier.padding(top = 2.dp))
        }
        if (!danger) Icon(Icons.Outlined.ChevronRight, null, tint = Hairline)
    }
}

@Composable
private fun StatusChip(label: String, count: Int, on: Boolean, click: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) Card else Color.Transparent).clickable(onClick = click).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = if (on) Ink else Ink2, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, fontSize = 13.sp)
        Text("  $count", color = Faint, fontSize = 11.sp)
    }
}

@Composable
private fun FilterChips(state: UiState, model: DeskModel) {
    val f = state.filters
    if (f.count() == 0) return
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        f.date?.let { Chip(mapOf("today" to "今天", "tomorrow" to "明天", "week" to "本周", "overdue" to "已逾期")[it] ?: it) { model.clearFilterKey("date", null) } }
        f.projects.forEach { id -> Chip(state.projects.firstOrNull { it.id == id }?.name ?: id) { model.clearFilterKey("proj", id) } }
        f.tags.forEach { id -> Chip("#${state.tags.firstOrNull { it.id == id }?.name ?: id}") { model.clearFilterKey("tag", id) } }
        f.priorities.forEach { p -> Chip(mapOf("high" to "高", "med" to "中", "low" to "低")[p] ?: p) { model.clearFilterKey("prio", p) } }
        if (f.keyword.isNotBlank()) Chip("“${f.keyword}”") { model.clearFilterKey("kw", null) }
        Text("清除", color = Faint, fontSize = 12.sp, modifier = Modifier.clickable { model.clearFilters() }.padding(6.dp))
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Text(text, color = AccentDeep, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(AccentSoft).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp))
}

@Composable
private fun GroupLabel(text: String, count: Int) {
    Row(Modifier.padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Muted, fontSize = 13.sp)
        Count(count)
    }
}

@Composable
private fun Count(n: Int) {
    Text("$n", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(5.dp)).background(ChipBg).padding(horizontal = 5.dp, vertical = 1.dp))
}

@Composable
private fun Empty(text: String, title: String) {
    Column(Modifier.fillMaxWidth().padding(top = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontFamily = FontFamily.Serif, fontSize = 17.sp, color = Ink2)
        Text(text, color = Faint, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun SectionTitle(text: String, onEdit: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Faint, fontSize = 11.sp, letterSpacing = 1.sp)
        Spacer(Modifier.weight(1f))
        if (onEdit != null) Icon(Icons.Outlined.Edit, "管理", tint = Faint, modifier = Modifier.size(16.dp).clickable(onClick = onEdit))
    }
}

@Composable
private fun CardColumn(content: @Composable () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(Card), content = { content() })
}

@Composable
private fun NavRow(title: String, count: String, icon: ImageVector? = null, danger: Boolean = false, dot: Color? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = if (danger) AccentDeep else Muted, modifier = Modifier.padding(end = 10.dp).size(18.dp))
        if (dot != null) Box(Modifier.padding(end = 10.dp).size(9.dp).clip(CircleShape).background(dot))
        Text(title, modifier = Modifier.weight(1f), fontSize = 15.sp, color = Ink)
        Text(count, color = if (danger) AccentDeep else Faint, fontWeight = if (danger) FontWeight.SemiBold else FontWeight.Normal, fontSize = 12.sp)
        Icon(Icons.Outlined.ChevronRight, null, tint = Hairline, modifier = Modifier.padding(start = 4.dp).size(16.dp))
    }
}

private fun viewTitle(key: String, state: UiState) = when {
    key == "today" -> "今天"
    key == "inbox" -> "收件箱"
    key == "overdue" -> "已逾期"
    key == "upcoming" -> "即将到期"
    key == "done" -> "已完成"
    key.startsWith("proj:") -> state.projects.firstOrNull { it.id == key.removePrefix("proj:") }?.name ?: "项目"
    key.startsWith("tag:") -> state.tags.firstOrNull { it.id == key.removePrefix("tag:") }?.let { "# ${it.name}" } ?: "标签"
    else -> "任务"
}

@Composable
fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = FieldBg,
    unfocusedContainerColor = FieldBg,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    cursorColor = AccentDeep,
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
)
