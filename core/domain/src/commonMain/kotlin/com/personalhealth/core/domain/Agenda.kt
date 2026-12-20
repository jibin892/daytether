package com.personalhealth.core.domain

import com.personalhealth.core.model.*
import kotlinx.datetime.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

fun newId() = Uuid.random().toString()
fun nowMs() = Clock.System.now().toEpochMilliseconds()
fun localTime(ms: Long, zone: TimeZone = TimeZone.currentSystemDefault()) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone)
fun today(ms: Long = nowMs()) = localTime(ms).date.toString()
fun validDay(s: String) = s.length==10 && runCatching {
    val date=LocalDate.parse(s)
    date.year in 1900..2200 && date.toString()==s
}.getOrDefault(false)
fun shiftDay(s: String, n: Int) = LocalDate.parse(s).plus(n, DateTimeUnit.DAY).toString()
fun weekday(day: String) = LocalDate.parse(day).dayOfWeek.ordinal + 1
fun minuteAt(ms: Long) = localTime(ms).time.let { it.hour * 60 + it.minute }
fun clockText(minute: Int): String {
    val hour = minute / 60
    val displayHour = (hour + 11) % 12 + 1
    val minutes = (minute % 60).toString().padStart(2,'0')
    return "$displayHour:$minutes ${if (hour < 12) "AM" else "PM"}"
}

private val timePattern = Regex("""([0-9]{1,2}):([0-9]{2})\s*(AM|PM)?""", RegexOption.IGNORE_CASE)

fun parseTime(value: String): Int? {
    val match = timePattern.matchEntire(value.trim()) ?: return null
    val (hourText, minuteText, period) = match.destructured
    val hour = hourText.toInt()
    val minute = minuteText.toInt()
    if (minute > 59) return null
    // Accept older drafts and dated family updates that stored a 24-hour clock string.
    if (period.isEmpty()) return if (hour < 24) hour * 60 + minute else null
    if (hour !in 1..12) return null
    return (hour % 12 + if (period.equals("PM", ignoreCase = true)) 12 else 0) * 60 + minute
}

private val datedTime = Regex("""^(\d{4}-\d{2}-\d{2})( · | )(\d{1,2}:\d{2})$""")
fun displaySharedTime(value: String): String = datedTime.matchEntire(value)?.let {
    val (date, separator, clock) = it.destructured
    parseTime(clock)?.let { minute -> date + separator + clockText(minute) }
} ?: value

private val oldPlanTimes=Regex("""( · previous plan \d{4}-\d{2}-\d{2}, )([0-9:, ]+)$""")
private val oldRemovalTime=Regex("""(\((?:done|skipped), \d{4}-\d{2}-\d{2} )(\d{1,2}:\d{2})(, )""")
fun displayChange(change:String):String = when {
    change.startsWith("Edited ") -> oldPlanTimes.replace(change) { match ->
        val values=match.groupValues[2].split(',').map { parseTime(it.trim()) }
        if(values.any { it==null }) match.value else match.groupValues[1]+values.filterNotNull().joinToString(transform=::clockText)
    }
    change.startsWith("Removed ") -> oldRemovalTime.replace(change) { match ->
        parseTime(match.groupValues[2])?.let { match.groupValues[1]+clockText(it)+match.groupValues[3] } ?: match.value
    }
    else -> change
}

fun timeOn(day: String, minute: Int, zone: TimeZone = TimeZone.currentSystemDefault()) =
    LocalDateTime(LocalDate.parse(day), LocalTime(minute/60, minute%60)).toInstant(zone).toEpochMilliseconds()
fun StudyReminders.advanceTimes(day: String, minute: Int, zone: TimeZone): List<Long> = buildList {
    if (daysBefore > 0) add(timeOn(shiftDay(day, -daysBefore), advanceMinute, zone))
    advanceMinutesBefore?.takeIf { it > 0 }?.let { add(timeOn(day, minute, zone) - it * 60_000L) }
    if (minutesBefore > 0) add(timeOn(day, minute, zone) - minutesBefore * 60_000L)
}.distinct().sorted()

