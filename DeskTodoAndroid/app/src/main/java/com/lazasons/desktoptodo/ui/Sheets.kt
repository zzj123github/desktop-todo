package com.lazasons.desktoptodo.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.lazasons.desktoptodo.domain.Logic
import com.lazasons.desktoptodo.domain.addDays
import com.lazasons.desktoptodo.domain.atTime
import com.lazasons.desktoptodo.domain.hm
import com.lazasons.desktoptodo.domain.md
import com.lazasons.desktoptodo.domain.monthStart
import com.lazasons.desktoptodo.domain.sameDay
import com.lazasons.desktoptodo.domain.shiftMonth
import com.lazasons.desktoptodo.domain.startOfDay
import com.lazasons.desktoptodo.domain.zoned
import java.time.ZoneId

@Composable
fun SheetHost(state: UiState, model: DeskModel) {
    val sheet = state.sheet ?: return
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {},
        )
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
        ) {
            val maxSheet = if (maxHeight == Dp.Infinity) 640.dp else maxHeight * 0.92f
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxSheet)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Card)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {},
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(38.dp).height(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFDDD6C6)))
                }
                when (sheet) {
                    is Sheet.Add -> AddBody(sheet.draft, state, model)
                    is Sheet.Edit -> EditBody(sheet.draft, state, model)
                    Sheet.Filter -> FilterBody(state, model)
                    is Sheet.Manage -> ManageBody(sheet.scope, state, model)
                    Sheet.Help -> HelpBody(model)
                    is Sheet.Confirm -> ConfirmBody(sheet, model)
                }
            }
        }
    }
}

@Composable
private fun SheetHead(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, modifier = Modifier.weight(1f))
        Box(Modifier.size(30.dp).clip(CircleShape).background(ChipBg).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "关闭", tint = Muted, modifier = Modifier.size(14.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.AddBody(draft: com.lazasons.desktoptodo.ui.Draft, state: UiState, model: DeskModel) {
    val parsed = Logic.parseQuick(draft.title, state.tags, System.currentTimeMillis())
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
        SheetHead("添加任务") { model.closeSheet() }
        Column(Modifier.padding(horizontal = 18.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, Hairline, RoundedCornerShape(16.dp)).padding(12.dp)) {
            BasicTextField(
                value = draft.title,
                onValueChange = { value -> model.updateDraft { it.copy(title = value) } },
                textStyle = TextStyle(color = Ink, fontSize = 15.sp),
                cursorBrush = SolidColor(Accent),
                modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp).focusReveal().onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) {
                        model.submitAdd(); true
                    } else false
                },
                decorationBox = { inner ->
                    if (draft.title.isEmpty()) Text("明天 9:00 写周报 #会议 !高", color = Faint, fontSize = 15.sp)
                    inner()
                },
            )
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Tool("日期", draft.dueAt != null, Icons.Outlined.CalendarMonth) { model.updateDraft { it.copy(dpOpen = !it.dpOpen) } }
                Spacer(Modifier.width(6.dp))
                val prio = draft.priority
                Tool(if (prio == null) "优先级" else mapOf("high" to "高优先级", "med" to "中优先级", "low" to "低优先级")[prio].orEmpty(), prio != null, Icons.Outlined.Flag) { model.cyclePriority() }
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(32.dp).clip(CircleShape).background(Accent).clickable { model.submitAdd() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.KeyboardArrowUp, "添加", tint = OnAccent)
                }
            }
        }
        if (draft.dpOpen) DatePicker(draft, model, Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
        FlowRow(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            parsed.dueAt?.let { Text(chipText(it), color = AccentDeep, fontSize = 12.sp, modifier = chipMod()) }
            parsed.tagIds.forEach { id -> state.tags.firstOrNull { it.id == id }?.let { Text("#${it.name}", color = ChipInk, fontSize = 12.sp, modifier = chipMod()) } }
            parsed.priority?.let { Text(mapOf("high" to "高", "med" to "中", "low" to "低")[it].orEmpty(), color = AccentDeep, fontSize = 12.sp, modifier = chipMod()) }
        }
        Text("直接输入「明天 9:00 写周报 #会议 !高」，自动识别日期、标签与优先级；回车保存。", color = Faint, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 18.dp))
        Pickers(draft, state, model)
    }
}

