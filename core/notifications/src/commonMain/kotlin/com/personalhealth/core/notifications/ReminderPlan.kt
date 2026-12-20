package com.personalhealth.core.notifications

import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json

private const val STUDY_NOTICE = "#study:"

private fun notificationText(template: String, language: AppLanguage, vararg values: Any?): String {
    var result = localizedCopy(template, language)
    values.forEach { result = result.replaceFirst("%s", it?.toString().orEmpty()) }
    return result
}

fun offsetOccurrence(key: String): String? = key.substringBefore("#offset:").takeIf {
    "#offset:" in key && key.substringAfterLast("#offset:").toLongOrNull() != null
}

fun studyNoticeOccurrence(key: String): String? =
    key.substringBefore(STUDY_NOTICE).takeIf { STUDY_NOTICE in key && key.substringAfter(STUDY_NOTICE).toLongOrNull() != null }

fun Due.matchesStudyNotice(key: String, at: Long, zone: TimeZone = TimeZone.currentSystemDefault()): Boolean =
    routine.kind.studentEvent && advanceNotices(zone).any { it.key == key && it.at == at }

fun Due.offsetAlerts(prefs: Prefs, pausedDays: Set<String>, zone: TimeZone = TimeZone.currentSystemDefault()): List<AlertSpec> {
    val notices = availableOffsetNotices(prefs, pausedDays, zone)
    if (notices.isEmpty()) return emptyList()
    val event = localTime(millis, zone)
    return notices.map { notice ->
        val language = prefs.language
        val prefix = localizedCopy(if (notice.at < millis) "Upcoming" else "Follow-up", language)
        val detail = notificationText("%s · %s · %s", language, prefix,
            localizedCopy(dateLabel(event.date.toString()), language), localizedCopy(clockText(event.hour * 60 + event.minute), language))
        val ring = routine.ring && !routine.kind.studentEvent
        AlertSpec(notice.key, notice.at, if (prefs.privateAlerts && !ring) "Daytether" else title,
            if (prefs.privateAlerts) localizedCopy("Open your plan to see this reminder.", language) else detail, "review",
            ring = ring, silent = routine.kind == Kind.EXAM && notice.at >= millis, language = language.tag)
    }
}