fun dateLabel(day: String): String {
    val d = LocalDate.parse(day)
    fun String.short() = take(3).lowercase().replaceFirstChar { it.uppercase() }
    return "${d.dayOfWeek.name.short()}, ${d.month.name.short()} ${d.day}"
}

data class AdvanceNotice(val due: Due, val at: Long, val key: String)

fun Due.advanceNotices(zone: TimeZone): List<AdvanceNotice> {
    if (!routine.alert) return emptyList()
    val eventZone = routine.zone?.let(TimeZone::of) ?: zone
    if (routine.kind.studentEvent) return (routine.studyReminders?.advanceTimes(day, minute, eventZone).orEmpty() + listOfNotNull(examAlarmAt)).distinct().sorted()
        .map { AdvanceNotice(this, it, "$key#study:$it") }
    if (routine.prepareDayBefore && routine.kind in listOf(Kind.VISIT, Kind.VACCINE))
        return listOf(AdvanceNotice(this, timeOn(shiftDay(day, -1), 1080, eventZone), "$key#prep"))
    return emptyList()
}

fun Due.offsetNotices(zone: TimeZone): List<AdvanceNotice> {
    if (!routine.alert || routine.reminderTiming.offsets.isEmpty()) return emptyList()
    val tz = routine.zone?.let(TimeZone::of) ?: zone
    val anchor = localTime(millis, tz)
    return routine.reminderTiming.offsets.filter { it.valid }.mapNotNull { rule ->
        val distance = if (rule.before) -rule.amount else rule.amount
        val at = if (rule.calendarDays) timeOn(shiftDay(anchor.date.toString(), distance),
            rule.clockMinute ?: (anchor.hour * 60 + anchor.minute), tz)
        else millis + distance * 60_000L
        if (at == millis || (at < millis) != rule.before) null else AdvanceNotice(this, at, "$key#offset:$at")
    }.distinctBy { it.at }
}

fun List<ReminderOffset>.scanDays(before: Boolean): Int = asSequence().filter { it.before == before && it.valid }
    .maxOfOrNull { if (it.calendarDays) it.amount + 1 else (it.amount + 1439) / 1440 + 1 } ?: 0

fun Due.availableOffsetNotices(prefs: Prefs, pausedDays: Set<String>, zone: TimeZone): List<AdvanceNotice> {
    val notices = offsetNotices(zone)
    if (notices.isEmpty()) return emptyList()
    val legacyTimes = advanceNotices(zone).mapTo(hashSetOf()) { it.at }
    val flexible = routine.kind.flexibleAlerts
    if (flexible && localTime(millis, zone).date.toString() in pausedDays) return emptyList()
    return notices.filterNot { notice ->
        val local = localTime(notice.at, zone)
        notice.at in legacyTimes || flexible && (local.date.toString() in pausedDays || prefs.isQuietAt(local.hour * 60 + local.minute))
    }
}

private fun Routine.occursOn(day: String) = if (studySessions.isNotEmpty()) {
    studySessions.any { it.date == day }
} else day >= start && (end == null || day <= end.orEmpty()) &&
    (if (days.isEmpty()) day == start else weekday(day) in days)

fun Plan.occurrence(r: Routine, day: String, minute: Int, zone: TimeZone = TimeZone.currentSystemDefault(), sessionId: String? = null): Due? {
    if (r.archived) return null
    val session = if (r.studySessions.isNotEmpty()) r.studySessions.firstOrNull {
        it.date == day && it.minute == minute && (sessionId == null || it.id == sessionId)
    } ?: return null else {
        if (!r.occursOn(day) || minute !in r.times) return null
        null
    }
    val at = if (session != null) timeOn(day, minute, r.zone?.let(TimeZone::of) ?: zone) else
        snoozes[occurrenceKey(r.id, day, minute)] ?: if (r.timing == Timing.AFTER_WAKE) {
        (wakeTimes[r.person + "@" + day] ?: return null) + r.wakeDelay * 60_000L
    } else timeOn(day, minute, r.zone?.let(TimeZone::of) ?: zone)
    return Due(r, day, minute, at, session)
}