@Composable
private fun ColumnScope.EditBody(draft: com.lazasons.desktoptodo.ui.Draft, state: UiState, model: DeskModel) {
    Column(Modifier.weight(1f, fill = false)) {
        SheetHead("编辑任务") { model.closeSheet() }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Label("标题")
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(FieldBg).padding(horizontal = 12.dp, vertical = 10.dp)) {
                BasicTextField(
                    value = draft.title,
                    onValueChange = { value -> model.updateDraft { it.copy(title = value) } },
                    textStyle = TextStyle(color = Ink, fontSize = 15.sp),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier.fillMaxWidth().focusReveal(),
                )
            }
            Label("备注")
            Box(Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(10.dp)).background(FieldBg).padding(12.dp)) {
                BasicTextField(
                    value = draft.notes,
                    onValueChange = { value -> model.updateDraft { it.copy(notes = value) } },
                    textStyle = TextStyle(color = Ink, fontSize = 14.sp),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier.fillMaxWidth().focusReveal(),
                    decorationBox = { inner ->
                        if (draft.notes.isEmpty()) Text("补充说明", color = Faint, fontSize = 14.sp)
                        inner()
                    },
                )
            }
            Pickers(draft, state, model)
            Label("日期时间")
            val due = draft.dueAt
            Row(
                Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, Hairline, RoundedCornerShape(10.dp)).clickable { model.updateDraft { it.copy(dpOpen = !it.dpOpen) } }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.CalendarMonth, null, tint = Muted, modifier = Modifier.size(16.dp))
                Text(
                    if (due == null) "选择日期时间" else Logic.dueLabel(com.lazasons.desktoptodo.domain.Task("x", "", dueAt = due), System.currentTimeMillis()).first,
                    color = if (due == null) Faint else Ink2,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (draft.dpOpen) DatePicker(draft, model, Modifier.padding(top = 8.dp))
            Label("链接")
            if (draft.links.isEmpty()) Text("还没有链接", color = Faint, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
            draft.links.forEach { link ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(9.dp)).background(FieldBg).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(link.title, fontSize = 13.sp, color = Ink2, maxLines = 1)
                        Text(link.url, fontSize = 11.sp, color = Faint, maxLines = 1)
                    }
                    Icon(Icons.Outlined.Delete, "删除链接", tint = Faint, modifier = Modifier.clickable { model.deleteLink(link.id) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(FieldBg).padding(horizontal = 12.dp, vertical = 10.dp)) {
                    BasicTextField(
                        value = draft.linkDraft,
                        onValueChange = { value -> model.updateDraft { it.copy(linkDraft = value) } },
                        textStyle = TextStyle(color = Ink, fontSize = 13.sp),
                        cursorBrush = SolidColor(Accent),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().focusReveal(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { model.addLink() }),
                        decorationBox = { inner ->
                            if (draft.linkDraft.isEmpty()) Text("粘贴网址或路径", color = Faint, fontSize = 13.sp)
                            inner()
                        },
                    )
                }
                Text("添加", modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(9.dp)).border(1.dp, Hairline, RoundedCornerShape(9.dp)).clickable { model.addLink() }.padding(horizontal = 12.dp, vertical = 10.dp), color = Ink2)
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { draft.id?.let(model::askDeleteTask) }) { Text("删除", color = AccentDeep) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { model.closeSheet() }) { Text("取消", color = Muted) }
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Accent).clickable { model.saveEdit() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Text("保存", color = OnAccent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Pickers(draft: com.lazasons.desktoptodo.ui.Draft, state: UiState, model: DeskModel) {
    Label("项目")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        state.projects.forEach { project ->
            val on = draft.projectId == project.id
            Pick(project.name, on, Color(project.color)) { model.toggleProject(project.id) }
        }
    }
    Label("标签")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        state.tags.forEach { tag ->
            Pick("# ${tag.name}", tag.id in draft.tagIds, null) { model.toggleTag(tag.id) }
        }
    }
    if (draft.id != null) {
        Label("优先级")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("high" to "高", "med" to "中", "low" to "低").forEach { (id, name) ->
                Pick(name, draft.priority == id, null) { model.pickPriority(id) }
            }
        }
    }
}

