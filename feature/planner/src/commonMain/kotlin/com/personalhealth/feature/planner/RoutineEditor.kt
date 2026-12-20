package com.personalhealth.feature.planner

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.personalhealth.core.designsystem.*
import com.personalhealth.core.designsystem.DurationFast
import com.personalhealth.core.designsystem.DurationSlow
import com.personalhealth.core.designsystem.DurationStagger
import com.personalhealth.core.designsystem.DurationStandard
import com.personalhealth.core.designsystem.EaseFast
import com.personalhealth.core.designsystem.EaseOut
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.ui.*
import kotlinx.datetime.TimeZone

@Composable fun RoutineEditor(plan: Plan, original: Routine?, initial: Kind, personId: String,
    onSave:(List<Routine>)->Unit, onArchive:(Routine)->Unit, onClose:()->Unit, initialTitle:String?=null,
    onStepChange:()->Unit = {}, onBackChange: ((() -> Unit)?) -> Unit = {}) {
    val defaults = plan.prefs.routineDefaults
    var mealTimes by rememberMealTimes(defaults)
    var customMeal by rememberSaveable { mutableStateOf(initial == Kind.MEAL && !initialTitle.isNullOrBlank()) }
    val people=plan.people
    val creating = original == null
    val hasFamilyChoice = people.size > 1
    val scheduleStep = if (hasFamilyChoice) 2 else 1
    var creationStep by rememberSaveable { mutableIntStateOf(0) }
    var kind by rememberSaveable { mutableStateOf(original?.kind?:initial) }
    var typeChosen by rememberSaveable { mutableStateOf(original != null || initial != Kind.CUSTOM || initialTitle != null) }
    val language = LocalAppLanguage.current
    var title by rememberSaveable { mutableStateOf(original?.title ?: initialTitle ?: localizedCopy(initial.defaultTitle, language).takeUnless { initial==Kind.CUSTOM }.orEmpty()) }
    var who by rememberSaveable { mutableStateOf(original?.person?:personId) }
    var owner by rememberSaveable { mutableStateOf(original?.owner?:people.first().id) }
    var start by rememberSaveable { mutableStateOf(original?.start?:today()) }
    var end by rememberSaveable { mutableStateOf(original?.end.orEmpty()) }
    var times by rememberSaveable { mutableStateOf(original?.times?.joinToString(", ") { clockText(it) } ?: clockText(defaults.minute(initial))) }
    var repeatMode by rememberSaveable { mutableStateOf(when {
        original == null && initial.clinical -> RepeatMode.ONCE
        original == null -> if (defaults.repeat == DefaultRepeat.DAILY) RepeatMode.DAILY else RepeatMode.CUSTOM
        original.days.isEmpty() -> RepeatMode.ONCE
        original.days == everyDay -> RepeatMode.DAILY
        else -> RepeatMode.CUSTOM
    }) }
    var customDays by rememberSaveable(stateSaver = selectedDaysSaver) {
        mutableStateOf((original?.days ?: defaults.repeat.days).takeUnless { it == everyDay }.orEmpty())
    }
    val repeats = repeatMode != RepeatMode.ONCE
    val days = when (repeatMode) {
        RepeatMode.ONCE -> emptySet()
        RepeatMode.DAILY -> everyDay
        RepeatMode.CUSTOM -> customDays
    }
    var timing by rememberSaveable { mutableStateOf(original?.timing?:Timing.FIXED) }
    var windowStart by rememberSaveable { mutableStateOf<String?>(null) }
    var windowEnd by rememberSaveable { mutableStateOf(clockText(original?.windowEnd?:840)) }
    var delay by rememberSaveable { mutableStateOf((original?.wakeDelay?:30).toString()) }
    var prep by rememberSaveable { mutableStateOf(original?.prepareDayBefore?:false) }
    var note by rememberSaveable { mutableStateOf(original?.note.orEmpty()) }
    var ring by rememberSaveable { mutableStateOf(original?.ring ?: defaults.alert.rings(initial)) }
    var reminderTiming by rememberReminderTiming(original?.reminderTiming ?: defaults.reminderTiming)
    var alerts by rememberSaveable { mutableStateOf(original?.alert ?: (defaults.alert != DefaultAlert.OFF)) }
    var priority by rememberSaveable { mutableStateOf(original?.priority ?: defaults.priority) }
    var priorities by rememberReminderPriorities(original?.reminderPriorities.orEmpty())
    var archive by remember { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    var showPeople by rememberSaveable { mutableStateOf(false) }
    var datesAndNotes by rememberSaveable { mutableStateOf(false) }
    val expandedLabel = appText("Expanded")
    val collapsedLabel = appText("Collapsed")
    val cadence = if (repeats) repeatDaysLabel(days, language) else if (validDay(start)) dateLabel(start) else appText("One time")
    val slots=times.split(',').mapNotNull { parseTime(it.trim()) }
    fun changeTimes(values:List<Int>) { times=values.joinToString(", ",transform=::clockText) }
    val windowMinute = windowStart?.let(::parseTime) ?: slots.firstOrNull() ?: defaults.minute(kind)
    val mealSetup = kind == Kind.MEAL && original == null && !customMeal
    val selectedMeals = mealTimes.filter { it.selected }
    val flexible=!kind.clinical && kind!=Kind.WAKE
    val quietHours=plan.prefs.takeIf { alerts && flexible }
    val adults=people.filter { it.role!=Role.CHILD }
    val itemLabel = when (kind) {
        Kind.EXAM -> "exam"
        Kind.ASSIGNMENT -> "assignment"
        Kind.DIET -> "diet plan"
        else -> "routine"
    }
    val stepTitle = when {
        creationStep == 0 -> "What would you like to remember?"
        hasFamilyChoice && creationStep == 1 -> "Who is it for?"
        else -> "When should it happen?"
    }
    val stepSubtitle = when {
        creationStep == 0 -> "Choose a type and give it a clear name."
        hasFamilyChoice && creationStep == 1 -> "Choose the person who should get this reminder."
        else -> "Pick the time and days that work for you."
    }
    PageTitle(if (creating) stepTitle else "Edit $itemLabel",
        if (creating) stepSubtitle else if(people.size>1) "For ${plan.name(who)}" else null)
    if (creating) {
        RoutineCreationProgress(creationStep, scheduleStep + 1)
        if (hasFamilyChoice && creationStep == scheduleStep) Caption("For ${plan.name(who)}")
    }
    fun goToStep(step: Int) {
        creationStep = step
        onStepChange()
    }
    val currentStepChange by rememberUpdatedState(onStepChange)
    DisposableEffect(creating, creationStep) {
        onBackChange(if (creating && creationStep > 0) ({ creationStep--; currentStepChange() }) else null)
        onDispose { onBackChange(null) }
    }
    val typePicker: @Composable () -> Unit = {
        if(original==null) {
            val recipient = people.firstOrNull { it.id == who }
            val suggestedKinds = remember(recipient) { recipient?.routineIdeas().orEmpty().map { it.kind }.distinct() }
            RoutineTypePicker(kind,recipient?.role==Role.CHILD, recommended=suggestedKinds,
                recommendationLabel = if (recipient == null || recipient.role == Role.SELF) "For your day" else "For ${recipient.name}",
                hasStarter = initialTitle != null, onCustomName={title=it; typeChosen=true}) { item ->
                typeChosen = true
                if(item!=kind) {
                    if (item == Kind.MEAL) customMeal = title.isNotBlank() && title != localizedCopy(kind.defaultTitle, language)
                    if(title.isBlank() || title==localizedCopy(kind.defaultTitle, language))
                        title=if(item==Kind.CUSTOM) "" else localizedCopy(item.defaultTitle, language)
                    if (times == clockText(defaults.minute(kind))) {
                        times = clockText(defaults.minute(item))
                    }
                    if (alerts == (defaults.alert != DefaultAlert.OFF) && ring == defaults.alert.rings(kind)) {
                        ring = defaults.alert.rings(item)
                    }
                    if (item.clinical) repeatMode = RepeatMode.ONCE
                    else if (repeatMode != RepeatMode.CUSTOM) {
                        repeatMode = if (defaults.repeat == DefaultRepeat.DAILY) RepeatMode.DAILY else RepeatMode.CUSTOM
                    }
                    kind=item;timing=Timing.FIXED;windowStart=null;prep=false
                }
            }
        }
    }
    if (kind.studentEvent || kind == Kind.DIET) {
        key(kind) {
            ScheduledPlanEditor(plan, original, kind, who, typePicker, onSave, onArchive, onClose,
                initialTitle = title, wizardMode = creating,
                wizardActive = !creating || creationStep == scheduleStep,
                onWizardBack = { goToStep(if (hasFamilyChoice) 1 else 0) })
        }
        if (creating && creationStep == 0) {
            Panel {
                typePicker()
                Field(when (kind) { Kind.DIET -> "Plan name"; Kind.EXAM -> "Exam plan name"; else -> "Assignment name" },
                    title, { title = it.take(100) }, placeholder = when (kind) {
                        Kind.DIET -> "e.g. Training days"; Kind.EXAM -> "e.g. Midterm exams"; else -> "e.g. History essay"
                    })
            }
            val readyForDetails = typeChosen && title.isNotBlank()
            FormSubmit("Continue", readyForDetails, onClose) { goToStep(if (hasFamilyChoice) 1 else scheduleStep) }
            return
        }
        if (creating && hasFamilyChoice && creationStep == 1) {
            RoutinePersonStep(people, who) { who = it }
            FormSubmit("Continue", true, { goToStep(0) }, "Back") { goToStep(scheduleStep) }
            return
        }
        return
    }
    if (creating && creationStep == 0) {
        Panel {
            typePicker()
            if (mealSetup) {
                Caption("Next, add the meals or drinks you want to remember and choose their times.")
                TextButton(onClick={ customMeal=true; title="" }) { Text(com.personalhealth.core.ui.appText("Create a custom meal reminder")) }
            } else {
                if (kind == Kind.MEAL) TextButton(onClick={ customMeal=false; timing=Timing.FIXED }) {
                    Text(com.personalhealth.core.ui.appText("Choose breakfast, lunch or dinner"))
                }
                Field("Routine name",title,{title=it.replace('\n',' ').take(100)},single=false,placeholder="e.g. Evening walk")
            }
            if(kind==Kind.DOSE) Field("Instructions exactly as prescribed",note,{note=it.take(800)},false)
        }
        val setupReady = typeChosen && (mealSetup || title.isNotBlank()) && (kind != Kind.DOSE || note.isNotBlank())
        FormSubmit("Continue", setupReady, onClose) { goToStep(if (hasFamilyChoice) 1 else scheduleStep) }
        return
    }
    if (creating && hasFamilyChoice && creationStep == 1) {
        RoutinePersonStep(people, who) { who = it }
        FormSubmit("Continue", true, { goToStep(0) }, "Back") { goToStep(scheduleStep) }
        return
    }
    if (creating && (mealSetup || kind.clinical)) {
        Panel {
            if (mealSetup) {
                MealTimes(mealTimes,quietHours,{ customMeal=true; title=""; goToStep(0) }) { mealTimes=it }
            }
            if(kind.clinical) {
                SectionTitle("Care schedule")
                DayField(if(kind==Kind.VACCINE) "Card or clinic date · YYYY-MM-DD" else "Start date · YYYY-MM-DD",start,{start=it})
                if (adults.size > 1) SchedulePersonField("Caregiver", adults, owner) { owner = it }
            }
        }
    } else if (!creating) Panel {
        typePicker()
        if (mealSetup) {
            MealTimes(mealTimes,quietHours,{ customMeal=true; title="" }) { mealTimes=it }
        }
        if (!mealSetup) Field("Routine name",title,{title=it.replace('\n',' ').take(100)},single=false,placeholder="e.g. Evening walk")
        if(kind.clinical) DayField(if(kind==Kind.VACCINE) "Card or clinic date · YYYY-MM-DD" else "Start date · YYYY-MM-DD",start,{start=it})
        if(kind==Kind.DOSE) Field("Instructions exactly as prescribed",note,{note=it.take(800)},false)
        if (kind.clinical && adults.size > 1) SchedulePersonField("Caregiver", adults, owner) { owner = it }
    }
    if (!mealSetup) Panel {
        when(timing) {
            Timing.AFTER_WAKE -> Field("Minutes after recording wake-up",delay,{delay=it.take(3)})
            Timing.FIXED -> DailyReminderTimes(slots,::changeTimes,quietHours)
            Timing.WINDOW -> {
                ClockField("Window starts", clockText(windowMinute)) { windowStart = it }
                ClockField("Window ends",windowEnd,{windowEnd=it})
                if ((parseTime(windowEnd) ?: -1) <= windowMinute) Caption("Choose an end time after the start time.")
            }
        }
        if (timing==Timing.FIXED && flexible) ReminderTimeOptions(slots,true,quietHours,::changeTimes)
    }
    Panel {
        val delivery = if (alerts) alertLabel(true, ring) else "Alerts off"
        RoutineListRow(Symbol.Calendar, "More schedule settings", "$cadence · ${appText(delivery)}",
            { options = !options }, Modifier.semantics { stateDescription = if (options) expandedLabel else collapsedLabel }, expanded = options, translateTitle = true)
        AnimatedVisibility(
            visible = options,
            enter = expandVertically(
                animationSpec = tween(reducedDuration(DurationStandard, isPosition = true), easing = EaseOut),
                expandFrom = Alignment.Top
            ),
            exit = shrinkVertically(
                animationSpec = tween(reducedDuration(DurationFast, isPosition = true), easing = EaseFast),
                shrinkTowards = Alignment.Top
            )
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                RepeatSchedule(repeatMode, customDays, { repeatMode = it }, { customDays = it })
                if (!repeats && !kind.clinical) DayField("Reminder date", start, { start = it })
                if (!mealSetup && !kind.clinical && kind != Kind.WAKE) {
                    val modes = listOf("Specific time", "Time window", "After waking")
                    SettingMenu("Remind me", modes[timing.ordinal], modes) { timing = Timing.entries[modes.indexOf(it)] }
                }
                if (timing == Timing.FIXED && !flexible) ReminderTimeOptions(slots, false, quietHours, ::changeTimes)
                ReminderStyle(alerts, ring) { notify, loud -> alerts = notify; ring = loud }
                if (alerts) ReminderTimingField(reminderTiming, when {
                    mealSetup -> selectedMeals.map { it.minute }
                    timing == Timing.AFTER_WAKE -> emptyList()
                    timing == Timing.WINDOW -> listOf(windowMinute)
                    else -> slots
                }) { reminderTiming = it }
                RoutinePriorityField(priority, { priority = it }, when {
                    mealSetup -> selectedMeals.map { it.minute }
                    timing == Timing.FIXED -> slots
                    else -> emptyList()
                }, priorities, { priorities = it })
                if (kind == Kind.VISIT || kind == Kind.VACCINE) Toggle("Prepare the evening before", prep, { prep = it })
                if (people.size > 1 && !creating) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (!kind.clinical && adults.size > 1) {
                        val peopleSummary = if (who == owner) "${plan.name(who)} · Self-managed"
                            else "For ${plan.name(who)} · Managed by ${plan.name(owner)}"
                        RoutineListRow(Symbol.People, "People", peopleSummary, { showPeople = !showPeople },
                            Modifier.semantics { stateDescription = if (showPeople) expandedLabel else collapsedLabel }, expanded = showPeople)
                        if (showPeople) {
                            SchedulePersonField("Routine for", people, who) { who = it }
                            SchedulePersonField("Caregiver", adults, owner) { owner = it }
                        }
                    } else SchedulePersonField("Routine for", people, who) { who = it }
                } else if (people.size > 1 && creating && !kind.clinical && adults.size > 1) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SchedulePersonField("Caregiver", adults, owner) { owner = it }
                }
                if (repeats || kind != Kind.DOSE) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val detailsLabel = when {
                        !repeats -> "Notes"
                        kind == Kind.DOSE -> "End date"
                        else -> "Dates and notes"
                    }
                    val detailsSummary = listOfNotNull(
                        start.takeIf { repeats && !kind.clinical && validDay(it) && it != today() }?.let { "Starts ${dateLabel(it)}" },
                        end.takeIf { repeats && validDay(it) }?.let { "Ends ${dateLabel(it)}" },
                        "Note added".takeIf { kind != Kind.DOSE && note.isNotBlank() }
                    ).joinToString(" · ").ifEmpty { "Optional" }
                    SettingLine(detailsLabel, detailsSummary, { datesAndNotes = !datesAndNotes }, datesAndNotes)
                    if (datesAndNotes) {
                        if (repeats && !kind.clinical) DayField("Start date", start, { start = it })
                        if (repeats) DayField("End date · optional YYYY-MM-DD", end, { end = it })
                        if (kind != Kind.DOSE) Field("Notes · optional", note, { note = it.take(800) }, false)
                    }
                }
                if (original != null && plan.routines.any { it.id == original.id }) MenuRow(Symbol.Trash, "Archive routine", { archive = true })
            }
        }
    }
    val parsed=if(timing==Timing.AFTER_WAKE) listOf(0) else if(timing==Timing.WINDOW) listOf(windowMinute) else times.split(',').map { parseTime(it.trim()) }
    val timingMinutes = if (mealSetup) selectedMeals.map { it.minute } else if (timing == Timing.AFTER_WAKE) emptyList() else parsed.filterNotNull()
    val valid=(!alerts || reminderTiming.offsets.all { it.fitsTimes(timingMinutes) }) && (if(mealSetup) selectedMeals.isNotEmpty() else title.isNotBlank()) && validDay(start) && parsed.size in 1..MAX_DAILY_TIMES && parsed.none{it==null} && parsed.distinct().size==parsed.size &&
        (timing!=Timing.AFTER_WAKE || delay.toIntOrNull() in 0..720) &&
        (timing!=Timing.WINDOW || (parseTime(windowEnd) ?: -1) > windowMinute) &&
        (!repeats || (days.isNotEmpty() && (end.isBlank() || (validDay(end) && end>=start)))) && (kind!=Kind.DOSE || note.isNotBlank())
    val saveLabel = if (mealSetup && selectedMeals.size > 1) "Create meal reminders" else if (mealSetup) "Create meal reminder"
        else if (creating) "Create routine" else "Save changes"
    FormSubmit(saveLabel,valid,
        if (creating) ({ goToStep(if (hasFamilyChoice) 1 else 0) }) else onClose,
        if (creating) "Back" else "Cancel") {
        fun makeRoutine(name:String, minutes:List<Int>) = Routine(original?.id?:newId(),name,kind,who,owner,start,minutes,
            days,end.takeIf{repeats && it.isNotBlank()},note.trim(),alerts,
            zone=if(kind.clinical) original?.zone?:TimeZone.currentSystemDefault().id else null,
            timing=timing,windowEnd=if(timing==Timing.WINDOW) parseTime(windowEnd) else null,wakeDelay=delay.toIntOrNull()?:30,prepareDayBefore=prep,sourceUpdateId=original?.sourceUpdateId,ring=ring,
            reminderTiming = reminderTiming,
            priority = if (mealSetup) priorities[minutes.single()] ?: priority else priority,
            reminderPriorities = if (mealSetup || timing != Timing.FIXED) emptyMap() else priorities.filterKeys { it in minutes },
            workBreakSlot = original?.workBreakSlot ?: false)
        onSave(if (mealSetup) selectedMeals.map { makeRoutine(localizedCopy(it.name, language), listOf(it.minute)) }
            else listOf(makeRoutine(title.trim(), parsed.filterNotNull().sorted())))
    }
    if(archive && original!=null) {
        ModalBackdropBlur()
        AlertDialog(onDismissRequest={archive=false},title={Text(com.personalhealth.core.ui.appText("Archive this routine?"))},
            text={Text(com.personalhealth.core.ui.appText("Future reminders stop. Its history stays on this device."))},
            confirmButton={TextButton(onClick={onArchive(original)}){Text(com.personalhealth.core.ui.appText("Archive"))}},
            dismissButton={TextButton(onClick={archive=false}){Text(com.personalhealth.core.ui.appText("Cancel"))}})
    }
}

