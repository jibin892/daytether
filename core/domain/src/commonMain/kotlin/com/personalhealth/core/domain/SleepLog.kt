package com.personalhealth.core.domain

import com.personalhealth.core.model.*
import kotlinx.datetime.TimeZone

data class SleepPeriod(val bedtime: Long?, val wake: Long?, val activity: BedtimeActivity? = null) {
    val minutes: Long? get() = if (bedtime != null && wake != null) (wake - bedtime) / 60_000 else null
}

/** Store only the latest foreground entry for a personal bedtime, including entries after midnight. */
fun Plan.noteBedtimeOpen(at: Long, zone: TimeZone = TimeZone.currentSystemDefault()): Plan {
    if (!prefs.noteBedtimeOpens) return this
    val self = people.firstOrNull { it.role == Role.SELF } ?: return this
    val nights = routines.filter { !it.archived && it.person == self.id && it.kind == Kind.SLEEP }
    if (nights.isEmpty()) return this
    val date = localTime(at, zone).date.toString()
    val schedule = copy(routines = nights)
    val recentBeds = listOf(shiftDay(date, -1), date).flatMap { dueForDay(schedule, it, zone) }
    val loggedBeds = records.filter { it.person == self.id && it.kind == Kind.SLEEP && it.bedtimeLogged &&
        it.outcome == Outcome.DONE && at - it.at in 0 until 24 * 3_600_000L }
    val lastLog = loggedBeds.maxByOrNull { it.at }
    val planned = recentBeds.lastOrNull { it.millis <= at }
    val useLog = lastLog != null && (planned == null || lastLog.key == planned.key || lastLog.at >= planned.millis) &&
        nights.any { it.id == lastLog.routineId }
    val key = if (useLog) lastLog!!.key else planned?.key ?: return this
    if (records.any { it.key == key && it.outcome == Outcome.SKIPPED }) return this
    val start = if (useLog) lastLog!!.at else planned!!.millis
    val scheduledAt = recentBeds.firstOrNull { it.key == key }?.millis ?: start
    if (at < start || at - start >= 24 * 3_600_000L) return this
    if (wakeTimes.any { (key, t) -> key.startsWith(self.id + "@") && t in start..at } ||
        records.any { it.person == self.id && it.kind == Kind.WAKE && it.outcome == Outcome.DONE && it.at in start..at }) return this
    val wakes = copy(routines = routines.filter { !it.archived && it.person == self.id && it.kind == Kind.WAKE })
    val scheduledWake = wakes.upcomingRoutines(start + 1, 1, zone).firstOrNull()?.millis
        ?.takeIf { it - start <= 24 * 3_600_000L }
    if (at >= (scheduledWake ?: (start + 12 * 3_600_000L))) return this
    val previous = bedtimeActivity[key]
    if (previous != null && previous.lastOpen / 60_000L >= at / 60_000L) return this
    return copy(bedtimeActivity = bedtimeActivity + (key to BedtimeActivity(self.id, scheduledAt, at)))
}

/** Preserve reported bedtimes and wake-ups. An app open is a separate observation. */
fun Plan.sleepPeriods(person: String): List<SleepPeriod> {
    val entries = records.filter { it.person == person && it.outcome == Outcome.DONE }
    val bedtimes = entries.filter { it.bedtimeLogged && it.kind == Kind.SLEEP }.map { it.at }.distinct()
    val wakeups = (entries.filter { it.kind == Kind.WAKE }.map { it.at } +
        wakeTimes.filterKeys { it.startsWith("$person@") }.values).distinct()
    val marks = (bedtimes.map { it to true } + wakeups.map { it to false })
        .sortedWith(compareBy<Pair<Long, Boolean>> { it.first }.thenBy { it.second })
    val periods = mutableListOf<SleepPeriod>()
    var start: Long? = null
    for ((time, isBedtime) in marks) {
        val bed = start
        if (isBedtime) {
            if (bed != null) periods += SleepPeriod(bed, null)
            start = time
        } else {
            if (bed != null && time > bed && today(time) <= shiftDay(today(bed), 1)) {
                periods += SleepPeriod(bed, time)
            } else {
                if (bed != null) periods += SleepPeriod(bed, null)
                periods += SleepPeriod(null, time)
            }
            start = null
        }
    }
    if (start != null) periods += SleepPeriod(start, null)
    val bedsByKey = entries.filter { it.bedtimeLogged }.associateBy { it.key }
    for ((key, activity) in bedtimeActivity.entries.sortedByDescending { it.value.lastOpen }) {
        if (activity.person != person) continue
        val actual = bedsByKey[key]?.at
        val index = if (actual != null) periods.indexOfFirst { it.bedtime == actual }
        else periods.indexOfFirst { period ->
            val wake = period.wake
            period.activity == null && period.bedtime == null && wake != null &&
                wake >= activity.lastOpen && wake - activity.planned <= 24 * 3_600_000L
        }
        if (index < 0) periods += SleepPeriod(null, null, activity)
        else periods[index] = periods[index].copy(activity = activity)
    }
    return periods.sortedByDescending { maxOf(it.bedtime ?: 0, it.wake ?: 0, it.activity?.lastOpen ?: 0) }
}

/** Correcting a wake record must also retract a wake-up anchor created by that record. */
fun Plan.withoutRecord(entry: Entry): Plan {
    val kept = records - entry
    val key = entry.person + "@" + today(entry.at)
    if (entry.kind != Kind.WAKE || entry.outcome != Outcome.DONE || wakeTimes[key] != entry.at)
        return copy(records = kept)
    val previous = kept.filter { it.kind == Kind.WAKE && it.outcome == Outcome.DONE &&
        it.person == entry.person && today(it.at) == today(entry.at) }.maxByOrNull { it.saved }
    return copy(records = kept, wakeTimes = if (previous == null) wakeTimes - key else wakeTimes + (key to previous.at))
}