@Composable
private fun DatePicker(draft: com.lazasons.desktoptodo.ui.Draft, model: DeskModel, modifier: Modifier) {
    val month = zoned(draft.dpMonth)
    val first = month.withDayOfMonth(1)
    val offset = (first.dayOfWeek.value + 6) % 7
    val start = first.minusDays(offset.toLong())
    val today = System.currentTimeMillis()
    Column(modifier.clip(RoundedCornerShape(16.dp)).border(1.dp, Hairline, RoundedCornerShape(16.dp)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ChevronLeft, "上个月", modifier = Modifier.clickable { model.updateDraft { it.copy(dpMonth = shiftMonth(it.dpMonth, -1)) } })
            Text("${month.year}年${month.monthValue}月", modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Outlined.ChevronRight, "下个月", modifier = Modifier.clickable { model.updateDraft { it.copy(dpMonth = shiftMonth(it.dpMonth, 1)) } })
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { Text(it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = Faint, fontSize = 11.sp) }
        }
        for (week in 0 until 6) {
            Row(Modifier.fillMaxWidth()) {
                for (day in 0 until 7) {
                    val date = start.plusDays((week * 7 + day).toLong())
                    val epoch = date.toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val past = startOfDay(epoch) < startOfDay(today)
                    val selected = draft.dpDay != null && sameDay(draft.dpDay, epoch)
                    val isToday = sameDay(epoch, today)
                    val out = date.monthValue != month.monthValue
                    Text(
                        "${date.dayOfMonth}",
                        color = when {
                            selected -> OnAccent
                            past || out -> Faint
                            isToday -> AccentDeep
                            else -> Ink
                        },
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) Accent else Color.Transparent)
                            .clickable(enabled = !past) { model.updateDraft { it.copy(dpDay = epoch) } }
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("时间", color = Muted, fontSize = 13.sp)
            TimeBox(draft.dpHour) { value -> model.updateDraft { it.copy(dpHour = value.filter(Char::isDigit).take(2)) } }
            Text(":", color = Faint, modifier = Modifier.padding(horizontal = 4.dp))
            TimeBox(draft.dpMinute) { value -> model.updateDraft { it.copy(dpMinute = value.filter(Char::isDigit).take(2)) } }
            Spacer(Modifier.weight(1f))
            listOf("09:00", "18:00").forEach { quick ->
                Text(quick, color = Ink2, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Hairline, RoundedCornerShape(8.dp)).clickable {
                    val (h, m) = quick.split(":")
                    model.updateDraft { it.copy(dpHour = h, dpMinute = m) }
                }.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("清除", color = Muted, modifier = Modifier.clickable { model.clearDue() }.padding(8.dp))
            Spacer(Modifier.weight(1f))
            Text("确定", color = OnAccent, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Accent).clickable { model.confirmDue() }.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun TimeBox(value: String, onChange: (String) -> Unit) {
    Box(Modifier.padding(start = 8.dp).width(44.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Hairline, RoundedCornerShape(8.dp)).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        BasicTextField(value = value, onValueChange = onChange, textStyle = TextStyle(color = Ink, fontSize = 14.sp, textAlign = TextAlign.Center), singleLine = true, cursorBrush = SolidColor(Accent), modifier = Modifier.focusReveal())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.FilterBody(state: UiState, model: DeskModel) {
    Column(Modifier.weight(1f, fill = false)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
            SheetHead("筛选") { model.closeSheet() }
            Label("日期")
            FlowRow(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("today" to "今天", "tomorrow" to "明天", "week" to "本周", "overdue" to "已逾期").forEach { (id, name) ->
                    Pick(name, state.filters.date == id, null) { model.toggleDateChip(id) }
                }
            }
            Label("项目")
            FlowRow(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                state.projects.forEach { project -> Pick(project.name, project.id in state.filters.projects, Color(project.color)) { model.toggleFilterSet("proj", project.id) } }
            }
            Label("标签")
            FlowRow(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                state.tags.forEach { tag -> Pick("# ${tag.name}", tag.id in state.filters.tags, null) { model.toggleFilterSet("tag", tag.id) } }
            }
            Label("优先级")
            FlowRow(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("high" to "高", "med" to "中", "low" to "低").forEach { (id, name) -> Pick(name, id in state.filters.priorities, null) { model.toggleFilterSet("prio", id) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            TextButton(onClick = { model.clearFilters() }) { Text("清除全部", color = Muted) }
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Accent).clickable { model.closeSheet() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Text("完成", color = OnAccent)
            }
        }
    }
}

@Composable
private fun ColumnScope.ManageBody(scope: String, state: UiState, model: DeskModel) {
    var editing by remember { mutableStateOf<String?>(null) }
    var draftName by remember { mutableStateOf("") }
    var newProject by remember { mutableStateOf("") }
    var newTag by remember { mutableStateOf("") }
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        SheetHead(when (scope) { "proj" -> "管理项目"; "tag" -> "管理标签"; else -> "项目与标签" }) { model.closeSheet() }
        if (scope != "tag") MetaSection("项目", newProject, { newProject = it }, { model.addProject(newProject); newProject = "" }) {
            state.projects.forEach { project ->
                MetaRow(project.name, state.tasks.count { it.projectId == project.id }, Color(project.color), editing == project.id, draftName, { draftName = it }, {
                    editing = project.id; draftName = project.name
                }, { model.renameProject(project.id, draftName); editing = null }, { model.askDeleteProject(project.id) })
            }
        }
        if (scope != "proj") MetaSection("标签", newTag, { newTag = it }, { model.addTag(newTag); newTag = "" }) {
            state.tags.forEach { tag ->
                MetaRow(tag.name, state.tasks.count { tag.id in it.tagIds }, null, editing == tag.id, draftName, { draftName = it }, {
                    editing = tag.id; draftName = tag.name
                }, { model.renameTag(tag.id, draftName); editing = null }, { model.askDeleteTag(tag.id) })
            }
        }
        Text("删除项目后，其任务变为「无项目」；删除标签会从任务上移除。均保留撤销。", color = Faint, fontSize = 11.sp, modifier = Modifier.padding(18.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Accent).clickable { model.closeSheet() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Text("完成", color = OnAccent)
            }
        }
    }
}

@Composable
private fun MetaSection(title: String, value: String, onValue: (String) -> Unit, onAdd: () -> Unit, rows: @Composable () -> Unit) {
    Label(title)
    Column(Modifier.padding(horizontal = 18.dp)) { rows() }
    Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(FieldBg).padding(horizontal = 12.dp, vertical = 10.dp)) {
            BasicTextField(value = value, onValueChange = onValue, textStyle = TextStyle(color = Ink, fontSize = 14.sp), cursorBrush = SolidColor(Accent), singleLine = true, modifier = Modifier.fillMaxWidth().focusReveal(), decorationBox = { inner ->
                if (value.isEmpty()) Text("新${title}名称", color = Faint)
                inner()
            })
        }
        Text("添加", modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(9.dp)).border(1.dp, Hairline, RoundedCornerShape(9.dp)).clickable(onClick = onAdd).padding(horizontal = 12.dp, vertical = 10.dp))
    }
}

@Composable
private fun MetaRow(name: String, count: Int, dot: Color?, editing: Boolean, draft: String, onDraft: (String) -> Unit, onEdit: () -> Unit, onSave: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) Box(Modifier.padding(end = 8.dp).size(9.dp).clip(CircleShape).background(dot))
        if (editing) {
            BasicTextField(value = draft, onValueChange = onDraft, textStyle = TextStyle(color = Ink, fontSize = 14.sp), modifier = Modifier.weight(1f).focusReveal(), singleLine = true, cursorBrush = SolidColor(Accent))
            Text("保存", color = AccentDeep, modifier = Modifier.clickable(onClick = onSave).padding(8.dp))
        } else {
            Text(name, modifier = Modifier.weight(1f), fontSize = 15.sp)
            Text("$count 项", color = Faint, fontSize = 11.sp)
            Text("改", color = Muted, modifier = Modifier.clickable(onClick = onEdit).padding(8.dp))
            Icon(Icons.Outlined.Delete, "删除", tint = Faint, modifier = Modifier.clickable(onClick = onDelete))
        }
    }
}

@Composable
private fun ColumnScope.HelpBody(model: DeskModel) {
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
        SheetHead("使用说明") { model.closeSheet() }
        HelpBlock("导航", listOf("今天：今天到期与已逾期的任务", "视图：收件箱、已逾期、即将到期、项目与标签", "底栏中间的陶土色 ＋：与页签同一行，点按添加任务", "已完成 / 设置：回顾与偏好"))
        HelpBlock("添加与编辑", listOf("输入「明天 9:00 写周报 #会议 !高」会识别日期、标签、优先级", "点任务打开编辑；点圆圈直接完成", "右滑完成，左滑删除；删除可以撤销"))
        HelpBlock("小组件与通知", listOf("主屏幕小组件有小尺寸进度摘要和中尺寸今日清单", "通知栏显示今天待办、逾期和接下来一项", "数据只保存在这台手机上"))
        Row(Modifier.fillMaxWidth().padding(18.dp)) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Accent).clickable { model.closeSheet() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Text("知道了", color = OnAccent)
            }
        }
    }
}

