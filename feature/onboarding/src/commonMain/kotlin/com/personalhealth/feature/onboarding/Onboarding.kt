package com.personalhealth.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import com.personalhealth.core.designsystem.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role as UiRole
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.ui.*

private data class FocusDraft(val kind:Kind, val title:String=kind.defaultTitle,
    val time:String=clockText(kind.minute), val alerts:Boolean=true, val ring:Boolean=false,
    val priority:RoutinePriority=RoutinePriority.NORMAL, val reminderTiming: ReminderTiming = ReminderTiming()) {
    val minutes get()=time.split(',').mapNotNull { parseTime(it.trim()) }
}

private val focusSaver=listSaver<List<FocusDraft>,String>(
    save={drafts->listOf("v3") + drafts.flatMap { listOf(it.kind.name,it.title,it.time,it.alerts.toString(),it.ring.toString(),it.priority.name,encodeReminderTiming(it.reminderTiming)) }},
    restore={items->
        val rows = if (items.firstOrNull()=="v3") items.drop(1).chunked(7) else if (items.firstOrNull()=="v2") items.drop(1).chunked(6) else items.chunked(5)
        rows.map { FocusDraft(Kind.valueOf(it[0]),it[1],it[2],it[3]=="true",it[4]=="true",it.getOrNull(5)?.let(RoutinePriority::valueOf) ?: RoutinePriority.NORMAL,it.getOrNull(6)?.let(::decodeReminderTiming) ?: ReminderTiming()) }
    }
)

