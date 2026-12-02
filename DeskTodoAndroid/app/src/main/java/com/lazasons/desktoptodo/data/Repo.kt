package com.lazasons.desktoptodo.data

import android.content.Context
import com.lazasons.desktoptodo.domain.Link
import com.lazasons.desktoptodo.domain.Project
import com.lazasons.desktoptodo.domain.Tag
import com.lazasons.desktoptodo.domain.Task
import com.lazasons.desktoptodo.domain.addDays
import com.lazasons.desktoptodo.domain.atTime
import com.lazasons.desktoptodo.notify.ReminderScheduler
import androidx.glance.appwidget.updateAll
import com.lazasons.desktoptodo.widget.TodayWidget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class Repo private constructor(private val app: Context) {
    private val dao = AppDb.get(app).dao()
    private val prefs = app.getSharedPreferences("desk_todo", Context.MODE_PRIVATE)
    private val gate = Mutex()

    val tasks: Flow<List<Task>> = dao.observeTasks().map { list -> list.map { it.toTask() } }
    val projects: Flow<List<Project>> = dao.observeProjects().map { list -> list.map { Project(it.id, it.name, it.color) } }
    val tags: Flow<List<Tag>> = dao.observeTags().map { list -> list.map { Tag(it.id, it.name) } }

    suspend fun ensureSeed() = gate.withLock {
        if (prefs.getBoolean(SEEDED, false)) return@withLock
        if (dao.taskCount() == 0) insertSeed()
        prefs.edit().putBoolean(SEEDED, true).apply()
    }

    suspend fun snapshot(): Triple<List<Task>, List<Project>, List<Tag>> =
        Triple(dao.tasks().map { it.toTask() }, dao.projects().map { Project(it.id, it.name, it.color) }, dao.tags().map { Tag(it.id, it.name) })

    suspend fun saveTask(task: Task) {
        val (now, device) = stamp()
        dao.upsertTask(task.toEntity().copy(updatedAt = now, pendingSync = 1, syncDevice = device, deletedAt = null))
        publish()
        SyncScheduler.poke(app)
    }

    suspend fun deleteTask(id: String) {
        val (now, device) = stamp()
        dao.markTaskDeleted(id, now, device)
        publish()
        SyncScheduler.poke(app)
    }

    suspend fun saveProject(project: Project) {
        val (now, device) = stamp()
        dao.upsertProject(ProjectEntity(project.id, project.name, project.color, now, null, 1, device))
        publish()
        SyncScheduler.poke(app)
    }

    suspend fun deleteProject(id: String) {
        val (now, device) = stamp()
        dao.tasks().filter { it.projectId == id }.forEach {
            dao.upsertTask(it.copy(projectId = null, updatedAt = now, pendingSync = 1, syncDevice = device))
        }
        dao.markProjectDeleted(id, now, device)
        publish()
        SyncScheduler.poke(app)
    }

    suspend fun saveTag(tag: Tag) {
        val (now, device) = stamp()
        dao.upsertTag(TagEntity(tag.id, tag.name, now, null, 1, device))
        publish()
        SyncScheduler.poke(app)
    }

    suspend fun deleteTag(id: String) {
        val (now, device) = stamp()
        dao.tasks().forEach { entity ->
            val ids = entity.tagIds.split(',').filter { it.isNotBlank() && it != id }
            if (ids.joinToString(",") != entity.tagIds) {
                dao.upsertTask(entity.copy(tagIds = ids.joinToString(","), updatedAt = now, pendingSync = 1, syncDevice = device))
            }
        }
        dao.markTagDeleted(id, now, device)
        publish()
        SyncScheduler.poke(app)
    }

    suspend fun reset() = gate.withLock {
        val now = System.currentTimeMillis()
        dao.tombstoneTasks(now)
        dao.tombstoneProjects(now)
        dao.tombstoneTags(now)
        insertSeed()
        prefs.edit().putBoolean(SEEDED, true).apply()
        publish()
    }

    private suspend fun insertSeed() {
        val (now, device) = stamp()
        seedProjects().forEach { dao.upsertProject(it.copy(updatedAt = now, pendingSync = 1, syncDevice = device)) }
        seedTags().forEach { dao.upsertTag(it.copy(updatedAt = now, pendingSync = 1, syncDevice = device)) }
        seedTasks().forEach { dao.upsertTask(it.copy(updatedAt = now, pendingSync = 1, syncDevice = device)) }
        SyncScheduler.poke(app)
    }

    private fun stamp(): Pair<Long, String> = System.currentTimeMillis() to SyncConfig.deviceId(app)

    private suspend fun publish() {
        runCatching { ReminderScheduler.refresh(app) }
        runCatching { TodayWidget().updateAll(app) }
    }

    companion object {
        private const val SEEDED = "seeded"

        @Volatile private var instance: Repo? = null

        fun get(context: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(context.applicationContext).also { instance = it }
        }

        fun newId(prefix: String): String = prefix + UUID.randomUUID().toString().replace("-", "").take(8)
    }
}