@Composable
private fun HelpBlock(title: String, lines: List<String>) {
    Text(title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.padding(start = 18.dp, top = 12.dp))
    lines.forEach { Text("·  $it", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 18.dp, top = 4.dp, end = 18.dp)) }
}

@Composable
private fun ConfirmBody(sheet: Sheet.Confirm, model: DeskModel) {
    Column(Modifier.padding(bottom = 12.dp)) {
        SheetHead(sheet.title) { model.closeSheet() }
        Column(Modifier.padding(18.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFFBF1EC)).border(1.dp, Color(0xFFF0DBD2), RoundedCornerShape(12.dp)).padding(14.dp)) {
            Text(sheet.message, color = Ink2, fontSize = 14.sp)
            Text(sheet.sub, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { model.closeSheet() }) { Text("取消", color = Muted) }
            Box(Modifier.clip(RoundedCornerShape(9.dp)).background(AccentDeep).clickable { model.confirm() }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(sheet.ok, color = OnAccent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.focusReveal(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, imeBottom) {
        if (!focused) return@LaunchedEffect
        requester.bringIntoView()
        if (imeBottom > 0) {
            delay(80)
            requester.bringIntoView()
        }
    }
    return this
        .bringIntoViewRequester(requester)
        .onFocusEvent { focused = it.isFocused }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 7.dp))
}

@Composable
private fun Tool(text: String, on: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, click: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(7.dp)).background(if (on) AccentSoft else Color.Transparent).clickable(onClick = click).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (on) AccentDeep else Muted, modifier = Modifier.size(14.dp))
        Text(text, color = if (on) AccentDeep else Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun Pick(text: String, on: Boolean, dot: Color?, click: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) AccentSoft else ChipBg).clickable(onClick = click).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Box(Modifier.padding(end = 6.dp).size(6.dp).clip(CircleShape).background(dot))
        Text(text, color = if (on) AccentDeep else ChipInk, fontSize = 13.sp)
    }
}

private fun chipMod() = Modifier.clip(RoundedCornerShape(8.dp)).background(AccentSoft).padding(horizontal = 8.dp, vertical = 4.dp)

private fun chipText(epoch: Long): String = when {
    sameDay(epoch, System.currentTimeMillis()) -> "今天 ${hm(epoch)}"
    sameDay(epoch, addDays(System.currentTimeMillis(), 1)) -> "明天 ${hm(epoch)}"
    else -> "${md(epoch)} ${hm(epoch)}"
}
