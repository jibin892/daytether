package com.personalhealth.feature.history

import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.ui.*

@Composable fun History(plan:Plan,person:String,correct:(Entry,String)->Unit) {
    PageTitle("History", "Records for ${plan.name(person)}")
    SleepSummary(plan,person,history=true)
    var editing by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable(person) { mutableIntStateOf(30) }
    var expanded by rememberSaveable(person){mutableStateOf("")}
    val rows=remember(plan.records,person){plan.records.filter{it.person==person}.sortedByDescending { it.at }}
    if(rows.isEmpty()) Caption("No confirmed or skipped activities yet.")
    for((day,entries) in rows.take(limit).groupBy{today(it.at)}) {
        SectionTitle(dateLabel(day))
        Panel {
            for((index,e) in entries.withIndex()) {
                if(index>0) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                val open=e.key==expanded
                val status=if(e.outcome==Outcome.DONE) "Confirmed" else "Skipped"
                RoutineListRow(e.kind.symbol(),e.title,"${clockText(minuteAt(e.at))} · $status",{
                    expanded=if(open) "" else e.key
                    editing="";reason=""
                },expanded=open)
                if(!open) continue
                Caption("${if(e.outcome==Outcome.SKIPPED) "Skipped" else "Completed"} by ${plan.name(e.actor)} · recorded by ${plan.name(e.recorder)} at ${clockText(minuteAt(e.saved))}")
                if(e.instructions.isNotBlank()) Caption(e.instructions)
                if(e.detail.isNotBlank()) Caption(e.detail)
                e.amount?.let { Caption("$it ${e.unit}") }
                if(editing==e.key) {
                    Field("Reason for removing this record",reason,{reason=it.take(250)})
                    FormActionRow("Remove incorrect record",reason.isNotBlank(),{editing="";reason=""}) {correct(e,reason.trim());editing="";reason=""}
                } else Action("Correct record",{editing=e.key;reason=""})
            }
        }
    }
    if(rows.size>limit) Action("Show more",{limit+=30})
    for(c in plan.changes.filter{it.person==person}.sortedByDescending{it.at}.take(30)) Caption("${today(c.at)} · ${displayChange(c.text)}")
}