private fun TaskEntity.toTask(): Task = Task(
    id = id,
    title = title,
    notes = notes,
    projectId = projectId,
    tagIds = tagIds.split(',').filter { it.isNotBlank() },
    priority = priority,
    dueAt = dueAt,
    links = parseLinks(linksJson),
    done = done,
    doneAt = doneAt,
    createdAt = createdAt,
)

private fun Task.toEntity(): TaskEntity = TaskEntity(
    id = id,
    title = title,
    notes = notes,
    projectId = projectId,
    tagIds = tagIds.joinToString(","),
    priority = priority,
    dueAt = dueAt,
    linksJson = writeLinks(links),
    done = done,
    doneAt = doneAt,
    createdAt = createdAt,
)

private fun parseLinks(json: String): List<Link> = runCatching {
    val array = JSONArray(json)
    buildList {
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            add(Link(o.getString("id"), o.getString("kind"), o.getString("title"), o.getString("url")))
        }
    }
}.getOrDefault(emptyList())

private fun writeLinks(links: List<Link>): String = JSONArray().apply {
    links.forEach { link ->
        put(JSONObject().put("id", link.id).put("kind", link.kind).put("title", link.title).put("url", link.url))
    }
}.toString()

private fun seedProjects() = listOf(
    ProjectEntity("p1", "工作", 0xFF6E8FB8),
    ProjectEntity("p2", "个人", 0xFFC9A227),
    ProjectEntity("p3", "学习", 0xFF7F9A6D),
)

private fun seedTags() = listOf(
    TagEntity("t1", "会议"),
    TagEntity("t2", "设备"),
    TagEntity("t3", "阅读"),
)

private fun seedTasks(): List<TaskEntity> {
    val now = System.currentTimeMillis()
    fun t(title: String, day: Int?, hour: Int, minute: Int, project: String?, tags: String, prio: String?, done: Boolean, links: String = "[]") =
        TaskEntity(
            id = Repo.newId("task"),
            title = title,
            notes = "",
            projectId = project,
            tagIds = tags,
            priority = prio,
            dueAt = if (day == null) null else atTime(addDays(now, day), hour, minute),
            linksJson = links,
            done = done,
            doneAt = if (done) atTime(addDays(now, day ?: 0), hour, minute) else null,
            createdAt = now,
        )
    val log = writeLinks(listOf(Link(Repo.newId("lk"), "web", "构建日志 · CI", "https://ci.example.com/build/1024")))
    val proposal = writeLinks(listOf(Link(Repo.newId("lk"), "web", "提案 v2.1 · 仓库", "https://github.com/zzj123github/desktop-todo")))
    val motion = writeLinks(listOf(Link(Repo.newId("lk"), "web", "Material motion", "https://m3.material.io/styles/motion/overview")))
    return listOf(
        t("晨间站会", 0, 9, 30, "p1", "t1", null, true),
        t("给房东回电话", -1, 18, 0, "p2", "", "med", false),
        t("修复打包脚本签名报错", 0, 8, 0, "p1", "t2", "high", false, log),
        t("评审 Android 原型提案", 0, 14, 0, "p1", "t1", "high", false, proposal),
        t("健身房 45 分钟", 0, 18, 30, "p2", "", null, false),
        t("读《设计中的设计》30 页", 0, 21, 0, "p3", "t3", "low", false),
        t("写周报", 1, 9, 0, "p1", "", null, false),
        t("牙医复诊", 1, 15, 0, "p2", "", "med", false),
        t("整理读书笔记", 2, 10, 0, "p3", "t3", null, false),
        t("研究 Compose 动效", null, 0, 0, "p3", "", null, false, motion),
        t("买猫粮", null, 0, 0, null, "", null, false),
        t("提交报销单", -1, 16, 0, "p1", "", null, true),
    )
}
