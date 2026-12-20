package com.personalhealth.feature.childcare

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.ui.*

@Composable fun ChildCare(plan:Plan,child:Person,edit:(Routine)->Unit,review:(Due)->Unit) {
    val events=plan.routines.filter{ it.person==child.id && it.kind.clinical && !it.archived }
    if(events.isEmpty()) return
    var expanded by rememberSaveable(child.id){mutableStateOf(false)}
    RoutineListRow(Symbol.Care,"Care plans","${events.size} · appointments and prescribed doses",{expanded=!expanded},expanded=expanded)
    if(!expanded) return
    for(r in events) Panel {
        Identity(r.kind.symbol(),r.title,"${r.start} · assigned to ${plan.name(r.owner)}")
        val records=plan.records.filter{it.routineId==r.id && it.outcome==Outcome.DONE}
        records.maxByOrNull { it.at }?.let { Caption("Last confirmed ${today(it.at)} at ${clockText(minuteAt(it.at))} · ${plan.name(it.actor)}") }
        if(r.kind==Kind.DOSE && records.isEmpty()) Caption("No confirmed dose on this device.")
        val recent = if(r.days.isEmpty() && r.start<=today()) dueForDay(plan,r.start) else dueForDay(plan,today())
        recent.filter { it.routine.id==r.id && plan.records.none{rec->rec.key==it.key} }.forEach {
            Action("Review ${clockText(it.minute)}",{ review(it) })
        }
        Action("Edit or reschedule",{edit(r)})
    }
}