fun Due.windowClosesAt(zone: TimeZone = TimeZone.currentSystemDefault()): Long? =
    routine.windowEnd?.takeIf { routine.timing == Timing.WINDOW }?.let {
        timeOn(day, it, routine.zone?.let(TimeZone::of) ?: zone)
    }?.takeIf { it > millis }

/** Finds the first open slots after a cutoff, including distant one-off events and rescheduled slots. */
fun Plan.upcomingRoutines(from: Long, limit: Int = 3, zone: TimeZone = TimeZone.currentSystemDefault(), prioritizeTies: Boolean = false): List<Due> {
    if (limit <= 0) return emptyList()
    val closed = records.mapTo(hashSetOf()) { it.key }
    val candidates = mutableListOf<Due>()
    for (routine in routines.filterNot { it.archived }) {
        if (routine.studySessions.isNotEmpty()) {
            for (session in routine.studySessions) {
                val due = occurrence(routine, session.date, session.minute, zone, session.id) ?: continue
                if (due.millis >= from && due.key !in closed) candidates += due
            }
            continue
        }
        for ((key, at) in snoozes) {
            if (at < from || key in closed || !key.startsWith(routine.id + "@")) continue
            val fields = key.split('@')
            if (fields.size == 3 && validDay(fields[1])) fields[2].toIntOrNull()?.let { minute ->
                occurrence(routine, fields[1], minute, zone)?.let(candidates::add)
            }
        }
        fun collect(day: String): Int {
            var count = 0
            for (minute in routine.times.sorted()) {
                val due = occurrence(routine, day, minute, zone) ?: continue
                if (due.millis >= from && due.key !in closed && due.key !in snoozes) {
                    candidates += due
                    count++
                }
            }
            return count
        }
        if (routine.timing == Timing.AFTER_WAKE) {
            wakeTimes.keys.filter { it.startsWith(routine.person + "@") }.forEach { collect(it.substringAfterLast('@')) }
        } else if (routine.days.isEmpty()) {
            collect(routine.start)
        } else {
            var day = maxOf(routine.start, localTime(from, routine.zone?.let(TimeZone::of) ?: zone).date.toString())
            var found = 0
            while (found < limit && day <= (routine.end ?: "2200-12-31")) {
                val offset = routine.days.minOf { (it - weekday(day) + 7) % 7 }
                day = shiftDay(day, offset)
                if (routine.end != null && day > routine.end.orEmpty()) break
                found += collect(day)
                day = shiftDay(day, 1)
            }
        }
    }
    val byTime = compareBy<Due> { it.millis }
    return candidates.sortedWith(if (prioritizeTies) byTime.thenByDescending { it.priority } else byTime).take(limit)
}

