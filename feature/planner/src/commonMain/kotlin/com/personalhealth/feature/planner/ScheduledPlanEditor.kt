package com.personalhealth.feature.planner

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role as ControlRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.*
import com.personalhealth.core.ui.*
import kotlinx.datetime.TimeZone

private val dietMealSaver = listSaver<List<DietMeal>, Any>(
    save = { meals -> listOf(3) + meals.flatMap { listOf(it.name, it.minute, it.instructions, it.occasion.name, it.substitutes.joinToString("\n")) } },
    restore = { fields ->
        val rows = when (fields.firstOrNull()) {
            3 -> fields.drop(1).chunked(5)
            2 -> fields.drop(1).chunked(4)
            else -> fields.chunked(3)
        }
        rows.map { row ->
            val occasion = (row.getOrNull(3) as? String)?.let(MealOccasion::valueOf) ?: MealOccasion.CUSTOM
            val substitutes = (row.getOrNull(4) as? String).orEmpty().lines().filter { it.isNotBlank() }
            DietMeal(row[0] as String, row[1] as Int, row[2] as String, occasion, substitutes)
        }
    }
)

private val studySessionSaver = listSaver<List<StudySession>, String>(
    save = { sessions -> listOf("v1") + sessions.flatMap { listOf(it.id, it.subject, it.date, it.minute.toString()) } },
    restore = { values ->
        if (values.firstOrNull() != "v1") emptyList() else values.drop(1).chunked(4).map {
            StudySession(it[0], it[1], it[2], it[3].toInt())
        }
    }
)

