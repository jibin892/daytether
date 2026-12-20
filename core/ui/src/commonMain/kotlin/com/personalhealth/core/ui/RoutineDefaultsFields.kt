package com.personalhealth.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.domain.clockText
import com.personalhealth.core.model.*

private val defaultsSaver = listSaver<RoutineDefaults, String>(
    save = { defaults ->
        listOf("v2", defaults.alert.name, defaults.repeat.name, defaults.priority.name, encodeReminderTiming(defaults.reminderTiming)) +
            defaults.times.flatMap { (slot, minute) -> listOf(slot.name, minute.toString()) }
    },
    restore = { values ->
        val version2 = values.firstOrNull() == "v2"
        val data = if (version2) values.drop(1) else values
        val timesStart = if (version2) 4 else 3
        RoutineDefaults(
            alert = DefaultAlert.valueOf(data[0]),
            repeat = DefaultRepeat.valueOf(data[1]),
            priority = RoutinePriority.valueOf(data[2]),
            reminderTiming = if (version2) decodeReminderTiming(data[3]) else ReminderTiming(),
            times = data.drop(timesStart).chunked(2).associate { RoutineTimeSlot.valueOf(it[0]) to it[1].toInt() }
        )
    }
)

@Composable
fun rememberRoutineDefaults(initial: RoutineDefaults = RoutineDefaults()) =
    rememberSaveable(stateSaver = defaultsSaver) { mutableStateOf(initial) }

private val DefaultAlert.icon get() = when (this) {
    DefaultAlert.ALARM -> Symbol.Clock
    DefaultAlert.OFF -> Symbol.Plan
    DefaultAlert.BY_ROUTINE -> Symbol.Calendar
    DefaultAlert.NOTIFICATION -> Symbol.Bell
}

private val DefaultAlert.description get() = when (this) {
    DefaultAlert.BY_ROUTINE -> "Use an alarm to wake me up and notifications for the rest."
    DefaultAlert.OFF -> "I’ll check my routines in Today."
    DefaultAlert.NOTIFICATION -> "Let me know when it’s time."
    DefaultAlert.ALARM -> "Ring when it’s time, or ahead of an exam."
}

@Composable
fun RoutineAlertChoices(current: DefaultAlert, change: (DefaultAlert) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (alert in DefaultAlert.entries) {
            val selected = alert == current
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(if (selected) colors.primaryContainer else Color.Transparent)
                .selectable(selected, role = Role.RadioButton) { change(alert) }
                .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glyph(alert.icon, size = 21.dp, tint = if (selected) colors.primary else colors.onSurfaceVariant)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(appText(alert.label), style = MaterialTheme.typography.titleSmall)
                    if (selected) Text(appText(alert.description), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                RadioButton(selected, onClick = null)
            }
        }
    }
}

@Composable
fun RoutineAlertMenu(current: DefaultAlert, change: (DefaultAlert) -> Unit) {
    val styles = DefaultAlert.entries.associateBy { it.label }
    SettingMenu("Alert style", current.label, styles.keys.toList(),
        symbol = { styles.getValue(it).icon }, detail = { styles.getValue(it).description }) {
        change(styles.getValue(it))
    }
}

@Composable
fun RoutineScheduleFields(draft: RoutineDefaults, change: (RoutineDefaults) -> Unit) {
    SettingMenu("Repeat", draft.repeat.label, DefaultRepeat.entries.map { it.label },
        detail = { "Applies to everyday routines. Dated events happen once." }) { label ->
        change(draft.copy(repeat = DefaultRepeat.entries.first { it.label == label }))
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    SettingMenu("Priority", draft.priority.label, RoutinePriority.entries.map { it.label },
        detail = { label -> when (label) {
            RoutinePriority.HIGH.label -> "Feature earlier on Today"
            RoutinePriority.LOW.label -> "Give other routines the first spot until this one is due soon"
            else -> "Show alongside other routines in time order"
        } }) { label -> change(draft.copy(priority = RoutinePriority.entries.first { it.label == label })) }
}

private val timeSections = listOf(
    "Meals and water" to listOf(RoutineTimeSlot.BREAKFAST, RoutineTimeSlot.LUNCH, RoutineTimeSlot.DINNER, RoutineTimeSlot.WATER),
    "Sleep and movement" to listOf(RoutineTimeSlot.WAKE, RoutineTimeSlot.BED, RoutineTimeSlot.WORKOUT),
    "Study and more" to listOf(RoutineTimeSlot.STUDY, RoutineTimeSlot.ADVANCE, RoutineTimeSlot.CUSTOM)
)

@Composable
fun RoutineTimeFields(defaults: RoutineDefaults, firstSlot: RoutineTimeSlot? = null, change: (RoutineDefaults) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<RoutineTimeSlot?>(null) }
    for ((label, slots) in timeSections.sortedByDescending { firstSlot in it.second }) {
        val customized = slots.count { it in defaults.times }
        SettingLine(label, if (customized == 0) "Suggested" else "$customized edited",
            { expanded = if (expanded == label) null else label }, expanded == label)
        if (expanded == label) for (slot in slots) {
            SettingLine(slot.label, clockText(defaults.minute(slot)), { editing = slot })
        }
    }
    editing?.let { slot ->
        ClockDialog(defaults.minute(slot), { minute ->
            change(defaults.copy(times = defaults.times + (slot to minute)))
            editing = null
        }, { editing = null }, title = slot.label)
    }
}