fun advanceNoticesForDay(plan: Plan, date: String, zone: TimeZone = TimeZone.currentSystemDefault()): List<AdvanceNotice> {
    val from = timeOn(date, 0, zone)
    val until = timeOn(shiftDay(date, 1), 0, zone)
    val closed = plan.records.mapTo(hashSetOf()) { it.key }
    return buildList {
        val withOffsets = plan.routines.filter { !it.archived && it.alert && it.reminderTiming.offsets.isNotEmpty() }
        if (withOffsets.isNotEmpty()) {
            val subset = plan.copy(routines = withOffsets)
            val offsets = withOffsets.flatMap { it.reminderTiming.offsets }
            for (delta in -offsets.scanDays(false)..offsets.scanDays(true)) {
                for (due in dueForDay(subset, shiftDay(date, delta), zone)) {
                    if (due.key !in closed) addAll(due.availableOffsetNotices(plan.prefs, plan.pausedDays, zone).filter { it.at in from until until })
                }
            }
        }
        for (r in plan.routines) {
            if (r.archived || !r.alert || (!r.kind.studentEvent && !r.prepareDayBefore)) continue
            if (r.studySessions.isNotEmpty()) {
                for (session in r.studySessions) {
                    val due = plan.occurrence(r, session.date, session.minute, zone, session.id) ?: continue
                    if (due.key !in closed) addAll(due.advanceNotices(zone).filter { it.at in from until until })
                }
                continue
            }
            val tz = r.zone?.let(TimeZone::of) ?: zone
            val days = if (r.days.isEmpty()) listOf(r.start) else
                listOf(from, until - 1).map { shiftDay(localTime(it, tz).date.toString(), 1) }.distinct()
            for (day in days.filter(r::occursOn)) for (minute in r.times) {
                val due = Due(r, day, minute, timeOn(day, minute, tz))
                if (due.key !in closed) addAll(due.advanceNotices(zone).filter { it.at in from until until })
            }
        }
    }.sortedBy { it.at }
}

fun dueForDay(plan: Plan, date: String, zone: TimeZone = TimeZone.currentSystemDefault()): List<Due> {
    val start = timeOn(date, 0, zone)
    val end = timeOn(shiftDay(date,1), 0, zone)
    val due = mutableListOf<Due>()
    for (r in plan.routines.filterNot { it.archived }) {
        if (r.studySessions.isNotEmpty()) {
            for (session in r.studySessions) {
                plan.occurrence(r, session.date, session.minute, zone, session.id)
                    ?.takeIf { it.millis in start until end }?.let(due::add)
            }
            continue
        }
        val tz = r.zone?.let(TimeZone::of) ?: zone
        val first = localTime(start,tz).date.toString()
        val dates = mutableSetOf(first, localTime(end-1,tz).date.toString())
        if (r.timing == Timing.AFTER_WAKE) dates += shiftDay(first,-1)
        for (day in dates.filter(r::occursOn)) for (m in r.times) {
            plan.occurrence(r, day, m, zone)?.takeIf { it.millis in start until end }?.let(due::add)
        }
        for ((key,at) in plan.snoozes) {
            if (at !in start until end || !key.startsWith(r.id+"@")) continue
            val parts = key.split('@')
            if (parts.size == 3 && parts[1] !in dates && r.occursOn(parts[1])) {
                val m = parts[2].toIntOrNull() ?: continue
                if (m in r.times) due += Due(r,parts[1],m,at)
            }
        }
    }
    return due.sortedBy { it.millis }
}