@Composable internal fun ScheduledPlanEditor(
    plan: Plan, original: Routine?, kind: Kind, personId: String, typePicker: @Composable () -> Unit,
    onSave: (List<Routine>) -> Unit, onArchive: (Routine) -> Unit, onClose: () -> Unit, initialTitle: String? = null,
    wizardMode: Boolean = false, wizardActive: Boolean = true, onWizardBack: (() -> Unit)? = null
) {
    val defaults = plan.prefs.routineDefaults
    val diet = kind == Kind.DIET
    val exam = kind == Kind.EXAM
    val assignment = kind == Kind.ASSIGNMENT
    val zone = original?.zone?.let(TimeZone::of) ?: TimeZone.currentSystemDefault()
    var name by rememberSaveable { mutableStateOf(original?.title ?: initialTitle.orEmpty()) }
    var person by rememberSaveable { mutableStateOf(original?.person ?: personId) }
    var date by rememberSaveable { mutableStateOf(original?.start ?: if (diet) today() else shiftDay(today(), 1)) }
    var end by rememberSaveable { mutableStateOf(original?.end.orEmpty()) }
    var minute by rememberSaveable { mutableIntStateOf(original?.times?.firstOrNull() ?: kind.minute) }
    var reminderTiming by rememberReminderTiming(original?.reminderTiming ?: defaults.reminderTiming)
    var priority by rememberSaveable { mutableStateOf(original?.priority ?: defaults.priority) }
    var priorities by rememberReminderPriorities(original?.reminderPriorities.orEmpty())
    var note by rememberSaveable { mutableStateOf(original?.note.orEmpty()) }
    var alert by rememberSaveable { mutableStateOf(original?.alert ?: (defaults.alert != DefaultAlert.OFF)) }
    var ring by rememberSaveable { mutableStateOf(original?.ring ?: defaults.alert.rings(kind)) }
    var meals by rememberSaveable(stateSaver = dietMealSaver) { mutableStateOf(original?.dietMeals.orEmpty()) }
    var studySessions by rememberSaveable(stateSaver = studySessionSaver) {
        mutableStateOf(original?.studySessions?.takeIf { it.isNotEmpty() } ?: if (exam && original != null) {
            listOf(StudySession("legacy-${original.id}", original.title, original.start, original.times.firstOrNull() ?: kind.minute))
        } else emptyList())
    }
    val initialReminders = original?.studyReminders ?: if (original == null) {
        StudyReminders(advanceMinute = defaults.minute(RoutineTimeSlot.ADVANCE))
    } else StudyReminders()
    var daysBefore by rememberSaveable { mutableIntStateOf(initialReminders.daysBefore) }
    var advanceMinutesBefore by rememberSaveable { mutableIntStateOf(initialReminders.advanceMinutesBefore ?: 0) }
    var advanceMinute by rememberSaveable { mutableIntStateOf(initialReminders.advanceMinute) }
    var minutesBefore by rememberSaveable { mutableIntStateOf(if (exam && ring && initialReminders.minutesBefore == 0) DEFAULT_EXAM_ALARM_MINUTES else initialReminders.minutesBefore) }
    var atEvent by rememberSaveable { mutableStateOf(initialReminders.atEvent) }
    val reminders = StudyReminders(daysBefore, advanceMinute, minutesBefore, atEvent,
        advanceMinutesBefore.takeIf { it > 0 })
    val alertsEnabled = alert && (diet || reminders.hasReminderTime || reminderTiming.offsets.isNotEmpty())
    val alertSessions = if (exam) studySessions else listOf(StudySession("event", "", date, minute))
    val eventMinutes = if (exam) studySessions.map { it.minute }.distinct() else listOf(minute)
    var repeat by rememberSaveable { mutableStateOf(when {
        original == null -> if (defaults.repeat == DefaultRepeat.DAILY) RepeatMode.DAILY else RepeatMode.CUSTOM
        original.days == everyDay -> RepeatMode.DAILY
        original.days.isEmpty() -> RepeatMode.ONCE
        else -> RepeatMode.CUSTOM
    }) }
    var selectedDays by rememberSaveable(stateSaver = selectedDaysSaver) {
        mutableStateOf((original?.days ?: defaults.repeat.days).takeUnless { it == everyDay }.orEmpty())
    }
    LaunchedEffect(initialTitle, personId) {
        if (wizardMode && original == null) {
            name = initialTitle.orEmpty()
            person = personId
        }
    }
    val days = when {
        !diet || repeat == RepeatMode.ONCE -> emptySet()
        repeat == RepeatMode.DAILY -> everyDay
        else -> selectedDays
    }
    if (wizardMode && !wizardActive) return
    if (!diet || !wizardMode) Panel {
        if (wizardMode) SectionTitle(if (exam) "Exam details" else "Deadline details")
        else {
            typePicker()
            Field(when (kind) { Kind.DIET -> "Plan name"; Kind.EXAM -> "Exam plan name"; else -> "Assignment name" },
                name, { name = it.take(100) }, placeholder = when (kind) {
                    Kind.DIET -> "e.g. Training days"; Kind.EXAM -> "e.g. Midterm exams"; else -> "e.g. History essay"
                })
            if (plan.people.size > 1) SettingMenu("For whom", plan.name(person), plan.people.map { it.name }) { picked ->
                person = plan.people.first { it.name == picked }.id
            }
        }
        if (exam) {
            val nextSessionDate = studySessions.maxOfOrNull { it.date }?.let { shiftDay(it, 1) } ?: date
            ExamSessionList(studySessions, nextSessionDate, defaults.minute(Kind.EXAM), { studySessions = it })
            Field("Plan notes · optional", note, { note = it.take(800) }, single = false)
        } else if (!diet) {
            DayField(if (assignment) "Submission date" else "Exam date", date, { date = it })
            ClockField(if (assignment) "Due time" else "Starts at", clockText(minute)) { minute = parseTime(it) ?: minute }
            if (zone != TimeZone.currentSystemDefault()) Caption("Event time zone · ${zone.id}")
            Field("Submission details · optional", note, { note = it.take(800) }, single = false)
        }
    }
    if (diet) Panel { DietMealList(meals, defaults) { meals = it } }
    Panel {
        SectionTitle(if (diet) "Schedule" else "Reminders · optional")
        RoutinePriorityField(priority, { priority = it }, if (diet) meals.map { it.minute } else emptyList(),
            priorities, { priorities = it })
        if (diet) {
            RepeatSchedule(repeat, selectedDays, { repeat = it }, { selectedDays = it })
            DayField(if (repeat == RepeatMode.ONCE) "Date" else "Starts on", date, { date = it })
            if (repeat != RepeatMode.ONCE) DayField("Ends on · optional", end, { end = it })
        }
        if (exam) {
            val modes = listOf("Off", "Notification", "Alarm before exam")
            SettingMenu("Alert", modes[if (!alertsEnabled) 0 else if (ring) 2 else 1], modes,
                detail = { when (it) {
                    "Off" -> "Keep the exam in your plan"
                    "Notification" -> "Choose when to receive reminders"
                    else -> "Ring beforehand and notify quietly at the start"
                } }) { mode ->
                alert = mode != "Off"
                ring = mode == "Alarm before exam"
                if (ring && minutesBefore == 0) minutesBefore = DEFAULT_EXAM_ALARM_MINUTES
                if (ring || (alert && !reminders.hasReminderTime)) atEvent = true
            }
        } else ReminderStyle(alertsEnabled, ring) { enabled, ringing ->
            alert = enabled
            ring = ringing
            if (!diet && enabled && (ringing || !reminders.hasReminderTime)) atEvent = true
        }
        if (!diet && !alertsEnabled) Caption(if (assignment) "This deadline stays in your plan without alerts." else "This exam stays in your plan without alerts.")
        if (alertsEnabled && !diet) {
            if (exam) Caption("These reminder settings apply to every subject in this plan.")
            LeadPicker("Advance notice", daysBefore, listOf(0,1,2,3,7,14), "day",
                customMinutes = advanceMinutesBefore.takeIf { it > 0 },
                chooseMinutes = { advanceMinutesBefore = it; daysBefore = 0 }) {
                daysBefore = it
                advanceMinutesBefore = 0
            }
            if (daysBefore > 0) {
                ClockField("Notify me at", clockText(advanceMinute)) { advanceMinute = parseTime(it) ?: advanceMinute }
                val nextNotice = alertSessions.filter { validDay(it.date) }.map { session ->
                    session to timeOn(shiftDay(session.date, -daysBefore), advanceMinute, zone)
                }.minByOrNull { it.second }
                if (nextNotice != null) {
                    val (session, at) = nextNotice
                    val local = localTime(at, zone)
                    val subject = session.subject.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
                    Caption("$subject${dateLabel(local.date.toString())} · ${clockText(local.hour * 60 + local.minute)}" +
                        if (at <= nowMs()) " · Already passed" else "")
                }
            }
            if (advanceMinutesBefore > 0) {
                val nextNotice = alertSessions.filter { validDay(it.date) }.map { session ->
                    session to (timeOn(session.date, session.minute, zone) - advanceMinutesBefore * 60_000L)
                }.minByOrNull { it.second }
                if (nextNotice != null) {
                    val (session, at) = nextNotice
                    val local = localTime(at, zone)
                    val subject = session.subject.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
                    val whenText = "$subject${dateLabel(local.date.toString())} · ${clockText(local.hour * 60 + local.minute)}"
                    Caption("${advanceMinutesBefore} minute${if (advanceMinutesBefore == 1) "" else "s"} before · $whenText" +
                        if (at <= nowMs()) " · Already passed" else "")
                }
            }
            val examAlarm = exam && ring
            LeadPicker(if (examAlarm) "Ring before the exam" else "Shortly before", minutesBefore,
                if (examAlarm) listOf(5,15,30,60,120) else listOf(0,5,15,30,60,120), "minute") { minutesBefore = it }
            if (examAlarm) {
                val nextSession = studySessions.filter { validDay(it.date) }.minByOrNull { timeOn(it.date, it.minute, zone) }
                if (nextSession != null) {
                    val alarmAt = timeOn(nextSession.date, nextSession.minute, zone) - minutesBefore * 60_000L
                    val alarm = localTime(alarmAt, zone)
                    val display = "${nextSession.subject} · ${dateLabel(alarm.date.toString())} · ${clockText(alarm.hour * 60 + alarm.minute)}"
                    Caption(if (alarmAt <= nowMs()) "Alarm time has passed · $display" else "Next alarm · $display")
                }
            }
            Toggle(if (assignment) "At the submission deadline" else "Quiet notification at exam start", atEvent) {
                atEvent = it
                if (!exam && !it) ring = false
            }
            if (assignment) Caption(if (ring) "Advance notices are notifications. The alarm rings at the submission deadline."
                else "Student reminders can arrive during quiet hours and paused days.")
        }
        if (alert) ReminderTimingField(reminderTiming,
            if (diet) meals.map { it.minute } else if (exam) eventMinutes else listOf(minute),
            studentEvent = !diet) { reminderTiming = it }
        if (diet && alert && plan.prefs.quiet) {
            val quietMeals = meals.filter { plan.prefs.isQuietAt(it.minute) }
            if (quietMeals.isNotEmpty()) Caption("Silent during quiet hours · ${quietMeals.joinToString { it.name }}")
        }
    }
    val futureEvent = when {
        diet -> true
        exam -> studySessions.isNotEmpty() && studySessions.all { session ->
            if (!validDay(session.date)) false else {
                val unchanged = original?.studySessions?.firstOrNull { it.id == session.id } == session ||
                    (original != null && original.studySessions.isEmpty() && original.title == session.subject &&
                        original.start == session.date && original.times.singleOrNull() == session.minute)
                timeOn(session.date, session.minute, zone) > nowMs() || unchanged
            }
        }
        else -> !validDay(date) || timeOn(date, minute, zone) > nowMs() ||
            (original?.start == date && original.times.singleOrNull() == minute)
    }
    if (!futureEvent) Caption(if (exam) "Add subjects with upcoming exam times." else "Choose an upcoming date and time.")
    else if (!diet && !exam && alertsEnabled && !atEvent && reminderTiming.offsets.isEmpty() && validDay(date) && reminders.advanceTimes(date, minute, zone).none { it > nowMs() })
        Caption("Your selected reminder times have passed. You can still save this in your plan.")
    val timingMinutes = if (diet) meals.map { it.minute } else if (exam) eventMinutes else listOf(minute)
    val scheduleValid = if (exam) studySessions.isNotEmpty() && studySessions.size <= 30 && studySessions.all {
        it.subject.isNotBlank() && validDay(it.date) && it.minute in 0..1439
    } else validDay(date)
    val valid = (!alert || reminderTiming.offsets.all { it.fitsTimes(timingMinutes) }) && name.isNotBlank() && scheduleValid && futureEvent &&
        (!diet || (meals.isNotEmpty() && (repeat == RepeatMode.ONCE ||
            (days.isNotEmpty() && (end.isBlank() || (validDay(end) && end >= date))))))
    if (original != null) {
        var confirm by rememberSaveable { mutableStateOf(false) }
        MenuRow(Symbol.Trash, "Archive ${kind.label.lowercase()}") { confirm = true }
        if (confirm) PickerPanel("Archive ${original.title}?", { confirm = false },
            footer = { FormActionRow("Archive", true, { confirm = false }) { onArchive(original) } }) {
            Caption("Future reminders stop. Your records stay on this device.")
        }
    }
    FormSubmit(when (kind) { Kind.DIET -> "Save diet plan"; Kind.EXAM -> "Save exam plan"; else -> "Save assignment" }, valid,
        if (wizardMode) onWizardBack ?: onClose else onClose, if (wizardMode) "Back" else "Cancel") {
        val times = if (diet) meals.map { it.minute }.distinct().sorted()
            else if (exam) studySessions.map { it.minute }.distinct().sorted() else listOf(minute)
        val eventStart = if (exam) studySessions.minOf { it.date } else date
        onSave(listOf(Routine(original?.id ?: newId(), name.trim(), kind, person, original?.owner ?: plan.people.first { it.role == Role.SELF }.id,
            eventStart, times, days, end.takeIf { diet && days.isNotEmpty() && it.isNotBlank() }, note.trim(), alertsEnabled,
            zone = if (diet) null else zone.id, ring = alertsEnabled && ring && (diet || exam || atEvent),
            studyReminders = if (diet) null else reminders,
            reminderTiming = reminderTiming, dietMeals = meals.sortedBy { it.minute }, priority = priority,
            reminderPriorities = priorities.filterKeys { it in times },
            studySessions = if (exam) studySessions.sortedWith(compareBy<StudySession> { it.date }.thenBy { it.minute }) else emptyList())))
    }
}

