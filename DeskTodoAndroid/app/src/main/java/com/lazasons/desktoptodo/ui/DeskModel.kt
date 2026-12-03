package com.lazasons.desktoptodo.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lazasons.desktoptodo.data.Repo
import com.lazasons.desktoptodo.data.SyncClient
import com.lazasons.desktoptodo.data.SyncConfig
import com.lazasons.desktoptodo.domain.Filters
import com.lazasons.desktoptodo.domain.Link
import com.lazasons.desktoptodo.domain.Logic
import com.lazasons.desktoptodo.domain.Project
import com.lazasons.desktoptodo.domain.Tag
import com.lazasons.desktoptodo.domain.Task
import com.lazasons.desktoptodo.domain.addDays
import com.lazasons.desktoptodo.domain.atTime
import com.lazasons.desktoptodo.domain.monthStart
import com.lazasons.desktoptodo.domain.sameDay
import com.lazasons.desktoptodo.domain.startOfDay
import com.lazasons.desktoptodo.notify.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Tab { Today, Views, Done, Settings }

data class Draft(
    val id: String? = null,
    val title: String = "",
    val notes: String = "",
    val projectId: String? = null,
    val tagIds: List<String> = emptyList(),
    val priority: String? = null,
    val dueAt: Long? = null,
    val links: List<Link> = emptyList(),
    val linkDraft: String = "",
    val dpOpen: Boolean = false,
    val dpMonth: Long = System.currentTimeMillis(),
    val dpDay: Long? = null,
    val dpHour: String = "18",
    val dpMinute: String = "00",
)

sealed interface Sheet {
    data class Add(val draft: Draft) : Sheet
    data class Edit(val draft: Draft) : Sheet
    data object Filter : Sheet
    data class Manage(val scope: String) : Sheet
    data object Help : Sheet
    data class Confirm(
        val kind: String,
        val id: String,
        val title: String,
        val message: String,
        val sub: String,
        val ok: String,
    ) : Sheet
}

data class Settings(val notify: Boolean = true, val sound: Boolean = false, val haptics: Boolean = true)

data class ToastMsg(val text: String, val undo: Boolean = false, val id: Long = System.nanoTime())

data class UiState(
    val tab: Tab = Tab.Today,
    val viewKey: String? = null,
    val status: String = "all",
    val filters: Filters = Filters(),
    val doneOpen: Boolean = false,
    val sheet: Sheet? = null,
    val tasks: List<Task> = emptyList(),
    val projects: List<Project> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val settings: Settings = Settings(),
    val toast: ToastMsg? = null,
    val lastSyncAt: Long = 0L,
    val syncing: Boolean = false,
)

private sealed interface Undo {
    data class TaskItem(val task: Task) : Undo
    data class ProjectItem(val project: Project, val tasks: List<Task>) : Undo
    data class TagItem(val tag: Tag, val tasks: List<Task>) : Undo
}

class DeskModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repo.get(app)
    private val prefs = app.getSharedPreferences("desk_todo", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UiState(settings = readSettings(), lastSyncAt = SyncConfig.lastOk(app)))
    val state = _state.asStateFlow()
    private var undo: Undo? = null

    init {
        viewModelScope.launch {
            repo.ensureSeed()
            combine(repo.tasks, repo.projects, repo.tags) { tasks, projects, tags ->
                Triple(tasks, projects, tags)
            }.collect { (tasks, projects, tags) ->
                _state.update { it.copy(tasks = tasks, projects = projects, tags = tags) }
            }
        }
    }

    fun selectTab(tab: Tab) = _state.update {
        it.copy(tab = tab, viewKey = null, status = "all", filters = Filters(), doneOpen = false)
    }

    fun openView(key: String) = _state.update {
        it.copy(tab = Tab.Views, viewKey = key, status = "all", filters = Filters(), doneOpen = false)
    }

    fun back() = _state.update { state ->
        val sheet = state.sheet
        val draft = draftOf(sheet)
        when {
            draft?.dpOpen == true -> state.copy(sheet = withDraft(sheet, draft.copy(dpOpen = false)))
            sheet != null -> state.copy(sheet = null)
            state.viewKey != null -> state.copy(viewKey = null)
            else -> state
        }
    }

    fun setStatus(value: String) = _state.update { it.copy(status = value) }
    fun toggleDoneGroup() = _state.update { it.copy(doneOpen = !it.doneOpen) }
    fun setKeyword(value: String) = _state.update { it.copy(filters = it.filters.copy(keyword = value)) }

    fun openAdd() = _state.update { it.copy(sheet = Sheet.Add(Draft())) }
    fun openEdit(id: String) {
        val task = _state.value.tasks.firstOrNull { it.id == id } ?: return
        val due = task.dueAt
        _state.update {
            it.copy(
                sheet = Sheet.Edit(
                    Draft(
                        id = task.id,
                        title = task.title,
                        notes = task.notes,
                        projectId = task.projectId,
                        tagIds = task.tagIds,
                        priority = task.priority,
                        dueAt = due,
                        links = task.links,
                        dpMonth = monthStart(due ?: System.currentTimeMillis()),
                        dpDay = due?.let(::startOfDay),
                        dpHour = due?.let { com.lazasons.desktoptodo.domain.zoned(it).hour.toString().padStart(2, '0') } ?: "18",
                        dpMinute = due?.let { com.lazasons.desktoptodo.domain.zoned(it).minute.toString().padStart(2, '0') } ?: "00",
                    ),
                ),
            )
        }
    }

    fun openFilter() = _state.update { it.copy(sheet = Sheet.Filter) }
    fun openManage(scope: String) = _state.update { it.copy(sheet = Sheet.Manage(scope)) }
    fun openHelp() = _state.update { it.copy(sheet = Sheet.Help) }
    fun closeSheet() = _state.update { it.copy(sheet = null) }

    fun updateDraft(block: (Draft) -> Draft) = _state.update { state ->
        val sheet = state.sheet ?: return@update state
        val draft = draftOf(sheet) ?: return@update state
        state.copy(sheet = withDraft(sheet, block(draft)))
    }

    fun toggleProject(id: String) = updateDraft { it.copy(projectId = if (it.projectId == id) null else id) }
    fun toggleTag(id: String) = updateDraft { draft ->
        val next = draft.tagIds.toMutableList()
        if (!next.remove(id)) next += id
        draft.copy(tagIds = next)
    }

    fun cyclePriority() = updateDraft { draft ->
        val order = listOf(null, "high", "med", "low")
        draft.copy(priority = order[(order.indexOf(draft.priority) + 1) % order.size])
    }

    fun pickPriority(value: String) = updateDraft { it.copy(priority = if (it.priority == value) null else value) }

    fun toggleDateChip(value: String) = _state.update { state ->
        state.copy(filters = state.filters.copy(date = if (state.filters.date == value) null else value))
    }

    fun toggleFilterSet(kind: String, id: String) = _state.update { state ->
        val f = state.filters
        state.copy(
            filters = when (kind) {
                "proj" -> f.copy(projects = f.projects.toggle(id))
                "tag" -> f.copy(tags = f.tags.toggle(id))
                else -> f.copy(priorities = f.priorities.toggle(id))
            },
        )
    }

    fun clearFilters() = _state.update { it.copy(filters = Filters()) }
    fun clearFilterKey(key: String, value: String?) = _state.update { state ->
        val f = state.filters
        state.copy(
            filters = when (key) {
                "date" -> f.copy(date = null)
                "kw" -> f.copy(keyword = "")
                "proj" -> f.copy(projects = f.projects - value.orEmpty())
                "tag" -> f.copy(tags = f.tags - value.orEmpty())
                else -> f.copy(priorities = f.priorities - value.orEmpty())
            },
        )
    }

    fun submitAdd() {
        val state = _state.value
        val draft = (state.sheet as? Sheet.Add)?.draft ?: return
        val now = System.currentTimeMillis()
        val parsed = Logic.parseQuick(draft.title, state.tags, now)
        val title = parsed.title.ifBlank { draft.title.trim() }
        if (title.isBlank()) {
            toast("先写点内容再添加")
            return
        }
        val listKey = visibleListKey(state)
        var projectId = draft.projectId
        var tagIds = (draft.tagIds + parsed.tagIds).distinct()
        var dueAt = draft.dueAt ?: parsed.dueAt
        if (dueAt == null && listKey == "today") dueAt = atTime(now, 18, 0)
        if (dueAt == null && listKey == "upcoming") dueAt = atTime(addDays(now, 1), 18, 0)
        if (projectId == null && listKey?.startsWith("proj:") == true) {
            projectId = listKey.removePrefix("proj:")
        }
        if (listKey?.startsWith("tag:") == true) {
            val tagId = listKey.removePrefix("tag:")
            if (tagId !in tagIds) tagIds = tagIds + tagId
        }
        val task = Task(
            id = Repo.newId("task"),
            title = title,
            notes = draft.notes,
            projectId = projectId,
            tagIds = tagIds,
            priority = draft.priority ?: parsed.priority,
            dueAt = dueAt,
            links = draft.links,
            createdAt = now,
        )
        val hidden = state.tab == Tab.Done || state.tab == Tab.Settings
        viewModelScope.launch {
            repo.saveTask(task)
            closeSheet()
            if (hidden) showTaskList(task, now)
            toast("已添加「${task.title.take(12)}」")
        }
    }

    /** 正在看的任务列表。设置页和视图目录本身不是一张清单。 */
    private fun visibleListKey(state: UiState): String? = when {
        state.tab == Tab.Done -> "done"
        state.viewKey != null -> state.viewKey
        state.tab == Tab.Today -> "today"
        else -> null
    }

    /** 已完成和设置页看不到新的未完成任务，改打开它真正所在的清单。 */
    private fun showTaskList(task: Task, now: Long) {
        when {
            task.dueAt != null && (sameDay(task.dueAt, now) || Logic.isOverdue(task, now)) -> selectTab(Tab.Today)
            task.projectId != null -> openView("proj:${task.projectId}")
            Logic.inView(task, "upcoming", now) -> openView("upcoming")
            task.tagIds.isNotEmpty() -> openView("tag:${task.tagIds.first()}")
            else -> openView("inbox")
        }
    }

    fun saveEdit() {
        val draft = (_state.value.sheet as? Sheet.Edit)?.draft ?: return
        val id = draft.id ?: return
        val current = _state.value.tasks.firstOrNull { it.id == id } ?: return
        if (draft.title.isBlank()) {
            toast("标题不能为空")
            return
        }
        viewModelScope.launch {
            repo.saveTask(
                current.copy(
                    title = draft.title.trim(),
                    notes = draft.notes,
                    projectId = draft.projectId,
                    tagIds = draft.tagIds,
                    priority = draft.priority,
                    dueAt = draft.dueAt,
                    links = draft.links,
                ),
            )
            closeSheet()
            toast("已保存")
        }
    }

    fun addLink() {
        val draft = draftOf(_state.value.sheet) ?: return
        val url = draft.linkDraft.trim()
        if (url.isEmpty()) return
        if (!url.matches(Regex("^(https?://|/|file://).*", RegexOption.IGNORE_CASE))) {
            toast("无法识别的链接地址")
            return
        }
        val kind = when {
            url.startsWith("http", true) -> "web"
            url.endsWith("/") -> "folder"
            else -> "file"
        }
        val title = if (kind == "web") url.replace(Regex("^https?://"), "").take(44) else url.trim('/').substringAfterLast('/')
        updateDraft {
            it.copy(
                links = it.links + Link(Repo.newId("lk"), kind, title.ifBlank { url }, url),
                linkDraft = "",
            )
        }
    }

    fun deleteLink(id: String) = updateDraft { it.copy(links = it.links.filterNot { link -> link.id == id }) }

    fun confirmDue() {
        val draft = draftOf(_state.value.sheet) ?: return
        val day = draft.dpDay ?: draft.dueAt?.let(::startOfDay)
        if (day == null) {
            toast("先选择日期")
            return
        }
        val hour = draft.dpHour.toIntOrNull()
        val minute = draft.dpMinute.toIntOrNull()
        if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59) {
            toast("时间无效")
            return
        }
        val at = atTime(day, hour, minute)
        if (at < System.currentTimeMillis()) {
            toast("不能选择当前时间之前")
            return
        }
        updateDraft { it.copy(dueAt = at, dpOpen = false, dpDay = startOfDay(at)) }
    }

    fun clearDue() = updateDraft { it.copy(dueAt = null, dpDay = null, dpOpen = false) }

    fun toggleDone(id: String) {
        val task = _state.value.tasks.firstOrNull { it.id == id } ?: return
        val done = !task.done
        viewModelScope.launch {
            repo.saveTask(task.copy(done = done, doneAt = if (done) System.currentTimeMillis() else null))
        }
    }

    fun askDeleteTask(id: String) {
        val task = _state.value.tasks.firstOrNull { it.id == id } ?: return
        _state.update {
            it.copy(
                sheet = Sheet.Confirm(
                    "task", id, "删除任务", "确定删除「${task.title}」？", "删除后可以撤销。", "删除",
                ),
            )
        }
    }

    fun deleteFromSwipe(id: String) = removeTask(id)

    fun askDeleteProject(id: String) = askDeleteMeta("project", id)
    fun askDeleteTag(id: String) = askDeleteMeta("tag", id)

    fun confirm() {
        val sheet = _state.value.sheet as? Sheet.Confirm ?: return
        when (sheet.kind) {
            "task" -> removeTask(sheet.id)
            "project" -> removeProject(sheet.id)
            "tag" -> removeTag(sheet.id)
            "reset" -> viewModelScope.launch {
                repo.reset()
                _state.update { it.copy(sheet = null, tab = Tab.Today, viewKey = null) }
                toast("已恢复演示数据")
            }
        }
        if (sheet.kind != "reset") closeSheet()
    }

    fun askReset() = _state.update {
        it.copy(sheet = Sheet.Confirm("reset", "", "重置演示数据", "恢复初始演示任务？", "当前修改会被清空。", "重置"))
    }

    fun undo() {
        val item = undo ?: return
        undo = null
        viewModelScope.launch {
            when (item) {
                is Undo.TaskItem -> repo.saveTask(item.task)
                is Undo.ProjectItem -> {
                    repo.saveProject(item.project)
                    item.tasks.forEach { repo.saveTask(it) }
                }
                is Undo.TagItem -> {
                    repo.saveTag(item.tag)
                    item.tasks.forEach { repo.saveTask(it) }
                }
            }
            _state.update { it.copy(toast = null) }
        }
    }

    fun dismissToast(id: Long) = _state.update { if (it.toast?.id == id) it.copy(toast = null) else it }

    fun note(text: String) = toast(text)

    fun syncServerUrl(): String = SyncConfig.serverUrl(getApplication())

    fun syncTokenSaved(): Boolean = SyncConfig.hasToken(getApplication())

    fun saveSync(serverUrl: String, token: String) {
        val error = SyncConfig.save(getApplication(), serverUrl, token)
        note(error ?: "已保存同步配置")
    }

    fun syncNow() {
        if (_state.value.syncing) return
        viewModelScope.launch {
            if (SyncConfig.load(getApplication()) == null) {
                note("还没有配置同步")
                return@launch
            }
            _state.update { it.copy(syncing = true) }
            val result = withContext(Dispatchers.IO) {
                runCatching { SyncClient(getApplication()).syncOnce() }
            }
            val last = SyncConfig.lastOk(getApplication())
            _state.update { it.copy(syncing = false, lastSyncAt = last) }
            result.onSuccess { note("已同步") }.onFailure { note(it.message ?: "同步失败") }
        }
    }

    fun renameProject(id: String, name: String) = rename("project", id, name)
    fun renameTag(id: String, name: String) = rename("tag", id, name)

    fun addProject(name: String) = addMeta("project", name)
    fun addTag(name: String) = addMeta("tag", name)

    fun setSetting(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        _state.update { it.copy(settings = readSettings()) }
        if (key == "notify" || key == "sound") {
            viewModelScope.launch { ReminderScheduler.refresh(getApplication()) }
        }
    }

    fun export() {
        viewModelScope.launch {
            val (tasks, projects, tags) = repo.snapshot()
            val json = JSONObject()
                .put("tasks", JSONArray().apply { tasks.forEach { put(taskJson(it)) } })
                .put("projects", JSONArray().apply { projects.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)) } })
                .put("tags", JSONArray().apply { tags.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) } })
                .toString(2)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "桌面待办备份")
                putExtra(Intent.EXTRA_TEXT, json)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(Intent.createChooser(send, "导出数据").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun removeTask(id: String) {
        val task = _state.value.tasks.firstOrNull { it.id == id } ?: return
        undo = Undo.TaskItem(task)
        viewModelScope.launch {
            repo.deleteTask(id)
            toast("已删除「${task.title.take(12)}」", undo = true)
        }
    }

    private fun removeProject(id: String) {
        val project = _state.value.projects.firstOrNull { it.id == id } ?: return
        val affected = _state.value.tasks.filter { it.projectId == id }
        undo = Undo.ProjectItem(project, affected)
        viewModelScope.launch {
            repo.deleteProject(id)
            if (_state.value.viewKey == "proj:$id") _state.update { it.copy(viewKey = null, tab = Tab.Today) }
            toast("已删除「${project.name}」", undo = true)
        }
    }

    private fun removeTag(id: String) {
        val tag = _state.value.tags.firstOrNull { it.id == id } ?: return
        val affected = _state.value.tasks.filter { id in it.tagIds }
        undo = Undo.TagItem(tag, affected)
        viewModelScope.launch {
            repo.deleteTag(id)
            if (_state.value.viewKey == "tag:$id") _state.update { it.copy(viewKey = null, tab = Tab.Today) }
            toast("已删除「${tag.name}」", undo = true)
        }
    }

    private fun askDeleteMeta(kind: String, id: String) {
        val state = _state.value
        val name = if (kind == "project") state.projects.firstOrNull { it.id == id }?.name else state.tags.firstOrNull { it.id == id }?.name
        if (name == null) return
        val count = state.tasks.count { if (kind == "project") it.projectId == id else id in it.tagIds }
        if (count == 0) {
            if (kind == "project") removeProject(id) else removeTag(id)
            return
        }
        _state.update {
            it.copy(
                sheet = Sheet.Confirm(
                    kind, id, if (kind == "project") "删除项目" else "删除标签",
                    "「$name」关联 $count 项任务，确定删除？",
                    if (kind == "project") "任务会保留并变为「无项目」。" else "标签会从任务上移除，任务保留。",
                    "删除",
                ),
            )
        }
    }

    private fun rename(kind: String, id: String, raw: String) {
        val name = raw.trim()
        if (name.isEmpty()) {
            toast("名称不能为空")
            return
        }
        val state = _state.value
        val dup = if (kind == "project") state.projects.any { it.name == name && it.id != id } else state.tags.any { it.name == name && it.id != id }
        if (dup) {
            toast(if (kind == "project") "已有同名项目" else "已有同名标签")
            return
        }
        viewModelScope.launch {
            if (kind == "project") {
                val item = state.projects.first { it.id == id }
                repo.saveProject(item.copy(name = name))
            } else {
                repo.saveTag(Tag(id, name))
            }
        }
    }

    private fun addMeta(kind: String, raw: String) {
        val name = raw.trim()
        if (name.isEmpty()) {
            toast("名称不能为空")
            return
        }
        val state = _state.value
        if (kind == "project" && state.projects.any { it.name == name } || kind == "tag" && state.tags.any { it.name == name }) {
            toast(if (kind == "project") "已有同名项目" else "已有同名标签")
            return
        }
        viewModelScope.launch {
            if (kind == "project") {
                val palette = listOf(0xFF6E8FB8, 0xFFC9A227, 0xFF7F9A6D, 0xFFB98A8A, 0xFF8A7FB9)
                repo.saveProject(Project(Repo.newId("p"), name, palette[state.projects.size % palette.size]))
            } else {
                repo.saveTag(Tag(Repo.newId("t"), name))
            }
        }
    }

    private fun toast(text: String, undo: Boolean = false) = _state.update { it.copy(toast = ToastMsg(text, undo)) }

    private fun readSettings() = Settings(
        notify = prefs.getBoolean("notify", true),
        sound = prefs.getBoolean("sound", false),
        haptics = prefs.getBoolean("haptics", true),
    )

    private fun draftOf(sheet: Sheet?) = when (sheet) {
        is Sheet.Add -> sheet.draft
        is Sheet.Edit -> sheet.draft
        else -> null
    }

    private fun withDraft(sheet: Sheet?, draft: Draft): Sheet? = when (sheet) {
        is Sheet.Add -> sheet.copy(draft = draft)
        is Sheet.Edit -> sheet.copy(draft = draft)
        else -> sheet
    }

    private fun taskJson(task: Task) = JSONObject()
        .put("id", task.id)
        .put("title", task.title)
        .put("notes", task.notes)
        .put("projectId", task.projectId)
        .put("tagIds", JSONArray(task.tagIds))
        .put("priority", task.priority)
        .put("dueAt", task.dueAt)
        .put("done", task.done)
        .put("links", JSONArray().apply {
            task.links.forEach { put(JSONObject().put("title", it.title).put("url", it.url).put("kind", it.kind)) }
        })
}

private fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id
