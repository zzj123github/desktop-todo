package com.lazasons.desktoptodo.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

private val zone: ZoneId get() = ZoneId.systemDefault()

fun zoned(epoch: Long): ZonedDateTime = Instant.ofEpochMilli(epoch).atZone(zone)

fun startOfDay(epoch: Long): Long = zoned(epoch).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

fun sameDay(a: Long, b: Long): Boolean = zoned(a).toLocalDate() == zoned(b).toLocalDate()

fun addDays(epoch: Long, days: Int): Long = zoned(epoch).plusDays(days.toLong()).toInstant().toEpochMilli()

fun atTime(epoch: Long, hour: Int, minute: Int): Long =
    zoned(epoch).withHour(hour.coerceIn(0, 23)).withMinute(minute.coerceIn(0, 59)).withSecond(0).withNano(0)
        .toInstant().toEpochMilli()

fun hm(epoch: Long): String {
    val z = zoned(epoch)
    return "%02d:%02d".format(z.hour, z.minute)
}

fun md(epoch: Long): String {
    val z = zoned(epoch)
    return "${z.monthValue}月${z.dayOfMonth}日"
}

fun weekday(epoch: Long): String = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[zoned(epoch).dayOfWeek.value - 1]

fun monthStart(epoch: Long): Long = zoned(epoch).withDayOfMonth(1).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

fun shiftMonth(epoch: Long, delta: Int): Long =
    zoned(epoch).withDayOfMonth(1).plusMonths(delta.toLong()).toInstant().toEpochMilli()
