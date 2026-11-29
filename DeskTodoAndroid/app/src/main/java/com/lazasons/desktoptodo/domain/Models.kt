package com.lazasons.desktoptodo.domain

data class Link(
    val id: String,
    val kind: String,
    val title: String,
    val url: String,
)

data class Task(
    val id: String,
    val title: String,
    val notes: String = "",
    val projectId: String? = null,
    val tagIds: List<String> = emptyList(),
    val priority: String? = null,
    val dueAt: Long? = null,
    val links: List<Link> = emptyList(),
    val done: Boolean = false,
    val doneAt: Long? = null,
    val createdAt: Long = 0L,
)

data class Project(val id: String, val name: String, val color: Long)
data class Tag(val id: String, val name: String)

data class Filters(
    val date: String? = null,
    val projects: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val priorities: Set<String> = emptySet(),
    val keyword: String = "",
) {
    fun count(): Int =
        (if (date != null) 1 else 0) + projects.size + tags.size + priorities.size + if (keyword.isNotBlank()) 1 else 0
}

data class ParsedInput(
    val title: String,
    val dueAt: Long?,
    val tagIds: List<String>,
    val priority: String?,
)

enum class ViewKey { Today, Inbox, Overdue, Upcoming, Done }

object Logic {
    fun isOverdue(task: Task, now: Long): Boolean =
        task.dueAt != null && !task.done && task.dueAt < now

    fun inView(task: Task, key: String, now: Long): Boolean = when {
        key == "today" -> task.dueAt != null && (sameDay(task.dueAt, now) || isOverdue(task, now))
        key == "inbox" -> task.dueAt == null && task.projectId == null
        key == "overdue" -> isOverdue(task, now)
        key == "upcoming" -> task.dueAt != null && !task.done && startOfDay(task.dueAt) > startOfDay(now)
        key == "done" -> task.done
        key.startsWith("proj:") -> task.projectId == key.removePrefix("proj:")
        key.startsWith("tag:") -> task.tagIds.contains(key.removePrefix("tag:"))
        else -> false
    }

    fun applyFilters(tasks: List<Task>, filters: Filters, now: Long): List<Task> = tasks.filter { task ->
        val due = task.dueAt
        val dateOk = when (filters.date) {
            null -> true
            "today" -> due != null && sameDay(due, now)
            "tomorrow" -> due != null && sameDay(due, addDays(now, 1))
            "week" -> due != null && startOfDay(due) >= startOfDay(now) && startOfDay(due) <= startOfDay(addDays(now, 7))
            "overdue" -> isOverdue(task, now)
            else -> true
        }
        dateOk &&
            (filters.projects.isEmpty() || task.projectId in filters.projects) &&
            (filters.tags.isEmpty() || filters.tags.any { it in task.tagIds }) &&
            (filters.priorities.isEmpty() || task.priority in filters.priorities) &&
            (filters.keyword.isBlank() || (task.title + " " + task.notes).contains(filters.keyword, ignoreCase = true))
    }

    fun sortTasks(tasks: List<Task>): List<Task> = tasks.sortedWith(
        compareBy<Task> { it.done }
            .thenByDescending { if (it.done) it.doneAt ?: 0L else 0L }
            .thenBy { if (!it.done && it.dueAt != null) it.dueAt else Long.MAX_VALUE }
            .thenBy { if (!it.done && it.dueAt == null) 0 else 1 }
            .thenBy { it.createdAt },
    )

    fun parseQuick(text: String, tags: List<Tag>, now: Long): ParsedInput {
        var rest = text
        var dayOffset: Int? = null
        val day = Regex("""(?:^|\s)(今天|明天|后天)(?=\s|$)""")
        day.find(rest)?.let { match ->
            dayOffset = mapOf("今天" to 0, "明天" to 1, "后天" to 2)[match.groupValues[1]]
            rest = rest.replaceRange(match.range, " ")
        }
        var hour: Int? = null
        var minute = 0
        val time = Regex("""(?:^|\s)(\d{1,2}):(\d{2})(?=\s|$)""")
        time.find(rest)?.let { match ->
            hour = match.groupValues[1].toIntOrNull()
            minute = match.groupValues[2].toIntOrNull() ?: 0
            rest = rest.replaceRange(match.range, " ")
        }
        val foundTags = mutableListOf<String>()
        val tagRe = Regex("""(?:^|\s)#([^\s#]+)""")
        while (true) {
            val m = tagRe.find(rest) ?: break
            val name = m.groupValues[1]
            tags.firstOrNull { it.name == name }?.let { foundTags += it.id }
            rest = rest.replaceRange(m.range, " ")
        }
        var priority: String? = null
        val prio = Regex("""(?:^|\s)!(高|中|低)(?=\s|$)""")
        prio.find(rest)?.let { match ->
            priority = mapOf("高" to "high", "中" to "med", "低" to "low")[match.groupValues[1]]
            rest = rest.replaceRange(match.range, " ")
        }
        val due = if (dayOffset != null || hour != null) {
            val base = addDays(now, dayOffset ?: 0)
            atTime(base, hour ?: 18, minute.coerceIn(0, 59))
        } else {
            null
        }
        return ParsedInput(rest.replace(Regex("\\s+"), " ").trim(), due, foundTags.distinct(), priority)
    }

    fun gapText(ms: Long): String {
        val mins = (ms / 60000L).coerceAtLeast(1)
        if (mins < 60) return "$mins 分钟"
        val hours = mins / 60
        if (hours < 24) return "$hours 小时"
        return "${hours / 24} 天"
    }

    fun dueLabel(task: Task, now: Long): Pair<String, Boolean> {
        val due = task.dueAt ?: return "无日期" to false
        val whenText = when {
            sameDay(due, now) -> "今天 ${hm(due)}"
            sameDay(due, addDays(now, 1)) -> "明天 ${hm(due)}"
            else -> "${md(due)} ${hm(due)}"
        }
        return if (isOverdue(task, now)) "$whenText · 已逾期 ${gapText(now - due)}" to true else whenText to false
    }
}