@Composable
private fun RoutineCreationProgress(step: Int, total: Int) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            repeat(total) { index ->
                Surface(
                    modifier = Modifier.weight(1f).height(4.dp),
                    shape = MaterialTheme.shapes.small,
                    color = if (index <= step) colors.primary else colors.outlineVariant,
                    content = {}
                )
            }
        }
        Caption(appTextFormat("Step %s of %s", step + 1, total))
    }
}

@Composable
private fun RoutinePersonStep(people: List<Person>, selectedId: String, select: (String) -> Unit) {
    Panel {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            people.forEach { member ->
                PickerOption(member.name, member.id == selectedId, { select(member.id) },
                    Modifier.fillMaxWidth(), symbol = Symbol.Person, detail = member.role.label)
            }
        }
    }
}

@Composable
private fun SchedulePersonField(label: String, people: List<Person>, selectedId: String, select: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingLine(label, people.firstOrNull { it.id == selectedId }?.name ?: "Choose person", { open = true })
    if (open) PickerPanel(label, { open = false }) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (person in people) {
                PickerOption(person.name, person.id == selectedId, {
                    select(person.id)
                    open = false
                }, Modifier.fillMaxWidth(), symbol = Symbol.Person, detail = person.role.label)
            }
        }
    }
}

@Composable fun Planner(
    plan: Plan,
    onEdit: (Routine) -> Unit,
    onAdd: () -> Unit,
    onWeek: (String) -> Unit,
    onSubmission: ((Due) -> Unit)? = null,
    onStarter: ((RoutineStarter) -> Unit)? = null
) {
    val day = today()
    val language = LocalAppLanguage.current
    val active = remember(plan.routines) { plan.routines.filterNot { it.archived } }
    val week = remember(plan, day) {
        val monday = shiftDay(day, 1 - weekday(day))
        (0..6).map { index -> val date = shiftDay(monday, index); date to dueForDay(plan, date).size }
    }
    val activeCount = if (active.isEmpty()) appText("No reminders yet")
        else if (active.size == 1) appTextFormat("%s active routine", active.size)
        else appTextFormat("%s active routines", active.size)
    
    val self = plan.people.firstOrNull { it.role == Role.SELF }
    val starters = remember(self?.lifestyle, active) {
        self?.lifestyle?.starters().orEmpty().filterNot { idea ->
            active.any { it.person == self?.id && it.title.equals(idea.title, true) }
        }
    }
    
    val routineGroups = remember(active, plan, language) {
        listOf(
            "Exams and deadlines" to active.filter { it.kind.studentEvent }.sortedWith(compareBy({ it.start }, { it.times.first() })),
            "Diet plans" to active.filter { it.kind == Kind.DIET },
            "Recurring routines" to active.filter { it.days.isNotEmpty() && it.kind != Kind.DIET },
            "One-time plans" to active.filter { it.days.isEmpty() && !it.kind.studentEvent && it.kind != Kind.DIET }.sortedBy { it.start }
        ).filter { (_, routines) -> routines.isNotEmpty() }
    }
    
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageTitle("Your plan", activeCount) {
            AddRoutineButton(onAdd)
        }

        if (active.isNotEmpty()) {
            val colors = MaterialTheme.colorScheme
            GlassSurface(accent = true) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(appText("This week"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { onWeek(day) }) {
                            Text(appText("View week"), color = colors.onSecondaryContainer)
                        }
                    }
                    PremiumWeekStrip(week, day, onWeek)
                }
            }
        }

        if (starters.isNotEmpty() && onStarter != null) PremiumSuggestionsSection(starters, onStarter)

        routineGroups.forEach { (name, routines) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(appText(name), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Text(routines.size.toString(), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                routines.forEachIndexed { index, r ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val time = if (r.studySessions.isNotEmpty()) {
                        val sessions = r.studySessions.sortedWith(compareBy<StudySession> { it.date }.thenBy { it.minute })
                        appTextFormat("%s subjects · %s–%s", sessions.size,
                            dateLabel(sessions.first().date), dateLabel(sessions.last().date))
                    } else when (r.timing) {
                        Timing.AFTER_WAKE -> appTextFormat("%s min after waking", r.wakeDelay)
                        Timing.WINDOW -> "${clockText(r.times.first())}–${clockText(r.windowEnd!!)}"
                        Timing.FIXED -> if (r.times.size > 1)
                            appTextFormat("%s times · %s–%s", r.times.size, clockText(r.times.min()), clockText(r.times.max()))
                        else clockText(r.times.single())
                    }
                    val days = if (r.studySessions.isNotEmpty()) "" else if (r.days.isEmpty()) dateLabel(r.start) else repeatDaysLabel(r.days, language)
                    val events = if (r.studySessions.isNotEmpty()) r.studySessions.map { session ->
                        Due(r, session.date, session.minute,
                            timeOn(session.date, session.minute, r.zone?.let(TimeZone::of) ?: TimeZone.currentSystemDefault()), session)
                    } else if (r.kind.studentEvent) {
                        val minute = r.times.single()
                        listOf(Due(r, r.start, minute,
                            timeOn(r.start, minute, r.zone?.let(TimeZone::of) ?: TimeZone.currentSystemDefault())))
                    } else emptyList()
                    val recorded = events.mapNotNull { due -> plan.records.firstOrNull { it.key == due.key } }
                    val status = when {
                        events.isEmpty() || recorded.isEmpty() -> ""
                        r.kind == Kind.ASSIGNMENT && recorded.singleOrNull()?.outcome != Outcome.SKIPPED -> appText("Submitted")
                        r.studySessions.isNotEmpty() -> appTextFormat("%s of %s recorded", recorded.size, events.size)
                        recorded.singleOrNull()?.outcome == Outcome.SKIPPED -> appText("Skipped")
                        else -> appText("Recorded")
                    }
                    val detail = listOfNotNull(time, days.takeIf { it.isNotBlank() },
                        plan.name(r.person).takeIf { plan.people.size > 1 }, status.takeIf { it.isNotBlank() })
                        .joinToString(" · ")
                    RoutineListRow(r.kind.symbol(), r.title, detail, { onEdit(r) })
                    val deadline = events.singleOrNull()
                    if (onSubmission != null && r.kind == Kind.ASSIGNMENT && deadline != null && recorded.isEmpty()) {
                        TextButton(onClick = { onSubmission(deadline) }) { Text(appText("Record submission")) }
                    }
                }
            }
        }
    }
}
