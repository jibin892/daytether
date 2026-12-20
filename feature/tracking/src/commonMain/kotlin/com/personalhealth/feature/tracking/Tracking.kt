package com.personalhealth.feature.tracking

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToLong
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.ui.*

@Composable fun RecordActivity(plan: Plan, due:Due, onSave:(Long,String,String,Double?,String,Boolean)->Unit,onVisit:()->Unit,onCancel:()->Unit) {
    val r=due.routine
    val meals = due.meals
    var foods by rememberSaveable(due.key, meals) { mutableStateOf(meals.map { it.name }) }
    var bedtime by rememberSaveable { mutableStateOf(r.kind==Kind.SLEEP) }
    PageTitle(if(r.kind==Kind.ASSIGNMENT) "Record submission" else if(r.kind==Kind.EXAM) "Record exam" else if(r.kind==Kind.DIET) "Log meal" else if(r.kind==Kind.SLEEP) "Log sleep" else if(r.kind==Kind.WAKE) "Log wake-up" else if(r.kind==Kind.DOSE) "Confirm a dose" else if(r.kind==Kind.VACCINE) "Record vaccination" else "Record activity")
    Panel { Identity(r.kind.symbol(), due.title, "For ${plan.name(r.person)} · planned ${due.day} at ${clockText(minuteAt(due.millis))}")
        if (r.kind == Kind.DIET) {
            Caption(r.title)
            if (due.dietInstructions.isNotBlank()) Caption(due.dietInstructions)
        }
        if(r.note.isNotBlank()) Caption(r.note) }
    if(r.kind==Kind.DOSE) Caption("Confirm who actually gave this dose. If you are unsure, check with the other caregiver first.")
    if(r.kind==Kind.VACCINE) Caption("Confirm after the vaccine was given. If the clinic changed the date, edit the appointment instead.")
    if (meals.any { it.substitutes.isNotEmpty() }) Panel {
        SectionTitle("What did you have?")
        meals.forEachIndexed { index, meal ->
            if (meal.substitutes.isNotEmpty()) {
                SettingMenu(if (meals.size == 1) "Food or drink" else "Choice for ${meal.name}",
                    foods[index], listOf(meal.name) + meal.substitutes) { picked ->
                    foods = foods.toMutableList().also { it[index] = picked }
                }
            }
        }
    }
    val now=nowMs()
    var day by rememberSaveable { mutableStateOf(today(now)) }
    var time by rememberSaveable { mutableStateOf(clockText(minuteAt(now))) }
    var actor by rememberSaveable { mutableStateOf(if(r.kind.clinical) plan.people.first{it.role==Role.SELF}.id else r.person) }
    var detail by rememberSaveable { mutableStateOf("") }
    var qty by rememberSaveable { mutableStateOf("") }
    val actors=plan.people.filter { !r.kind.clinical || it.role!=Role.CHILD }
    if(actors.size>1) { SectionTitle(if(r.kind==Kind.DOSE) "Given by" else "Completed by")
        Choices(actors.map{it.name},setOf(plan.name(actor))) { a -> actor=actors.first{it.name==a}.id } }
    if(r.kind==Kind.SLEEP) SettingMenu("What are you logging?",if(bedtime) "Went to bed" else "Finished winding down",
        listOf("Went to bed","Finished winding down")) { bedtime=it=="Went to bed";qty="" }
    DayField("Actual date · YYYY-MM-DD",day,{day=it})
    ClockField(if(bedtime) "Went to bed at" else if(r.kind==Kind.WAKE) "Woke up at" else "Actual time",time,{time=it})
    val unit=when(r.kind){ Kind.WATER->"mL";Kind.MEAL,Kind.DIET->"kcal";Kind.SLEEP,Kind.FOCUS,Kind.STUDY,Kind.MEDITATE,Kind.READ->"min";else->if(r.kind.group==RoutineGroup.MOVE) "min" else "" }
    if(unit.isNotEmpty() && !bedtime) Field(if(unit=="kcal") "Food energy, if known · kcal" else "Amount · $unit (optional)",qty,{qty=it.take(12)})
    Field("Note · optional",detail,{detail=it.take(500)},false)
    val actual=if(validDay(day)) parseTime(time)?.let{timeOn(day,it)} else null
    val number=qty.toDoubleOrNull()
    FormSubmit(if(r.kind==Kind.ASSIGNMENT) "Mark submitted" else if(bedtime) "Record bedtime" else if(r.kind==Kind.WAKE) "Record wake-up" else if(r.kind==Kind.DOSE) "Confirm dose given" else if(r.kind==Kind.VACCINE) "Confirm vaccine received" else "Save record",
        actual!=null && actual<=now && (qty.isBlank() || (number!=null && number.isFinite() && number>0)),onCancel) {
        val swaps = meals.mapIndexedNotNull { index, meal ->
            foods[index].takeIf { it != meal.name }?.let { "Had $it instead of ${meal.name}." }
        }
        val logNote = (swaps + detail.trim()).filter { it.isNotEmpty() }.joinToString("\n")
        onSave(actual!!, actor, logNote, number, unit, bedtime)
    }
    if(r.kind==Kind.VACCINE) Action("Record visit only",onVisit)
}

@Composable fun ActivityReadings(readings: Readings, connect:()->Unit, now:Long=nowMs(), refresh:()->Unit=connect, history: Map<String, ActivityDay> = emptyMap(), hasLinkedWatch: Boolean = false) {
    var showHistory by rememberSaveable { mutableStateOf(false) }
    val current=readings.at?.let { today(it)==today(now) } != false
    val steps=readings.steps.takeIf{current}
    val energy=readings.energy?.takeIf{current && it.isFinite() && it>=0}
    val hasData=steps!=null || energy!=null
    val canRefresh = hasData || readings.automatic
    Panel {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            IconTile(Symbol.Steps,36.dp)
            Text(com.personalhealth.core.ui.appText("Device activity"), Modifier.weight(1f), style=MaterialTheme.typography.titleMedium)
            TextButton(onClick=if(canRefresh) refresh else connect){Text(appText(if(canRefresh) "Refresh" else "Read activity"))}
        }
        if(hasData) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f)){ Text(steps?.toString() ?: "—",style=MaterialTheme.typography.headlineMedium); Caption("Steps") }
            Column(Modifier.weight(1f)){ Text(energy?.roundToLong()?.toString() ?: "—",style=MaterialTheme.typography.headlineMedium); Caption("Active kcal") }
        }
        val last=readings.lastSuccessAt ?: readings.at?.takeIf{hasData}
        val lastRead=last?.let { at ->
            val date=if(today(at)==today(now)) "" else "${dateLabel(today(at))} · "
            "$date${clockText(minuteAt(at))}"
        }
        if(hasData && lastRead!=null) Caption(appTextFormat("%s · Updated %s", appText(readings.message.substringBefore(" · today")), lastRead))
        else {
            Caption(appText(if(current) readings.message else "Waiting for today’s readings."))
            if(readings.automatic) Caption("Checks every 5 minutes while this screen is open.")
            if(lastRead!=null) Caption("Last successful read · $lastRead")
        }
        if (hasLinkedWatch) Caption("These are device-wide totals. Open Family to see a wearer’s linked activity.")
        TextButton(onClick={showHistory=true}) { Glyph(Symbol.History, size=18.dp); Spacer(Modifier.width(7.dp)); Text(com.personalhealth.core.ui.appText("Activity history")) }
    }
    if (showHistory) ActivityHistory(history, today(now)) { showHistory=false }
}