fun Plan.saveRoutine(r: Routine, at: Long): Plan {
    require(r.reminderTiming.offsets.all { it.valid })
    require(!r.alert || r.kind.studentEvent || r.reminderTiming.atTime || r.reminderTiming.offsets.isNotEmpty())
    require(r.title.isNotBlank() && r.times.isNotEmpty() && r.times.all { it in 0..1439 } && r.times.distinct().size == r.times.size)
    require(people.any { it.id == r.person } && people.any { it.id == r.owner && it.role != Role.CHILD })
    require(validDay(r.start) && (r.end == null || (validDay(r.end.orEmpty()) && r.end.orEmpty() >= r.start)) && r.days.all { it in 1..7 })
    require(r.kind != Kind.DOSE || r.note.isNotBlank())
    require(!r.kind.clinical || r.timing == Timing.FIXED)
    require(r.timing != Timing.AFTER_WAKE || (r.wakeDelay in 0..720 && r.times.size == 1 && r.kind != Kind.WAKE))
    require(r.timing != Timing.WINDOW || (r.times.size==1 && (r.windowEnd ?: -1) in r.times.first()+1..1439))
    if (r.kind.studentEvent) {
        val reminders = requireNotNull(r.studyReminders)
        require(r.days.isEmpty() && r.end == null && r.timing == Timing.FIXED)
        if (r.studySessions.isEmpty()) require(r.times.size == 1)
        else {
            require(r.kind == Kind.EXAM && r.studySessions.size <= 30)
            require(r.studySessions.all { it.subject.isNotBlank() && it.subject.length <= 100 && validDay(it.date) && it.minute in 0..1439 })
            require(r.studySessions.map { it.id }.distinct().size == r.studySessions.size)
            require(r.start == r.studySessions.minOf { it.date })
            require(r.times == r.studySessions.map { it.minute }.distinct().sorted())
        }
        require(reminders.daysBefore in 0..30 && reminders.advanceMinute in 0..1439 && reminders.minutesBefore in 0..1440)
        require(reminders.advanceMinutesBefore == null || reminders.advanceMinutesBefore in 1..43_200)
        require(!r.alert || reminders.hasReminderTime || r.reminderTiming.offsets.isNotEmpty())
    }
    if (r.kind == Kind.DIET) {
        require(r.timing == Timing.FIXED && r.dietMeals.size in 1..MAX_DAILY_TIMES)
        require(r.dietMeals.map { it.minute }.distinct().sorted() == r.times.sorted())
        require(r.dietMeals.all { it.name.isNotBlank() && it.name.length <= 100 && it.instructions.length <= 800 })
    }
    val old = routines.find { it.id == r.id }
    val audit = if (old != null && old != r) listOf(Change(r.id,"Edited ${old.title} · previous plan ${old.start}, ${old.times.joinToString { clockText(it) }}",at,r.person)) else emptyList()
    return copy(routines = routines.filterNot { it.id == r.id } + r, changes = changes + audit,
        snoozes = if(old == null || old == r) snoozes else snoozes.filterKeys { !it.startsWith(r.id+"@") })
}

fun Plan.record(due: Due, result: Outcome, at: Long, saved: Long, actor: String, detail: String = "", amount: Double? = null, unit: String = "", bedtimeLogged: Boolean = false): Plan {
    if (records.any { it.key == due.key }) return this
    require(at <= saved && people.any { it.id == actor && (due.routine.kind != Kind.DOSE || it.role != Role.CHILD) })
    require(amount == null || (amount.isFinite() && amount > 0))
    val r=due.routine
    val row=Entry(due.key,r.id,r.person,due.title,r.kind,result,at,saved,actor,people.first { it.role == Role.SELF }.id,
        detail,amount,unit,due.day,if(r.kind==Kind.DOSE) r.note else due.dietInstructions,bedtimeLogged && r.kind==Kind.SLEEP && result==Outcome.DONE)
    val wake = if(r.kind==Kind.WAKE && result==Outcome.DONE) wakeTimes+(r.person+"@"+today(at) to at) else wakeTimes
    return copy(records=records+row,snoozes=snoozes-due.key,wakeTimes=wake)
}

fun Due.snoozeTime(now: Long) = maxOf(now, millis) + 20 * 60_000L

fun Plan.snooze(due: Due, until: Long, now: Long): Plan {
    if (records.any { it.key == due.key } || until <= now || due.routine.kind.clinical || due.routine.kind.studentEvent) return this
    return copy(snoozes=snoozes+(due.key to until))
}

fun Plan.suggestedMinute(r: Routine): Int? {
    if (!prefs.suggestions || r.id in prefs.dismissed || r.kind.clinical || r.kind == Kind.DIET || r.archived || r.times.size != 1 || r.days.isEmpty() || r.timing!=Timing.FIXED) return null
    val workday = weekday(today()) <= 5
    val rows = records.filter { it.routineId == r.id && it.outcome == Outcome.DONE && (weekday(today(it.at)) <= 5) == workday }.sortedByDescending { it.at }.take(5)
    if (rows.size < 5) return null
    val minutes = rows.map { minuteAt(it.at) }.sorted()
    val mid = (minutes[2]/5)*5
    return mid.takeIf { kotlin.math.abs(it-r.times.first()) >= 20 && minutes.count { m -> kotlin.math.abs(m-it)<=15 } >= 4 }
}