@Composable fun Onboarding(onStepChange: () -> Unit = {}, onBackChange:((()->Unit)?)->Unit = {}, onOtherPlan: ((Person, Kind, Prefs) -> Unit)? = null, androidPlatform: Boolean = false, onStart: (Person,Person?,List<Routine>,Prefs)->Unit) {
    var lifestyle by rememberLifestyle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var defaults by rememberRoutineDefaults()
    var name by rememberSaveable { mutableStateOf("") }
    var child by rememberSaveable { mutableStateOf("") }
    var childStage by rememberSaveable { mutableStateOf<ChildStage?>(null) }
    var childLifestyle by rememberLifestyle()
    var childActivity by rememberSaveable { mutableStateOf("") }
    val childProfile = Person("", child.trim(), Role.CHILD, lifestyle = childLifestyle,
        childStage = childStage, activity = childActivity)
    var drafts by rememberSaveable(stateSaver=focusSaver) { mutableStateOf(emptyList<FocusDraft>()) }
    var date by rememberSaveable { mutableStateOf("") }
    var meals by rememberMealTimes()
    var customMeal by rememberSaveable { mutableStateOf(false) }
    val hasVaccine=drafts.any{it.kind==Kind.VACCINE}
    val selfDisplayName=name.trim().ifBlank { appText("Me") }
    val language = LocalAppLanguage.current
    var quietStart by rememberSaveable { mutableStateOf(clockText(1320)) }
    var quietEnd by rememberSaveable { mutableStateOf(clockText(420)) }
    var liveCountdown by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    val firstKinds=listOf(Kind.WATER,Kind.ACTIVITY,Kind.MEAL,Kind.SLEEP)
    // Appointments, prescriptions, exams and diets need the full editor's date and detail fields.
    val otherKinds=listOf(Kind.WAKE,Kind.SPORT,Kind.VACCINE,Kind.CUSTOM)
    val stepChanged by rememberUpdatedState(onStepChange)
    DisposableEffect(step) {
        onBackChange(if(step > 0) ({ step--;stepChanged() }) else null)
        onDispose { onBackChange(null) }
    }
    fun toggle(kind:Kind) {
        drafts=if(drafts.any{it.kind==kind}) drafts.filterNot{it.kind==kind} else {
            drafts + FocusDraft(kind, title = if (kind == Kind.CUSTOM) "" else localizedCopy(kind.defaultTitle, language), time = clockText(defaults.minute(kind)),
                alerts = defaults.alert != DefaultAlert.OFF, ring = defaults.alert.rings(kind), priority = defaults.priority,
                reminderTiming = defaults.reminderTiming)
        }
    }
    fun update(value:FocusDraft) { drafts=drafts.map{if(it.kind==value.kind) value else it} }
    fun prefs() = Prefs(quietStart=parseTime(quietStart) ?: 1320, quietEnd=parseTime(quietEnd) ?: 420,
        routineDefaults=defaults, language=language, liveCountdown=liveCountdown)
    Spread(first = {
        Kicker(if (step == 0) "Step 1 of 2" else "Step 2 of 2")
        if(step==0) {
            PageTitle("What would you like help remembering?", "Choose any. You can add more later.")
        } else {
            PageTitle("Review your first reminders", "Check the suggested times and adjust anything before saving.")
            val timeLabel = if (defaults.repeat == DefaultRepeat.DAILY) "Daily time" else "${defaults.repeat.label} at"
            var quietOpen by rememberSaveable { mutableStateOf(false) }
            var editing by rememberSaveable { mutableStateOf(drafts.firstOrNull { it.kind == Kind.VACCINE || it.kind == Kind.MEAL || it.kind == Kind.CUSTOM }?.kind) }
            Panel {
                for((index,draft) in drafts.withIndex()) key(draft.kind) {
                    var customize by rememberSaveable { mutableStateOf(draft.kind == Kind.CUSTOM) }
                    val quiet=if(draft.alerts) Prefs(quietStart=parseTime(quietStart)?:1320,quietEnd=parseTime(quietEnd)?:420) else null
                    fun updateTimes(slots:List<Int>) { update(draft.copy(time=slots.joinToString(", ",transform=::clockText))) }
                    if(index>0) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                    val mealSetup=draft.kind==Kind.MEAL && !customMeal
                    val slots = if (mealSetup) meals.filter { it.selected }.map { it.minute } else draft.minutes
                    val needsDate = draft.kind==Kind.VACCINE && (!validDay(date) || date < today())
                    val invalid = needsDate || slots.isEmpty() || (!mealSetup && draft.title.isBlank()) ||
                        (draft.alerts && draft.reminderTiming.offsets.any { !it.fitsTimes(slots) })
                    val expanded = editing == draft.kind
                    val summary = when {
                        needsDate -> appText("Choose a date")
                        slots.isEmpty() -> appText("Choose a meal")
                        invalid -> appText("Check this reminder")
                        else -> appText(slots.joinToString(", ", transform=::clockText)) +
                            " · " + appText(alertLabel(draft.alerts, draft.ring))
                    }
                    RoutineListRow(draft.kind.symbol(), if (mealSetup) appText(draft.kind.label) else
                        draft.title.ifBlank { appText(draft.kind.label) }, summary,
                        { editing = if (expanded) null else draft.kind }, expanded=expanded)
                    if (expanded) {
                        if(draft.kind==Kind.VACCINE) {
                            Caption(appTextFormat("For %s", child.trim()))
                            DayField("Date from the card · YYYY-MM-DD",date,{date=it})
                        }
                        if (mealSetup) MealTimes(meals,quiet,{ customMeal=true; customize=true }) { meals=it }
                        else if(draft.kind==Kind.WATER) {
                            DailyReminderTimes(draft.minutes,::updateTimes,quiet,singleLabel=timeLabel)
                            ReminderTimeOptions(draft.minutes,true,quiet,::updateTimes)
                        }
                        else ClockField(if(draft.kind==Kind.VACCINE) "Reminder time" else timeLabel,
                            draft.time,{update(draft.copy(time=it))})
                        if (draft.kind==Kind.SLEEP && drafts.none { it.kind==Kind.WAKE })
                            TextButton(onClick={toggle(Kind.WAKE)}) { Text(com.personalhealth.core.ui.appText("Add a wake-up reminder")) }
                        SettingLine("More schedule settings",alertLabel(draft.alerts,draft.ring),{customize=!customize},customize)
                        if(customize) {
                            if (draft.kind==Kind.MEAL && customMeal) TextButton(onClick={customMeal=false}) {
                                Text(com.personalhealth.core.ui.appText("Choose breakfast, lunch or dinner"))
                            }
                            if (!mealSetup) Field("Routine name",draft.title,{update(draft.copy(title=it.replace('\n',' ').take(100)))},single=false)
                            RoutinePriorityField(draft.priority, { update(draft.copy(priority=it)) })
                            ReminderStyle(draft.alerts,draft.ring){alert,ring->update(draft.copy(alerts=alert,ring=ring))}
                            if (draft.alerts) ReminderTimingField(draft.reminderTiming, if (mealSetup) meals.filter { it.selected }.map { it.minute } else draft.minutes) {
                                update(draft.copy(reminderTiming = it))
                            }
                        }
                    }
                }
            }
            if(drafts.any { it.alerts }) {
                Panel {
                    SettingLine("Quiet hours","$quietStart–$quietEnd",{quietOpen=!quietOpen},quietOpen)
                    if(quietOpen) {
                        Caption("These hours apply to every reminder.")
                        ClockField("From",quietStart,{quietStart=it})
                        ClockField("Until",quietEnd,{quietEnd=it})
                    }
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                    Toggle("Show a live countdown", liveCountdown) { liveCountdown = it }
                    if (liveCountdown) Caption(appText(if(androidPlatform)
                        "A countdown notification appears before your reminder. On supported Android versions, Live updates can also keep it visible in the status bar."
                    else "Keep your next reminder visible on the Lock Screen. On supported iPhones, it can also appear in Dynamic Island."))
                    if(liveCountdown) Caption("The countdown starts about 2 minutes before your reminder. Your scheduled alert still arrives at its usual time.")
                }
            }
        }
    }, second = {
        if(step==0) {
            val options=if(more) firstKinds+otherKinds else firstKinds+otherKinds.filter { kind -> drafts.any { it.kind == kind } }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns=if(maxWidth>=520.dp && LocalDensity.current.fontScale<1.25f) 2 else 1
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    for(pair in options.chunked(columns)) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                        for(item in pair) {
                            val selected=drafts.any{it.kind==item}
                            val colors=MaterialTheme.colorScheme
                            val container by animateColorAsState(
                                if(selected) colors.primaryContainer else colors.surfaceContainer,
                                animationSpec=tween(160),label="Routine choice"
                            )
                            val iconScale by animateFloatAsState(if(selected && !prefersReducedMotion()) 1.04f else 1f,tween(160),label="Routine icon")
                            Surface(
                                Modifier.weight(1f), color=container,
                                contentColor=if(selected) colors.onPrimaryContainer else colors.onSurface,
                                shape=RoundedCornerShape(18.dp),
                                border=BorderStroke(1.dp,if(selected) colors.primary else colors.outlineVariant)
                            ) {
                                Row(
                                    Modifier.toggleable(selected,role=UiRole.Checkbox){toggle(item)}
                                        .heightIn(min=68.dp).padding(horizontal=10.dp,vertical=9.dp),
                                    verticalAlignment=Alignment.CenterVertically,
                                    horizontalArrangement=Arrangement.spacedBy(8.dp)
                                ) {
                                    FormArt(item.art(),Modifier.size(42.dp).graphicsLayer { scaleX=iconScale;scaleY=iconScale })
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                                        Text(appText(focusLabel(item)),style=MaterialTheme.typography.titleSmall)
                                        Text(appText(focusDescription(item)),style=MaterialTheme.typography.bodyMedium,
                                            color=if(selected) colors.onPrimaryContainer.copy(alpha=.82f) else colors.onSurfaceVariant)
                                    }
                                    Checkbox(checked=selected, onCheckedChange=null)
                                }
                            }
                        }
                        if(pair.size<columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
            TextButton(onClick={more=!more}) {
                Text(appText(if (more) "Show fewer options" else "More reminder types"))
            }
            Field("Your name · optional",name,{name=it.take(60)},placeholder="e.g. Alex")
            Caption("You can add family members and their routines after this setup.")
            if(hasVaccine) {
                Field("Child’s name",child,{child=it.take(60)})
                if (child.isBlank()) Caption("Add the child’s name to create this care reminder.")
                if (child.isNotBlank() && child.trim().equals(selfDisplayName,true)) Caption("Choose a different name for your child.")
                if (child.isNotBlank()) {
                    var detailsOpen by rememberSaveable { mutableStateOf(false) }
                    SettingLine("Child’s daily details", childProfile.dailyDetails().ifBlank { "Optional" }, { detailsOpen = true })
                    if (detailsOpen) MemberDetailsSheet(childProfile, emptyList(), { detailsOpen = false }, save = {
                        childStage = it.childStage
                        childLifestyle = it.lifestyle
                        childActivity = it.activity
                        true
                    })
                }
            }
            val namesValid=!hasVaccine || (child.isNotBlank() && !child.trim().equals(selfDisplayName,true))
            val count=drafts.size
            var otherPlans by rememberSaveable { mutableStateOf(false) }
            if (onOtherPlan != null && drafts.isEmpty()) TextButton(onClick={otherPlans=true}) {
                Text(appText("Set up medicine, a visit, exams or a diet"))
            }
            FormSubmit(
                if (count > 0) appTextFormat("Continue · %s selected", count) else appText("Continue"),
                namesValid && count > 0,
                cancel = {
                    onStart(Person(newId(), selfDisplayName, Role.SELF, lifestyle=lifestyle), null, emptyList(), prefs())
                },
                cancelLabel = "I’ll set this up later"
            ) { step = 1; onStepChange() }
            if (otherPlans && onOtherPlan != null) PickerPanel("Choose a plan", { otherPlans = false }) {
                for (kind in listOf(Kind.DOSE, Kind.VISIT, Kind.EXAM, Kind.ASSIGNMENT, Kind.DIET)) {
                    MenuRow(kind.symbol(), kind.label) {
                        otherPlans = false
                        onOtherPlan(Person(newId(), selfDisplayName, Role.SELF, lifestyle=lifestyle), kind, prefs())
                    }
                }
            }
        } else {
            val anyAlerts=drafts.any{it.alerts}
            val valid=drafts.isNotEmpty() && drafts.all{if(it.kind==Kind.MEAL && !customMeal) meals.any { meal->meal.selected } else it.title.isNotBlank() && it.minutes.isNotEmpty()} &&
                drafts.all { draft ->
                    val slots = if (draft.kind == Kind.MEAL && !customMeal) meals.filter { it.selected }.map { it.minute } else draft.minutes
                    !draft.alerts || draft.reminderTiming.offsets.all { it.fitsTimes(slots) }
                } &&
                (!hasVaccine || (validDay(date) && date>=today())) &&
                (!anyAlerts || (parseTime(quietStart)!=null && parseTime(quietEnd)!=null))
            FormSubmit("Create my reminders",valid,{step=0;onStepChange()},"Back") {
                val self=Person(newId(),selfDisplayName,Role.SELF,lifestyle=lifestyle)
                val kid=if(hasVaccine) childProfile.copy(id = newId()) else null
                val routines=drafts.flatMap { draft ->
                    if(draft.kind==Kind.MEAL && !customMeal) return@flatMap meals.filter{it.selected}.map { meal ->
                        Routine(newId(),localizedCopy(meal.name, language),Kind.MEAL,self.id,self.id,today(),listOf(meal.minute),defaults.repeat.days,alert=draft.alerts,ring=draft.ring,priority=draft.priority,reminderTiming=draft.reminderTiming)
                    }
                    val vaccine=draft.kind==Kind.VACCINE
                    listOf(Routine(newId(),draft.title.trim(),draft.kind,if(vaccine) requireNotNull(kid).id else self.id,self.id,
                        if(vaccine) date else today(),draft.minutes,
                        if(vaccine) emptySet() else defaults.repeat.days,alert=draft.alerts,ring=draft.ring,priority=draft.priority,reminderTiming=draft.reminderTiming,
                        zone=if(vaccine) kotlinx.datetime.TimeZone.currentSystemDefault().id else null))
                }
                onStart(self,kid,routines,prefs())
            }
        }
    }, forceSingleColumn=step==1)
}

private fun focusLabel(kind: Kind) = when (kind) {
    Kind.CUSTOM -> "Something else"
    else -> kind.label
}

private fun focusDescription(kind: Kind) = when (kind) {
    Kind.WATER -> "Drink regularly"
    Kind.ACTIVITY -> "Walks and exercise"
    Kind.MEAL -> "Meal reminders"
    Kind.SLEEP -> "Bedtime and wake-up"
    Kind.WAKE -> "Plan a steady start"
    Kind.SPORT -> "Training and recovery"
    Kind.VACCINE -> "Health and vaccine visits"
    Kind.CUSTOM -> "Make your own reminder"
    else -> kind.defaultTitle
}