fun upcomingAlerts(plan: Plan, now: Long, limit: Int = 60, zone: TimeZone = TimeZone.currentSystemDefault()): List<AlertSpec> {
    val alerts = plan.workAlerts(now, zone).toMutableList()
    if (plan.routines.none { !it.archived && it.alert }) return alerts.take(limit)
    val studentKeys = mutableSetOf<String>()
    val prefs = plan.prefs
    val closed = plan.records.mapTo(hashSetOf()) { it.key }
    val start = localTime(now,zone).date.toString()
    // Include dated events and visits beyond the rolling window, accounting for their original time zones.
    val offsets = plan.routines.asSequence().filter { it.alert && !it.archived }
        .flatMap { it.reminderTiming.offsets.asSequence() }.filter { it.valid }.toList()
    val sessionDates = plan.routines.flatMap { it.studySessions }.flatMap { session ->
        (-1..1).map { delta -> shiftDay(session.date, delta) }
    }
    val dates = ((-offsets.scanDays(false)..(32 + offsets.scanDays(true))).map { shiftDay(start,it) } +
        plan.routines.filter { it.start > shiftDay(start,31) }.flatMap {
            (-1..7).map { delta -> shiftDay(it.start,delta) }
        } + sessionDates).distinct().sorted()
    for (day in dates) for (due in dueForDay(plan,day,zone)) {
        val r = due.routine
        if (!r.alert || due.key in closed) continue
        if (day in plan.pausedDays && r.kind.flexibleAlerts) continue
        for (notice in due.offsetAlerts(prefs, plan.pausedDays, zone)) {
            if (notice.whenMs <= now) continue
            if (r.kind.studentEvent) studentKeys += notice.key
            alerts += notice
        }
        if (due.millis <= now) continue
        if (r.kind.studentEvent) {
            val settings = r.studyReminders ?: continue
            val eventZone = r.zone?.let(TimeZone::of) ?: zone
            val event = localTime(timeOn(due.day, due.minute, eventZone), zone)
            val eventDetail = notificationText("%s · %s", prefs.language,
                localizedCopy(dateLabel(event.date.toString()), prefs.language),
                localizedCopy(clockText(event.hour * 60 + event.minute), prefs.language))
            for ((_, at, key) in due.advanceNotices(zone).filter { it.at > now }) {
                studentKeys += key
                val preExamAlarm = at == due.examAlarmAt
                alerts += AlertSpec(key, at, if (prefs.privateAlerts && !preExamAlarm) "Daytether" else due.title,
                    if (prefs.privateAlerts) localizedCopy("Open your plan to see this reminder.", prefs.language)
                    else notificationText("%s · %s", prefs.language, localizedCopy(r.kind.label, prefs.language), eventDetail), "review",
                    ring = preExamAlarm, ringUntil = due.millis.takeIf { preExamAlarm }, language = prefs.language.tag)
            }
            if (!settings.atEvent) continue
            studentKeys += due.key
        }
        if (r.prepareDayBefore && r.kind in listOf(Kind.VISIT,Kind.VACCINE)) {
            for (notice in due.advanceNotices(zone).filter { it.at > now }) alerts += AlertSpec(notice.key, notice.at,
                if(prefs.privateAlerts) "Daytether" else r.title,
                if(prefs.privateAlerts) localizedCopy("Open your plan to see this reminder.", prefs.language)
                else localizedCopy("Tomorrow’s visit · prepare the card and appointment details.", prefs.language), "review",
                language = prefs.language.tag)
        }
        if (!r.reminderTiming.atTime && !r.kind.studentEvent) continue
        val t = localTime(due.millis,zone).time.let { it.hour*60+it.minute }
        if (prefs.isQuietAt(t) && r.kind.flexibleAlerts) continue
        val private = prefs.privateAlerts
        val ringing = r.ring && r.kind != Kind.EXAM
        alerts += AlertSpec(due.key,due.millis,if(private && !ringing) "Daytether" else due.title,
            if(private) localizedCopy("Open your plan to see this reminder.", prefs.language) else when {
                r.kind == Kind.DIET -> listOf(r.title, due.dietInstructions).filter { it.isNotBlank() }.joinToString(" · ")
                r.kind == Kind.EXAM -> notificationText("%s starts at %s", prefs.language, due.title, localizedCopy(clockText(t), prefs.language))
                r.kind == Kind.ASSIGNMENT -> notificationText("Submission due at %s", prefs.language, localizedCopy(clockText(t), prefs.language))
                else -> notificationText("%s · %s", prefs.language, plan.name(r.person), localizedCopy(clockText(t), prefs.language))
            },
            if(r.kind.clinical || r.kind.studentEvent || r.kind==Kind.SLEEP) "review" else if(r.kind==Kind.WAKE) "wake" else "routine",
            ring=ringing, live=prefs.liveCountdown && due.millis-now<=3600000L, silent=r.kind == Kind.EXAM,
            language = prefs.language.tag)
    }
    val ordered = alerts.sortedBy { it.whenMs }
    if (studentKeys.isEmpty() || ordered.size <= limit) return ordered.take(limit)
    // Keep imminent deliveries first and reserve part of a crowded device queue for dated deadlines.
    val imminent = ordered.takeWhile { it.whenMs <= now + 86_400_000L }.take(limit)
    val later = ordered.drop(imminent.size)
    val reserved = later.filter { it.key in studentKeys }.take(minOf(limit - imminent.size, (limit + 4) / 5))
    return (imminent + reserved + later).distinctBy { it.key }.take(limit).sortedBy { it.whenMs }
}
fun encodeAlerts(alerts: List<AlertSpec>) = Json.encodeToString(alerts)
