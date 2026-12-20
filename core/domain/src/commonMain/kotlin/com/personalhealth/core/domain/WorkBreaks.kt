package com.personalhealth.core.domain

import com.personalhealth.core.model.*
import kotlinx.datetime.TimeZone

val breakIntervals = listOf(20, 30, 45, 60, 90, 120)
val workDurations = listOf(2, 4, 8, 12)

fun WorkBreak.startAt(now: Long): WorkBreak {
    require(everyMinutes in breakIntervals && lengthHours in workDurations)
    require(hours?.valid != false)
    return copy(anchor = now, endsAt = if (hours == null) now + lengthHours * 3_600_000L else 0, skippedShift = null)
}

fun WorkBreak.activeAt(now: Long) = anchor > 0 && now in anchor until endsAt

fun WorkBreak.tookBreak(now: Long) = if (activeAt(now)) copy(anchor = now) else this

fun WorkBreak.end() = copy(anchor = 0, endsAt = 0, hours = null, skippedShift = null, savedHours = hours ?: savedHours)

fun WorkBreak.times(): List<Long> {
    if (anchor <= 0 || everyMinutes !in breakIntervals || lengthHours !in workDurations) return emptyList()
    val step = everyMinutes * 60_000L
    val span = endsAt - anchor
    if (span !in 1L..lengthHours * 3_600_000L) return emptyList()
    return List((span / step).toInt()) { anchor + (it + 1) * step }
}

fun WorkBreak.keyAt(at: Long) = if (ring) "work-break:ring:$anchor:$at" else "work-break:$anchor:$at"

fun Plan.workAlerts(now: Long, zone: TimeZone = TimeZone.currentSystemDefault(), daysAhead: Int = 32): List<AlertSpec> =
    workWindows(now, zone, daysAhead).flatMap { window -> workAlertsIn(window, now, zone) }

fun Plan.workAlertsIn(window: WorkWindow, now: Long, zone: TimeZone = TimeZone.currentSystemDefault()): List<AlertSpec> {
    val step = workBreak.everyMinutes * 60_000L
    val last = if (window.endsAtBedtime) window.end - 1 else window.end
    return buildList {
        var at = window.start + step
        while (at <= last) {
            val local = localTime(at, zone)
            if (at > now && local.date.toString() !in pausedDays &&
                (workBreak.duringQuietHours || !prefs.isQuietAt(local.hour * 60 + local.minute))) {
                val finished = at == window.end
                add(AlertSpec(workBreak.keyAt(at), at,
                    if (prefs.privateAlerts && !workBreak.ring) "Daytether" else localizedCopy(workBreak.prompt.label, prefs.language),
                    when {
                        finished && prefs.privateAlerts -> localizedCopy("Time for your final break. Your work session has ended.", prefs.language)
                        finished -> localizedCopy("%s %s", prefs.language)
                            .replaceFirst("%s", localizedCopy(workBreak.prompt.instruction, prefs.language))
                            .replaceFirst("%s", localizedCopy("Your work session has ended.", prefs.language))
                        prefs.privateAlerts -> localizedCopy("Time for a work break.", prefs.language)
                        else -> localizedCopy(workBreak.prompt.instruction, prefs.language)
                    }, category = if (finished) "workEnd" else "workBreak", ring = workBreak.ring,
                    ringUntil = if (workBreak.ring) window.deliveryCutoff(at, step) else null,
                    language = prefs.language.tag))
            }
            at += step
        }
    }
}

private fun WorkWindow.deliveryCutoff(at: Long, step: Long) =
    if (at == end) minOf(at + 120_000L, nextBedtime ?: Long.MAX_VALUE) else minOf(end, at + step)

fun Plan.workDelivery(key: String, at: Long, receivedAt: Long? = null): AlertSpec? {
    if (workBreak.keyAt(at) != key) return null
    val window = workWindows(at - 1, daysAhead = 0).firstOrNull { it.contains(at - 1) } ?: return null
    if (receivedAt != null && receivedAt >= at && (receivedAt >= window.deliveryCutoff(at, workBreak.everyMinutes * 60_000L) ||
        today(receivedAt) in pausedDays || (!workBreak.duringQuietHours && prefs.isQuietAt(minuteAt(receivedAt))))) return null
    return workAlertsIn(window, at - 1).firstOrNull { it.whenMs == at }
}