@Composable private fun ExamSessionList(
    sessions: List<StudySession>, defaultDate: String, defaultMinute: Int, change: (List<StudySession>) -> Unit
) {
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var newSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    SectionTitle("Subjects and exam times")
    Caption("Add each subject once. Give every exam its own date and start time.")
    if (sessions.isEmpty()) Caption("No subjects yet. Add one to build your exam plan.")
    for (session in sessions.sortedWith(compareBy<StudySession> { it.date }.thenBy { it.minute })) {
        RoutineListRow(Symbol.Book, session.subject.ifBlank { "Add subject name" },
            "${if (validDay(session.date)) dateLabel(session.date) else "Choose a date"} · ${clockText(session.minute)}",
            { editingId = session.id; newSessionId = null })
    }
    if (sessions.size < 30) TextButton(onClick = {
        val session = StudySession(newId(), "", defaultDate.takeIf(::validDay) ?: shiftDay(today(), 1), defaultMinute)
        change(sessions + session)
        editingId = session.id
        newSessionId = session.id
    }) { Text(com.personalhealth.core.ui.appText("Add a subject")) }

    val id = editingId
    val session = sessions.firstOrNull { it.id == id }
    if (id != null && session != null) key(id) {
        var subject by rememberSaveable { mutableStateOf(session.subject) }
        var date by rememberSaveable { mutableStateOf(session.date) }
        var minute by rememberSaveable { mutableIntStateOf(session.minute) }
        fun discard() {
            if (newSessionId == id) change(sessions.filterNot { it.id == id })
            editingId = null
            newSessionId = null
        }
        val valid = subject.isNotBlank() && validDay(date) && minute in 0..1439
        PickerPanel("Exam subject", ::discard, footer = {
            FormActionRow("Save subject", valid, ::discard) {
                change(sessions.map { if (it.id == id) it.copy(subject = subject.trim(), date = date, minute = minute) else it })
                editingId = null
                newSessionId = null
            }
        }) {
            Field("Subject name", subject, { subject = it.take(100) }, placeholder = "e.g. Biology")
            DayField("Exam date", date, { date = it })
            ClockField("Starts at", clockText(minute)) { minute = parseTime(it) ?: minute }
            Caption("This subject uses the exam plan’s reminder settings.")
            MenuRow(Symbol.Trash, "Remove this subject") {
                change(sessions.filterNot { it.id == id })
                editingId = null
                newSessionId = null
            }
        }
    }
}

