package com.personalhealth.feature.week

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.ui.*

private data class DayProgress(val date: String, val completed: Int)

@Composable fun Week(plan:Plan,date:String, select:(String)->Unit, review:(Due)->Unit) {
    val start=shiftDay(date,1-weekday(date))
    val days=remember(start){(0..6).map{shiftDay(start,it)}}
    var progressPersonId by rememberSaveable { mutableStateOf<String?>(null) }
    var showProgressPeople by rememberSaveable { mutableStateOf(false) }
    val progressPerson = plan.people.firstOrNull { it.id == progressPersonId }
    val agenda = remember(plan, days, progressPerson?.id) {
        days.associateWith { day ->
            dueForDay(plan, day).filter { progressPerson == null || it.routine.person == progressPerson.id }
        }
    }
    val progressDays = remember(plan.records,days,progressPerson?.id) {
        days.map { day ->
            DayProgress(day,plan.records.count { entry ->
                entry.outcome==Outcome.DONE && today(entry.at)==day &&
                    (progressPerson?.id==null || entry.person==progressPerson.id)
            })
        }
    }
    val previousDate=shiftDay(date,-1)
    val selectedCount=progressDays.firstOrNull { it.date==date }?.completed ?: 0
    val previousCount=remember(plan.records,previousDate,progressPerson?.id) {
        plan.records.count { entry ->
            entry.outcome==Outcome.DONE && today(entry.at)==previousDate &&
                (progressPerson?.id==null || entry.person==progressPerson.id)
        }
    }
    val difference=selectedCount-previousCount
    PageTitle("Week",dateLabel(date),eyebrow=true)
    val colors=MaterialTheme.colorScheme
    GlassSurface(accent=true) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                RoundAction(Symbol.Back,"Previous week"){select(shiftDay(date,-7))}
                TextButton(onClick={select(today())}) {Text(com.personalhealth.core.ui.appText("This week"),color=colors.onSecondaryContainer)}
                RoundAction(Symbol.Arrow,"Next week"){select(shiftDay(date,7))}
            }
            WeekStrip(days.map{it to agenda.getValue(it).size},date,select)
        }
    }
    Panel {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                SectionTitle("Progress")
                Caption("Completed routines by day")
            }
        }
        if(plan.people.isNotEmpty()) SettingLine("Progress for",progressPerson?.name ?: "Everyone",
            { showProgressPeople=true })
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            ProgressMetric("Selected day",dateLabel(date),selectedCount,true,Modifier.weight(1f))
            ProgressMetric("Previous day",dateLabel(previousDate),previousCount,false,Modifier.weight(1f))
        }
        Caption(when {
            difference>0 -> appTextFormat("%s more than the previous day", difference)
            difference<0 -> appTextFormat("%s fewer than the previous day", -difference)
            else -> "The same number as the previous day"
        })
        SectionTitle("Completed this week")
        ProgressChart(progressDays,date)
        val total=progressDays.sumOf { it.completed }
        Caption(if(total==0) "Completed routines will appear here as you log them."
            else appTextFormat(if(total==1) "%s routine completed this week" else "%s routines completed this week", total))
    }
    if(showProgressPeople) PickerPanel("Progress for",{showProgressPeople=false}) {
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            PickerOption("Everyone",progressPerson==null,{
                progressPersonId=null;showProgressPeople=false
            },Modifier.fillMaxWidth(),symbol=Symbol.People,detail="All family members")
            plan.people.forEach { person ->
                PickerOption(person.name,progressPerson?.id==person.id,{
                    progressPersonId=person.id;showProgressPeople=false
                },Modifier.fillMaxWidth(),symbol=Symbol.Person,detail=when(person.role) {
                    Role.SELF -> "Your routines"
                    Role.CHILD -> "Child’s routines"
                    Role.ADULT -> "Family member’s routines"
                })
            }
        }
    }
    val due=agenda.getValue(date)
    SectionTitle(dateLabel(date))
    if(due.isEmpty()) Caption("No routines planned for this day.")
    else Panel {
        val byKey=remember(plan.records){plan.records.associateBy{it.key}}
        var expandedGroup by rememberSaveable(date) { mutableStateOf("") }
        val groups=remember(due) { due.groupBy { it.routine.id to it.title }.values.toList() }
        for((index,times) in groups.withIndex()) {
            if(index>0) HorizontalDivider(color=colors.outlineVariant)
            val first=times.first()
            val groupKey="${first.routine.id}:${first.title}"
            val expanded=expandedGroup==groupKey
            if(times.size>1) {
                val completedCount=times.count { byKey[it.key]?.outcome==Outcome.DONE }
                val skippedCount=times.count { byKey[it.key]?.outcome==Outcome.SKIPPED }
                val remaining=times.size-completedCount-skippedCount
                val detail=listOfNotNull(
                    appTextFormat("%s reminders", times.size),
                    plan.name(first.routine.person),
                    completedCount.takeIf { it>0 }?.let { appTextFormat("%s recorded", it) },
                    skippedCount.takeIf { it>0 }?.let { appTextFormat("%s skipped", it) },
                    remaining.takeIf { it>0 }?.let { appTextFormat("%s remaining", it) },
                ).joinToString(" · ")
                RoutineListRow(first.routine.kind.symbol(),first.title,detail,
                    { expandedGroup=if(expanded) "" else groupKey },expanded=expanded)
                if(expanded) for(item in times) key(item.key) {
                    val record=byKey[item.key]
                    val status=record?.let { if(it.outcome==Outcome.DONE) "Recorded" else "Skipped" }
                    val time=appText(clockText(minuteAt(item.millis)))
                    if(record==null && (date<=today() || item.routine.kind==Kind.ASSIGNMENT))
                        RoutineListRow(Symbol.Clock,time,"Review this reminder",{review(item)})
                    else Identity(Symbol.Clock,time,status ?: "Scheduled",Modifier.padding(vertical=3.dp))
                }
            } else {
                val item=first
                val record=byKey[item.key]
                val status=record?.let { if(it.outcome==Outcome.DONE) "Recorded" else "Skipped" }
                val detail=listOfNotNull(appText(clockText(minuteAt(item.millis))),plan.name(item.routine.person),status?.let { appText(it) }).joinToString(" · ")
                if(record==null && (date<=today() || item.routine.kind==Kind.ASSIGNMENT))
                    RoutineListRow(item.routine.kind.symbol(),item.title,detail,{review(item)})
                else Identity(item.routine.kind.symbol(),item.title,detail,Modifier.padding(vertical=5.dp))
            }
        }
    }
    val recorded = plan.records.filter {
        today(it.at) in days && it.outcome == Outcome.DONE && (progressPerson == null || it.person == progressPerson.id)
    }
    if(recorded.isNotEmpty()) Panel {
        SectionTitle("Recorded this week")
        Caption(appTextFormat("%s activities across %s days", recorded.size, recorded.distinctBy { today(it.at) }.size))
        val water=recorded.filter { it.kind==Kind.WATER && it.unit=="mL" }.sumOf { it.amount?:0.0 }
        val movement=recorded.filter { it.kind.group==RoutineGroup.MOVE && it.unit=="min" }.sumOf { it.amount?:0.0 }
        val food=recorded.filter { (it.kind==Kind.MEAL || it.kind==Kind.DIET) && it.unit=="kcal" }.sumOf { it.amount?:0.0 }
        if(water>0) Caption("${water.toInt()} mL water logged")
        if(movement>0) Caption("${movement.toInt()} minutes of movement logged")
        if(food>0) Caption("${food.toInt()} kcal of food logged")
    }
}

