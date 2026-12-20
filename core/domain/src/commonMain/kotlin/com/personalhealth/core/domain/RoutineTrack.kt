package com.personalhealth.core.domain

import com.personalhealth.core.model.*
import kotlinx.datetime.TimeZone

enum class RoutineTrack { NEUTRAL, ON_TRACK, RESTART, LOW_EVENING_PROGRESS }

internal data class TrackSlot(val deadline: Long, val doneAt: Long?)

/** The schedule is collected once per local date or plan change. The clock only advances the cutoff. */
class DailyTrack internal constructor(
    private val slots: List<TrackSlot>,
    private val twoMissedDays: Boolean,
    private val eveningStart: Long,
) {
    fun at(now: Long): RoutineTrack {
        var completed = 0
        var due = 0
        var anyCompleted = false
        for ((deadline, doneAt) in slots) {
            val done = doneAt != null && doneAt <= now
            if (done) anyCompleted = true
            if (deadline > now) continue
            due++
            if (done) completed++
        }
        return when {
            anyCompleted && completed == due -> RoutineTrack.ON_TRACK
            twoMissedDays && !anyCompleted -> RoutineTrack.RESTART
            now >= eveningStart && completed * 4 < due -> RoutineTrack.LOW_EVENING_PROGRESS
            else -> RoutineTrack.NEUTRAL
        }
    }
}

fun Plan.dailyTrack(date: String, zone: TimeZone = TimeZone.currentSystemDefault()): DailyTrack {
    val self = people.firstOrNull { it.role == Role.SELF }
    val personal = routines.filter { !it.archived && !it.kind.clinical && it.person == self?.id }
    val eveningStart = timeOn(date, 20 * 60, zone)
    if (personal.isEmpty() || date in pausedDays) return DailyTrack(emptyList(), false, eveningStart)
    val schedule = copy(routines = personal)
    val outcomes = records.associateBy { it.key }
    val lastEdits = changes.filter { it.text.startsWith("Edited ") }.groupBy { it.key }
        .mapValues { (_, edits) -> edits.maxOf { it.at } }
    fun slots(day: String): List<TrackSlot> {
        if (day in pausedDays) return emptyList()
        return dueForDay(schedule, day, zone).mapNotNull { due ->
            val entry = outcomes[due.key]
            val outcome = entry?.outcome
            // Editing a schedule must not invent missed occurrences before the edit.
            if (outcome == null && due.millis < (lastEdits[due.routine.id] ?: Long.MIN_VALUE)) return@mapNotNull null
            val windowEnd = due.routine.windowEnd
            val deadline = if (due.routine.timing == Timing.WINDOW && windowEnd != null)
                maxOf(due.millis, timeOn(due.day, windowEnd, due.routine.zone?.let(TimeZone::of) ?: zone))
            else due.millis
            TrackSlot(deadline, entry?.at?.takeIf { outcome == Outcome.DONE })
        }
    }
    fun missed(day: String) = slots(day).let { it.isNotEmpty() && it.none { slot -> slot.doneAt != null } }
    return DailyTrack(slots(date), missed(shiftDay(date, -1)) && missed(shiftDay(date, -2)), eveningStart)
}
