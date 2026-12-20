package com.personalhealth.feature.today

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.*
import com.personalhealth.core.ui.*
import kotlinx.coroutines.delay

private fun intervalLabel(minutes: Int) = when (minutes) {
    60 -> "1 hour"
    120 -> "2 hours"
    else -> "$minutes min"
}

private fun BreakPrompt.symbol() = when (this) {
    BreakPrompt.EYES -> Symbol.Eye
    BreakPrompt.MOVE -> Symbol.Steps
    BreakPrompt.REST -> Symbol.Leaf
    BreakPrompt.WATER -> Symbol.Water
}

private fun BreakPrompt.routineKind() = when (this) {
    BreakPrompt.EYES -> Kind.EYE_BREAK
    BreakPrompt.MOVE -> Kind.STRETCH
    BreakPrompt.REST -> Kind.CUSTOM
    BreakPrompt.WATER -> Kind.WATER
}

private fun breakDays(days: Set<Int>, language: AppLanguage): String = when (days) {
    (1..5).toSet() -> localizedCopy("Weekdays", language)
    setOf(6, 7) -> localizedCopy("Weekends", language)
    (1..7).toSet() -> localizedCopy("Every day", language)
    else -> days.sorted().joinToString(" · ") { localizedWeekdayShort(it - 1, language) }
}

private val weekdaySet = (1..5).toSet()
private val weekendSet = setOf(6, 7)
private val everyDaySet = (1..7).toSet()

private fun toDayMask(days: Set<Int>) = days.fold(0) { mask, day -> mask or (1 shl day) }

private fun nextBreakMinute(times: List<Int>): Int {
    val used = times.toSet()
    val first = times.maxOrNull()?.plus(120)?.let { if (it >= 1440) 480 else it } ?: 600
    return (0 until 48).asSequence().map { (first + it * 30) % 1440 }
        .firstOrNull { it !in used } ?: first
}

@Composable
private fun RepeatDays(label: String, mask: Int, changeMask: (Int) -> Unit) {
    val days = (1..7).filter { day -> mask and (1 shl day) != 0 }.toSet()
    val presets = listOf("Weekdays", "Every day", "Weekends", "Choose days")
    var custom by rememberSaveable {
        mutableStateOf(days != weekdaySet && days != weekendSet && days != everyDaySet)
    }
    val value = when {
        custom -> "Choose days"
        days == weekdaySet -> "Weekdays"
        days == weekendSet -> "Weekends"
        else -> "Every day"
    }
    SettingMenu(label, value, presets) { choice ->
        when (choice) {
            "Weekdays" -> { changeMask(toDayMask(weekdaySet)); custom = false }
            "Every day" -> { changeMask(toDayMask(everyDaySet)); custom = false }
            "Weekends" -> { changeMask(toDayMask(weekendSet)); custom = false }
            else -> custom = true
        }
    }
    if (custom) {
        val language = LocalAppLanguage.current
        val labels = (0..6).map { localizedWeekdayShort(it, language) }
        Choices(labels, days.map { labels[it - 1] }.toSet()) { name ->
            val day = labels.indexOf(name) + 1
            changeMask(mask xor (1 shl day))
        }
    }
}

private fun breakTime(at: Long, now: Long): String = clockText(minuteAt(at)) + when (val date = today(at)) {
    today(now) -> ""
    shiftDay(today(now), 1) -> " tomorrow"
    else -> " · ${dateLabel(date)}"
}

