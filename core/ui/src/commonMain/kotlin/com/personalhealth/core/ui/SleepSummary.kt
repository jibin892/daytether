package com.personalhealth.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.*

@Composable fun SleepSummary(plan: Plan, person: String, history: Boolean = false) {
    val periods = remember(plan.records, plan.wakeTimes, plan.bedtimeActivity, person) { plan.sleepPeriods(person) }
    val latest = periods.firstOrNull()
    if (latest == null && plan.routines.none { !it.archived && it.person == person && (it.kind == Kind.SLEEP || it.kind == Kind.WAKE) }) return
    var limit by rememberSaveable(person) { mutableIntStateOf(1) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(Symbol.Moon, 36.dp)
            SectionTitle("Sleep log")
        }
        if (latest == null) Caption("Log bedtime and wake-up to see the time between them.")
        for ((index, period) in periods.take(if (history) limit else 1).withIndex()) {
            if (index != 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val activity = period.activity
            val wake = period.wake
            fun stamp(at: Long) = "${dateLabel(today(at))} · ${clockText(minuteAt(at))}"
            val afterOpen = activity != null && wake != null && activity.lastOpen <= wake &&
                (period.bedtime == null || activity.lastOpen > period.bedtime!!)
            val duration = if (afterOpen) (wake!! - activity!!.lastOpen) / 60_000 else period.minutes
            if (duration != null) {
                val parts = listOfNotNull("${duration / 60} hr".takeIf { duration >= 60 },
                    "${duration % 60} min".takeIf { duration < 60 || duration % 60 != 0L })
                Text(parts.joinToString(" "), style = MaterialTheme.typography.headlineSmall)
                Caption(if (afterOpen) "Between your last app open and wake-up" else "Between logged bedtime and wake-up")
            }
            if (activity != null) {
                Caption("Last opened Daytether · ${stamp(activity.lastOpen)}")
                if (period.bedtime == null || activity.lastOpen >= period.bedtime!!)
                    Caption("Sleep start is unconfirmed.")
            }
            Caption(period.bedtime?.let { "Bedtime · ${stamp(it)}" } ?: "Bedtime wasn’t recorded")
            Caption(period.wake?.let { "Woke up · ${stamp(it)}" } ?: "Wake time hasn’t been recorded")
        }
        if (history && periods.size > limit) TextButton(onClick = { limit += 7 }) { Text(com.personalhealth.core.ui.appText("Show earlier sleep logs")) }
    }
}