@Composable private fun LeadPicker(
    label: String, value: Int, options: List<Int>, unit: String,
    customMinutes: Int? = null, chooseMinutes: ((Int) -> Unit)? = null,
    choose: (Int) -> Unit,
) {
    fun format(n: Int, amountUnit: String = unit): String {
        if (n == 0) return "Off"
        val unitText = when (amountUnit) {
            "day" -> if (n == 1) "day" else "days"
            else -> if (n == 1) "minute" else "minutes"
        }
        return "$n $unitText before"
    }
    var custom by rememberSaveable { mutableStateOf(false) }
    val choices = (options + value).distinct().sorted()
    val selected = customMinutes?.takeIf { it > 0 }?.let { format(it, "minute") } ?: format(value)
    SettingMenu(label, selected, choices.map(::format) + "Custom interval") { picked ->
        if (picked == "Custom interval") custom = true else choose(choices.first { format(it) == picked })
    }
    if (custom) {
        var intervalUnit by rememberSaveable {
            mutableStateOf(if (customMinutes != null && customMinutes > 0) "minute" else unit)
        }
        val max = when {
            intervalUnit == "day" -> 30
            chooseMinutes != null -> 43_200
            else -> 1440
        }
        val initialValue = if (intervalUnit == "minute" && chooseMinutes != null) customMinutes else value
        var draft by rememberSaveable { mutableStateOf(initialValue?.takeIf { it > 0 }?.toString().orEmpty()) }
        val number = draft.toIntOrNull()
        PickerPanel(label, { custom = false }, footer = {
            FormActionRow("Use interval", number != null && number in 1..max, { custom = false }) {
                number?.let {
                    if (intervalUnit == "minute" && chooseMinutes != null) chooseMinutes(it) else choose(it)
                }
                custom = false
            }
        }) {
            if (chooseMinutes != null) Choices(
                options = listOf("Days", "Minutes"),
                selected = setOf(if (intervalUnit == "day") "Days" else "Minutes"),
                pick = { intervalUnit = if (it == "Days") "day" else "minute" },
            )
            Field(if (intervalUnit == "day") "Days before" else "Minutes before", draft,
                { if (it.length <= 5 && it.all(Char::isDigit)) draft = it }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
            Caption("Choose 1–$max ${if (intervalUnit == "day") "days" else "minutes"}.")
        }
    }
}

private data class DietMealGroupKey(val name: String, val instructions: String, val occasion: MealOccasion, val substitutes: List<String>)

@Composable private fun DietMealList(meals: List<DietMeal>, defaults: RoutineDefaults, change: (List<DietMeal>) -> Unit) {
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    SectionTitle("Meals and drinks")
    if (meals.isEmpty()) Caption("Choose a meal or drink and when to have it.")
    val groups = meals.groupBy { DietMealGroupKey(it.name, it.instructions, it.occasion, it.substitutes) }
        .values.map { it.sortedBy(DietMeal::minute) }.sortedBy { it.first().minute }
    groups.forEachIndexed { index, items ->
        DietItemRow(items.first(), items.map(DietMeal::minute), { editing = index })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    if (meals.groupBy { it.minute }.values.any { it.size > 1 })
        Caption("Different foods scheduled at the same time share one reminder and are logged together.")
    if (meals.size < MAX_DAILY_TIMES) MenuRow(Symbol.Plus, "Add food or drink") { editing = -1 }
    val index = editing
    if (index >= 0) key(index) {
        val existing = groups.getOrNull(index).orEmpty()
        DietItemSheet(existing, defaults, MAX_DAILY_TIMES - meals.size + existing.size,
            { editing = -1 }, { replacements ->
                val oldKey = existing.firstOrNull()?.let { DietMealGroupKey(it.name, it.instructions, it.occasion, it.substitutes) }
                val kept = if (oldKey == null) meals else meals.filterNot {
                    DietMealGroupKey(it.name, it.instructions, it.occasion, it.substitutes) == oldKey
                }
                change((kept + replacements).sortedBy { it.minute })
                editing = -1
            })
    }
}

@Composable private fun DietItemRow(item: DietMeal, times: List<Int>, edit: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        RoutineListRow(
            if (item.occasion == MealOccasion.DRINK) Symbol.Water else Symbol.Meal,
            item.name,
            "${item.occasion.label} · ${times.sorted().joinToString(" · ", transform = ::clockText)}",
            edit
        )
        if (times.size > 1) Caption("Reminder repeats at each listed time.")
        if (item.instructions.isNotBlank()) Caption(item.instructions)
        item.substituteLabel?.let { Caption(it) }
    }
}

@Composable private fun DietItemSheet(items: List<DietMeal>, defaults: RoutineDefaults, capacity: Int, dismiss: () -> Unit, save: (List<DietMeal>) -> Unit) {
    val item = items.firstOrNull()
    var name by rememberSaveable { mutableStateOf(item?.name.orEmpty()) }
    var instructions by rememberSaveable { mutableStateOf(item?.instructions.orEmpty()) }
    var substitutes by rememberSaveable { mutableStateOf(item?.substitutes.orEmpty().joinToString("\n")) }
    var editingSubstitutes by rememberSaveable { mutableStateOf(substitutes.isNotBlank()) }
    var occasion by rememberSaveable { mutableStateOf(item?.occasion) }
    var times by rememberSaveable { mutableStateOf(items.map(DietMeal::minute).distinct().sorted().ifEmpty { listOf(defaults.minute(RoutineTimeSlot.BREAKFAST)) }) }
    var explicitTime by rememberSaveable { mutableStateOf(item != null) }
    val itemName = name.trim().ifEmpty { occasion?.takeUnless { it == MealOccasion.CUSTOM }?.label.orEmpty() }
    PickerPanel(if (item == null) "Add food or drink" else "Edit food or drink", dismiss, footer = {
        FormActionRow("Save item", itemName.isNotEmpty() && times.size <= capacity, dismiss) {
            val choices = substitutes.lineSequence().map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(itemName, ignoreCase = true) }
                .distinctBy { it.lowercase() }.toList()
            save(times.map { DietMeal(itemName, it, instructions.trim(), occasion ?: MealOccasion.CUSTOM, choices) })
        }
    }) {
        SettingMenu("Occasion", occasion?.label ?: "Choose occasion", MealOccasion.entries.map { it.label }) { selected ->
            val choice = MealOccasion.entries.first { it.label == selected }
            occasion = choice
            if (!explicitTime && times.size == 1) defaults.mealMinute(choice)?.let { times = listOf(it) }
        }
        Field("Food or drink name", name, { name = it.take(100) }, placeholder = when (occasion) {
            MealOccasion.DRINK -> "e.g. Protein shake"
            else -> occasion?.takeUnless { it == MealOccasion.CUSTOM }?.label ?: "e.g. Biriyani"
        })
        DailyReminderTimes(times, { times = it; explicitTime = true }, singleLabel = "Reminder time")
        if (times.size < capacity) {
            Caption("Add another time to remind you about this item again each day. Each time can be checked off separately.")
            ReminderTimeOptions(times, false, null) { times = it; explicitTime = true }
        }
        Field("Food, portions or instructions", instructions, { instructions = it.take(800) }, single = false)
        if (editingSubstitutes) {
            Field("Substitutes · one per line", substitutes, { substitutes = it.take(800) }, single = false,
                placeholder = "Enter a food or drink and its portion")
        } else TextButton(onClick = { editingSubstitutes = true }) { Text(com.personalhealth.core.ui.appText("Add a substitute")) }
        if (item != null) MenuRow(Symbol.Trash, "Remove item") { save(emptyList()) }
    }
}