@Composable
fun WorkBreakControl(plan: Plan, now: Long, open: Boolean, show: (Boolean) -> Unit,
                     start: (WorkBreak) -> Unit, takeBreak: () -> Unit, end: () -> Unit,
                     alertsAllowed: Boolean, alarmsAllowed: Boolean, alarmStatus: String,
                     enableAlerts: () -> Unit, enableAlarms: () -> Unit, changeRing: (Boolean) -> Unit,
                     clockRunning: Boolean = true, disableHours: () -> Unit = end,
                     changePriority: (RoutinePriority) -> Unit = {},
                     saveScheduledBreak: (Routine) -> Boolean = { false },
                     editScheduledBreak: (Routine) -> Unit = {}) {
    val work = plan.workBreak
    val windows = remember(plan, now) { plan.workWindows(now) }
    val alerts = remember(plan, windows, now) { windows.flatMap { plan.workAlertsIn(it, now) } }
    val scheduleTime by produceState(now, now, windows, alerts, clockRunning) {
        var at = if (clockRunning) nowMs() else now
        value = at
        while (clockRunning) {
            val boundary = listOfNotNull(windows.firstOrNull { it.start > at }?.start,
                windows.firstOrNull { it.end > at }?.end, alerts.firstOrNull { it.whenMs > at }?.whenMs).minOrNull() ?: break
            delay((boundary - nowMs()).coerceAtLeast(1L))
            at = nowMs()
            value = at
        }
    }
    val current = windows.firstOrNull { it.contains(scheduleTime) }
    val active = current != null
    val waiting = windows.firstOrNull { it.start > scheduleTime }
    val sleeping = current == null && work.activeAt(scheduleTime)
    val next = alerts.firstOrNull { it.whenMs > scheduleTime && current != null && it.whenMs <= current.end }
    val colors = MaterialTheme.colorScheme
    val access = if (work.ring) alarmsAllowed else alertsAllowed
    val target = next?.whenMs ?: current?.end ?: work.endsAt
    val countdownLabel = when (next?.category) {
        null -> "Session ends in"
        "workEnd" -> "Final break in"
        else -> "Next break in"
    }
    val showHours = remember(target, work.anchor) { work.everyMinutes >= 60 || target - scheduleTime >= 3_600_000L }
    val breakClock = if (active) rememberCountdownClock(target, target, scheduleTime, clockRunning) else null
    @Composable fun breakTimer() {
        if (breakClock != null) key(target, clockRunning) {
            CountdownDigits(countdownLabel, target - breakClock.value, compact = false, showHours = showHours)
        }
    }
    val shape = RoundedCornerShape(21.dp)
    val dailyBreaks = remember(plan.routines) {
        plan.routines.filter { it.workBreakSlot && !it.archived }
            .sortedBy { it.times.firstOrNull() ?: Int.MAX_VALUE }
    }
    var manageDailyBreaks by rememberSaveable { mutableStateOf(false) }
    var addingDailyBreak by rememberSaveable { mutableStateOf(dailyBreaks.isEmpty()) }
    val savedTimes = dailyBreaks.flatMap { it.times }
    val planned = savedTimes.size
    val workSummary = when {
        sleeping -> appText("Paused for your sleep schedule")
        active -> appTextFormat("%s · session in progress", appText(work.prompt.label))
        waiting != null -> appTextFormat("Starts %s · every %s", breakTime(waiting.start, scheduleTime), appText(intervalLabel(work.everyMinutes)))
        work.hours != null -> appTextFormat("%s every %s", appText(work.prompt.label), appText(intervalLabel(work.everyMinutes)))
        else -> appText("For example, rest your eyes every 30 minutes.")
    }
    val fixedSummary = if (planned == 0) appText("For example, stretch at 10:00 AM on weekdays.")
        else appTextFormat(if (planned == 1) "%s reminder" else "%s reminders", planned) +
            " · " + appText(savedTimes.sorted().take(3).joinToString(", ", transform=::clockText)) +
            if (planned > 3) "…" else ""
    Surface(shape = shape, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal=15.dp, vertical=12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("Break reminders")
            if (!active && waiting == null && !sleeping && planned == 0) Caption("When should we remind you?")
            val fixedRow: @Composable () -> Unit = {
                RoutineListRow(Symbol.Calendar, "At set times", fixedSummary, {
                    addingDailyBreak = dailyBreaks.isEmpty()
                    manageDailyBreaks = true
                }, translateTitle=true)
            }
            if (!active && !sleeping) fixedRow()
            RoutineListRow(work.prompt.symbol(), "During work", workSummary, { show(true) }, translateTitle=true)
            if (active) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween,
                    itemVerticalAlignment=Alignment.CenterVertically) {
                    Column {
                        Kicker(countdownLabel)
                        breakTimer()
                        Caption(appTextFormat("At %s", breakTime(target, scheduleTime)))
                    }
                    FilledTonalButton(onClick=takeBreak) { Text(appText("Took a break")) }
                }
            }
            if (active || sleeping) fixedRow()
        }
    }

    if (manageDailyBreaks) {
        var prompt by rememberSaveable { mutableStateOf(BreakPrompt.EYES) }
        var times by rememberSaveable { mutableStateOf(intArrayOf(nextBreakMinute(savedTimes))) }
        var dayMask by rememberSaveable { mutableIntStateOf(toDayMask(weekdaySet)) }
        var alert by rememberSaveable { mutableStateOf(true) }
        var ring by rememberSaveable { mutableStateOf(false) }
        var draftId by rememberSaveable { mutableStateOf(newId()) }
        val self = plan.people.firstOrNull { it.role == com.personalhealth.core.model.Role.SELF } ?: plan.people.firstOrNull()
        val owner = plan.people.firstOrNull { it.role != com.personalhealth.core.model.Role.CHILD } ?: self
        val days = (1..7).filter { day -> dayMask and (1 shl day) != 0 }.toSet()
        val draft = self?.let { person ->
            Routine(draftId, appText(prompt.label), prompt.routineKind(), person.id, owner?.id ?: person.id,
                today(now), times.toList(), days, note = appText(prompt.instruction), alert = alert, ring = ring,
                priority = plan.prefs.routineDefaults.priority, workBreakSlot = true)
        }
        fun closePlan() { manageDailyBreaks = false }
        fun cancelAdd() {
            if (dailyBreaks.isEmpty()) closePlan() else addingDailyBreak = false
        }
        fun resetDraft() {
            draftId = newId()
            prompt = BreakPrompt.EYES
            times = intArrayOf(nextBreakMinute(savedTimes))
            dayMask = toDayMask(weekdaySet)
            alert = true
            ring = false
        }
        key(addingDailyBreak) {
          PickerPanel(if (addingDailyBreak) "Add break" else "Your breaks", ::closePlan, footer = {
            if (addingDailyBreak) FormActionRow("Add break", draft != null && days.isNotEmpty() && times.isNotEmpty(), ::cancelAdd) {
                if (draft != null && saveScheduledBreak(draft)) addingDailyBreak = false
            } else FormActionRow("Add another break", true, ::closePlan, "Done") {
                resetDraft()
                addingDailyBreak = true
            }
          }) {
            if (!addingDailyBreak) {
                dailyBreaks.forEach { routine ->
                    val repeat = if (routine.days.isEmpty()) dateLabel(routine.start) else breakDays(routine.days, plan.prefs.language)
                    RoutineListRow(routine.kind.symbol(), routine.title,
                        routine.times.joinToString(", ", transform=::clockText) + " · " + repeat,
                        { closePlan(); editScheduledBreak(routine) })
                }
            } else {
                SettingMenu("Break", prompt.label, BreakPrompt.entries.map { it.label },
                    symbol = { label -> BreakPrompt.entries.first { it.label == label }.symbol() },
                    detail = { label -> BreakPrompt.entries.first { it.label == label }.instruction }) { label ->
                    prompt = BreakPrompt.entries.first { it.label == label }
                }
                val quiet = plan.prefs.takeIf { alert }
                DailyReminderTimes(times.toList(), { times = it.toIntArray() }, quiet)
                ReminderTimeOptions(times.toList(), false, quiet) { times = it.toIntArray() }
                RepeatDays("Repeat", dayMask) { dayMask = it }
                ReminderStyle(alert, ring) { enabled, ringing ->
                    alert = enabled
                    ring = ringing
                }
                if (ring && !alarmsAllowed) TextButton(onClick = enableAlarms) { Text(com.personalhealth.core.ui.appText("Enable alarms")) }
                else if (alert && !ring && !alertsAllowed) TextButton(onClick = enableAlerts) { Text(com.personalhealth.core.ui.appText("Enable notifications")) }
                if (days.isEmpty()) Caption("Choose at least one day.")
            }
          }
        }
    }

    if (!open) return
    val dismiss = { show(false) }
    var editHours by rememberSaveable { mutableStateOf(false) }
    if (sleeping && !editHours) {
        PickerPanel("Breaks during work", dismiss) {
            SectionTitle("Paused for your sleep schedule")
            Caption(if (waiting == null) "Your session ends at ${breakTime(work.endsAt, now)}."
                else "Work time resumes at ${breakTime(waiting.start, now)}. The break timer starts again then.")
            TextButton(onClick = end) { Text(com.personalhealth.core.ui.appText("End session")) }
        }
        return
    }
    if (current != null && !editHours) {
        PickerPanel("Breaks during work", dismiss, footer = {
            FormActionRow("Took a break", true, dismiss) { takeBreak(); dismiss() }
        }) {
            Identity(work.prompt.symbol(), work.prompt.label, work.prompt.instruction, translateTitle = true)
            Kicker(countdownLabel)
            breakTimer()
            if (next == null) Caption("No more alerts this session.")
            Caption("Every ${intervalLabel(work.everyMinutes)} until ${breakTime(current.end, now)}" +
                if (current.endsAtBedtime) " · your bedtime." else ".")
            if (waiting != null) Caption("Next work period starts at ${breakTime(waiting.start, now)}.")
            RoutinePriorityField(work.priority, changePriority)
            SettingMenu("Alert", if (work.ring) "Ringing alarm" else "Notification",
                listOf("Notification", "Ringing alarm"),
                symbol = { if (it == "Ringing alarm") Symbol.Clock else Symbol.Bell }) {
                changeRing(it == "Ringing alarm")
            }
            if (work.ring) Caption(alarmStatus)
            if (!access) TextButton(onClick = if (work.ring) enableAlarms else enableAlerts) {
                Text(appText(if (work.ring) "Enable alarms" else "Enable notifications"))
            }
            if (work.hours != null) MenuRow(Symbol.Calendar, "Edit work hours") { editHours = true }
            TextButton(onClick = end) { Text(appText(if (work.hours == null) "End session" else "End this shift")) }
        }
        return
    }

    var prompt by rememberSaveable { mutableStateOf(work.prompt) }
    var interval by rememberSaveable { mutableIntStateOf(work.everyMinutes) }
    var duration by rememberSaveable { mutableIntStateOf(work.lengthHours) }
    var ring by rememberSaveable { mutableStateOf(work.ring) }
    val defaultPriority = if (work == WorkBreak()) plan.prefs.routineDefaults.priority else work.priority
    var priority by rememberSaveable { mutableStateOf(defaultPriority) }
    var duringQuiet by rememberSaveable { mutableStateOf(work.hours != null && work.duringQuietHours) }
    var recurring by rememberSaveable { mutableStateOf(work.hours != null) }
    val defaults = work.hours ?: work.savedHours ?: WorkHours()
    var workStart by rememberSaveable { mutableIntStateOf(defaults.startMinute) }
    var workEnd by rememberSaveable { mutableIntStateOf(defaults.endMinute) }
    var dayMask by rememberSaveable { mutableIntStateOf(toDayMask(defaults.days)) }
    var followSleep by rememberSaveable { mutableStateOf(work.followSleep) }
    var fallbackWake by rememberSaveable { mutableIntStateOf(work.fallbackWake ?: plan.prefs.quietEnd) }
    var moreOptions by rememberSaveable { mutableStateOf(false) }
    val hours = if (recurring) WorkHours(workStart, workEnd, (1..7).filter { dayMask and (1 shl it) != 0 }.toSet()) else null
    val valid = hours?.valid != false
    val draft = WorkBreak(prompt, interval, duration, ring = ring, duringQuietHours = duringQuiet,
        hours = hours, followSleep = followSleep, fallbackWake = fallbackWake, priority = priority,
        savedHours = if (recurring) null else work.hours ?: work.savedHours)
    val self = plan.people.firstOrNull { it.role == com.personalhealth.core.model.Role.SELF }
    val hasBed = plan.routines.any { it.person == self?.id && it.kind == Kind.SLEEP && !it.archived }
    val hasWake = plan.routines.any { it.person == self?.id && it.kind == Kind.WAKE && !it.archived }
    val crossesQuiet = remember(interval, duration, now, plan.prefs, plan.pausedDays, recurring) {
        if (recurring) return@remember plan.prefs.quiet
        draft.startAt(now).times().any { today(it) !in plan.pausedDays && plan.prefs.isQuietAt(minuteAt(it)) }
    }
    val preview = remember(plan, draft, now) { if (valid) plan.copy(workBreak = draft.startAt(now)) else null }
    val periods = remember(preview, now) { preview?.workWindows(now).orEmpty() }
    val first = remember(preview, periods, now) {
        periods.firstNotNullOfOrNull { preview?.workAlertsIn(it, now)?.firstOrNull() }
    }
    val blockedByQuiet = first == null && !duringQuiet && preview != null && periods.any { window ->
        val audible = preview.copy(workBreak = preview.workBreak.copy(duringQuietHours = true))
        audible.workAlertsIn(window, now).isNotEmpty()
    }
    PickerPanel("Breaks during work", dismiss, footer = {
        FormActionRow(if (recurring) "Save schedule" else "Start session", valid && (recurring || first != null), dismiss) { start(draft) }
    }) {
        val modes = listOf("Start now", "Usual work hours")
        SettingMenu("Schedule", if (recurring) modes.last() else modes.first(), modes) { recurring = it == modes.last() }
        SettingMenu("Break", prompt.label, BreakPrompt.entries.map { it.label },
            symbol = { label -> BreakPrompt.entries.first { it.label == label }.symbol() },
            detail = { label -> BreakPrompt.entries.first { it.label == label }.instruction }) { label ->
            prompt = BreakPrompt.entries.first { it.label == label }
        }
        SettingMenu("Interval", intervalLabel(interval), breakIntervals.map(::intervalLabel)) { label ->
            interval = breakIntervals.first { intervalLabel(it) == label }
        }
        if (recurring) {
            ClockField("Start work at", clockText(workStart)) { parseTime(it)?.let { minute -> workStart = minute } }
            ClockField("Finish work at", clockText(workEnd)) { parseTime(it)?.let { minute -> workEnd = minute } }
            if (workEnd < workStart) Caption("This shift finishes the following day.")
            RepeatDays("Workdays", dayMask) { dayMask = it }
            Caption("Your first break comes one interval after work starts.")
        } else {
            if (work.hours != null) Caption("A one-time session uses these settings. Your usual work hours are saved for later.")
            SettingMenu("Duration", "$duration hours", workDurations.map { "$it hours" }) { label ->
                duration = workDurations.first { "$it hours" == label }
            }
        }
        SettingLine("More options", "Priority, alert & sleep", { moreOptions = !moreOptions }, expanded = moreOptions)
        ScheduleReveal(moreOptions) {
          Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            RoutinePriorityField(priority, { priority = it })
            SettingMenu("Alert", if (ring) "Ringing alarm" else "Notification",
                listOf("Notification", "Ringing alarm"),
                symbol = { if (it == "Ringing alarm") Symbol.Clock else Symbol.Bell }) {
                ring = it == "Ringing alarm"
            }
            Toggle("Follow my sleep schedule", followSleep) { followSleep = it }
            if (followSleep) {
                Caption(when {
                    hasBed && hasWake -> "Breaks pause at bedtime and restart after you wake."
                    hasBed -> "Breaks pause at bedtime. Set a wake time if no wake-up reminder is scheduled."
                    hasWake -> "Your morning break timer starts after your wake-up."
                    else -> "Add a Sleep or Wake up routine to use your planned sleep times."
                })
                if (hasBed) ClockField("Wake time if none is scheduled", clockText(fallbackWake)) {
                    parseTime(it)?.let { minute -> fallbackWake = minute }
                }
            }
            if (crossesQuiet && !blockedByQuiet && !duringQuiet) Toggle(if (recurring) "Allow breaks during quiet hours" else "Alert during quiet hours this session", duringQuiet) { duringQuiet = it }
          }
        }
        val nextStart = periods.firstOrNull { it.start > now }
        if (nextStart != null) Caption("Next work period starts at ${breakTime(nextStart.start, now)}.")
        periods.firstOrNull()?.takeIf { it.endsAtBedtime }?.let { Caption("Breaks pause at ${breakTime(it.end, now)} for bedtime.") }
        val summary = when {
            recurring && dayMask == 0 -> "Choose at least one workday."
            recurring && workStart == workEnd -> "Choose different start and finish times."
            first != null -> {
                val label = if (first.category == "workEnd") "Final break" else "First break"
                "$label at ${breakTime(first.whenMs, now)}"
            }
            blockedByQuiet -> "All breaks fall in quiet hours."
            periods.isEmpty() && followSleep -> "No work period falls outside your sleep schedule."
            today(now) in plan.pausedDays -> "Reminders are paused today."
            else -> "No break fits these hours. Check your interval, work hours and quiet hours."
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Glyph(if (first == null) Symbol.Moon else Symbol.Clock, size = 17.dp, tint = colors.primary)
            Caption(summary)
        }
        if (blockedByQuiet || duringQuiet) {
            Toggle(if (recurring) "Allow breaks during quiet hours" else "Alert during quiet hours this session", duringQuiet) { duringQuiet = it }
        }
        if (work.hours != null) TextButton(onClick = disableHours) { Text(com.personalhealth.core.ui.appText("Turn off work hours")) }
    }
}
