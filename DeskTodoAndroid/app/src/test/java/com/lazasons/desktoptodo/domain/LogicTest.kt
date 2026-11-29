package com.lazasons.desktoptodo.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class LogicTest {
    private val now: Long = ZonedDateTime.now().withHour(15).withMinute(0).withSecond(0).withNano(0).toInstant().toEpochMilli()
    private val tags = listOf(Tag("t1", "会议"), Tag("t2", "设备"))

    private fun task(title: String, due: Long? = null, done: Boolean = false, projectId: String? = null) = Task(
        id = title,
        title = title,
        projectId = projectId,
        dueAt = due,
        done = done,
        createdAt = now,
    )

    @Test
    fun sameDayPastTimeIsOverdue() {
        val due = atTime(now, 9, 0)
        assertTrue(Logic.isOverdue(task("a", due), now))
        assertTrue(Logic.inView(task("a", due), "today", now))
    }

    @Test
    fun doneTaskIsNotOverdue() {
        val due = atTime(addDays(now, -1), 9, 0)
        val done = task("a", due, done = true)
        assertFalse(Logic.isOverdue(done, now))
        assertFalse(Logic.inView(done, "today", now))
        assertTrue(Logic.inView(done, "done", now))
    }

    @Test
    fun inboxIsUndatedAndUnassigned() {
        assertTrue(Logic.inView(task("loose"), "inbox", now))
        assertFalse(Logic.inView(task("has", projectId = "p1"), "inbox", now))
        assertFalse(Logic.inView(task("dated", atTime(now, 18, 0)), "inbox", now))
    }

    @Test
    fun upcomingExcludesToday() {
        val tomorrow = atTime(addDays(now, 1), 9, 0)
        assertTrue(Logic.inView(task("tmr", tomorrow), "upcoming", now))
        assertFalse(Logic.inView(task("today", atTime(now, 18, 0)), "upcoming", now))
    }

    @Test
    fun parseNaturalLanguage() {
        val parsed = Logic.parseQuick("明天 9:00 写周报 #会议 !高", tags, now)
        assertEquals("写周报", parsed.title)
        assertEquals("high", parsed.priority)
        assertEquals(listOf("t1"), parsed.tagIds)
        assertEquals(atTime(addDays(now, 1), 9, 0), parsed.dueAt)
    }

    @Test
    fun dayOnlyDefaultsToEighteen() {
        val parsed = Logic.parseQuick("后天 交稿", tags, now)
        assertEquals("交稿", parsed.title)
        assertEquals(atTime(addDays(now, 2), 18, 0), parsed.dueAt)
    }
}