@Composable
private fun ProgressMetric(label:String,date:String,count:Int,selected:Boolean,modifier:Modifier=Modifier) {
    val colors=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(15.dp)
    Column(modifier.clip(shape).background(if(selected) colors.primaryContainer else colors.surfaceContainer)
        .padding(horizontal=11.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
        Caption(label)
        Text(count.toString(),style=MaterialTheme.typography.headlineSmall,
            color=if(selected) colors.onPrimaryContainer else colors.onSurface)
        Text(com.personalhealth.core.ui.appText(if(count==1) "Routine completed" else "Routines completed"),style=MaterialTheme.typography.bodySmall,
            color=if(selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
        Text(com.personalhealth.core.ui.appText(date),style=MaterialTheme.typography.labelSmall,
            color=if(selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
    }
}

@Composable
private fun ProgressChart(days:List<DayProgress>,selectedDate:String) {
    val colors=MaterialTheme.colorScheme
    val maxCount=days.maxOfOrNull { it.completed }?.coerceAtLeast(1) ?: 1
    val maxBarHeight=76.dp
    val language = LocalAppLanguage.current
    val numberHeight = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    val chartHeight = maxBarHeight + numberHeight + 20.dp
    Box(Modifier.fillMaxWidth().height(chartHeight)) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke=1.dp.toPx()
            for(fraction in listOf(.28f,.62f,.96f)) {
                val y=size.height*fraction
                drawLine(colors.outlineVariant.copy(alpha=.55f),Offset(0f,y),Offset(size.width,y),stroke)
            }
        }
        Row(Modifier.fillMaxSize()) {
            days.forEach { day ->
                val selected=day.date==selectedDate
                val fraction=day.completed.toFloat()/maxCount
                val barHeight=maxBarHeight*fraction
                val description = appText(dateLabel(day.date)) + " · " + appTextFormat("%s recorded", day.completed)
                Box(Modifier.weight(1f).fillMaxHeight().clearAndSetSemantics { contentDescription = description }) {
                    if(day.completed>0) Box(Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp)
                        .fillMaxWidth(.46f).height(barHeight).clip(RoundedCornerShape(8.dp))
                        .background(if(selected) colors.primary else colors.primary.copy(alpha=.48f)))
                    Text(day.completed.toString(),Modifier.align(Alignment.BottomCenter).padding(bottom=barHeight + 12.dp),
                        style=MaterialTheme.typography.labelSmall,
                        color=if(selected) colors.primary else colors.onSurfaceVariant)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        days.forEach { day ->
            val selected=day.date==selectedDate
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(1.dp)) {
                Text(localizedWeekdayShort(weekday(day.date)-1, language),
                    style=MaterialTheme.typography.labelSmall,color=if(selected) colors.primary else colors.onSurfaceVariant)
                Text(day.date.takeLast(2).toInt().toString(),style=MaterialTheme.typography.labelSmall,
                    color=if(selected) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}
