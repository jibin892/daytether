package com.personalhealth.core.domain

import com.personalhealth.core.model.*
import kotlinx.datetime.TimeZone

data class WorkWindow(val start: Long, val end: Long, val shiftDay: String, val endsAtBedtime: Boolean = false,
    val nextBedtime: Long? = null) {
    fun contains(at: Long) = at in start until end
}

private data class RestWindow(val bed: Long, val wake: Long)

private fun Plan.restWindows(from: Long, until: Long, zone: TimeZone): List<RestWindow> {
    if (!workBreak.followSleep) return emptyList()
    val self = people.firstOrNull { it.role == Role.SELF } ?: return emptyList()
    val personal = routines.filter { !it.archived && it.person == self.id && it.kind in setOf(Kind.SLEEP, Kind.WAKE) }
    val firstDay = shiftDay(localTime(from, zone).date.toString(), -1)
    val lastDay = shiftDay(localTime(until, zone).date.toString(), 1)
    val lower = timeOn(firstDay, 0, zone)
    val upper = timeOn(shiftDay(lastDay, 1), 0, zone)
    val logs = records.filter { it.person == self.id && (it.kind == Kind.WAKE || it.kind == Kind.SLEEP) }
    val wakes = wakeTimes.filter { (key, at) -> key.startsWith(self.id + "@") && at in lower until upper }.values.toMutableSet()
    val beds = mutableSetOf<Long>()
    for (entry in logs.filter { it.outcome == Outcome.DONE && it.at in lower until upper }) {
        if (entry.kind == Kind.WAKE) wakes += entry.at else if (entry.bedtimeLogged) beds += entry.at
    }
    if (personal.isEmpty() && beds.isEmpty() && wakes.isEmpty()) return emptyList()
    val logged = logs.associateBy { it.key }
    val schedule = copy(routines = personal)
    var day = firstDay
    while (day <= lastDay) {
        for (due in dueForDay(schedule, day, zone)) {
            val entry = logged[due.key]
            if (entry?.outcome == Outcome.SKIPPED) continue
            if (due.routine.kind == Kind.WAKE) wakes += entry?.at ?: wakeTimes[self.id + "@" + day] ?: due.millis
            else beds += if (entry?.bedtimeLogged == true) entry.at else due.millis
        }
        day = shiftDay(day, 1)
    }
    val orderedWakes = wakes.sorted()
    val wakeMinute = (workBreak.fallbackWake ?: prefs.quietEnd).coerceIn(0, 1439)
    val rest = beds.map { bed ->
        val date = localTime(bed, zone).date.toString()
        val nextWake = orderedWakes.firstOrNull { it > bed && it - bed <= 25 * 3_600_000L }
        val fallback = timeOn(date, wakeMinute, zone)
        RestWindow(bed, nextWake ?: if (fallback > bed) fallback else timeOn(shiftDay(date, 1), wakeMinute, zone))
    }.toMutableList()
    // A wake-only plan gives the morning a start even when no bedtime was entered.
    if (personal.none { it.kind == Kind.SLEEP }) {
        for (wake in orderedWakes.distinctBy { localTime(it, zone).date }) {
            if (rest.none { wake in it.bed..it.wake }) rest += RestWindow(timeOn(localTime(wake, zone).date.toString(), 0, zone), wake)
        }
    }
    return rest.sortedBy { it.bed }
}

/** Work periods in local calendar time, split wherever the member plans to sleep. */
fun Plan.workWindows(from: Long, zone: TimeZone = TimeZone.currentSystemDefault(), daysAhead: Int = 8): List<WorkWindow> {
    val work = workBreak
    if (work.anchor <= 0 || work.everyMinutes !in breakIntervals) return emptyList()
    val hours = work.hours
    val raw = if (hours == null) {
        if (work.lengthHours !in workDurations || work.endsAt < from || work.endsAt - work.anchor !in 1..work.lengthHours * 3_600_000L)
            return emptyList()
        listOf(WorkWindow(work.anchor, work.endsAt, localTime(work.anchor, zone).date.toString()))
    } else {
        if (!hours.valid) return emptyList()
        val date = localTime(from, zone).date.toString()
        (-1..daysAhead).mapNotNull { offset ->
            val day = shiftDay(date, offset)
            if (weekday(day) !in hours.days || day == work.skippedShift) return@mapNotNull null
            val start = maxOf(work.anchor, timeOn(day, hours.startMinute, zone))
            val end = timeOn(if (hours.endMinute < hours.startMinute) shiftDay(day, 1) else day, hours.endMinute, zone)
            if (end >= from && start < end) WorkWindow(start, end, day) else null
        }
    }
    if (raw.isEmpty()) return emptyList()
    val rest = restWindows(raw.first().start, raw.last().end, zone)
    return buildList {
        for (slot in raw) {
            var start = slot.start
            for (sleep in rest) {
                if (sleep.bed > slot.end) break
                if (sleep.wake <= start) continue
                if (sleep.bed > start) add(slot.copy(start = start, end = sleep.bed, endsAtBedtime = true))
                start = maxOf(start, sleep.wake)
                if (start >= slot.end) break
            }
            if (start < slot.end) add(slot.copy(start = start, nextBedtime = rest.firstOrNull { it.bed >= slot.end }?.bed))
        }
    }.filter { it.end >= from }
}

fun Plan.takeWorkBreak(at: Long): WorkBreak =
    if (workWindows(at, daysAhead = 0).any { it.contains(at) }) workBreak.copy(anchor = at) else workBreak

fun Plan.endWorkSession(at: Long): WorkBreak {
    if (workBreak.hours == null) return workBreak.end()
    val current = workWindows(at, daysAhead = 0).firstOrNull { it.contains(at) } ?: return workBreak
    return workBreak.copy(skippedShift = current.shiftDay)
}
