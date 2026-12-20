package com.personalhealth.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.domain.clockText
import com.personalhealth.core.model.RoutinePriority

val LocalAndroidRoutineOptions = staticCompositionLocalOf { false }

private val overrideSaver = listSaver<Map<Int, RoutinePriority>, String>(
    save = { values -> values.map { (minute, priority) -> "$minute:${priority.name}" } },
    restore = { values -> values.associate { it.substringBefore(':').toInt() to RoutinePriority.valueOf(it.substringAfter(':')) } }
)

@Composable fun rememberReminderPriorities(initial: Map<Int, RoutinePriority>) =
    rememberSaveable(stateSaver = overrideSaver) { mutableStateOf(initial) }

@Composable fun RoutinePriorityField(priority: RoutinePriority, change: (RoutinePriority) -> Unit,
    times: List<Int> = emptyList(), overrides: Map<Int, RoutinePriority> = emptyMap(),
    setOverrides: (Map<Int, RoutinePriority>) -> Unit = {}) {
    val levels = RoutinePriority.entries
    SettingMenu("Priority on Today", priority.label, levels.map { it.label }, detail = { label ->
        when (label) {
            RoutinePriority.HIGH.label -> "Feature this sooner. Reminders due now or within 15 minutes still come first."
            RoutinePriority.LOW.label -> "Let other routines go first until this reminder is close."
            else -> "Show in time order with other normal-priority routines."
        }
    }) { selected -> change(levels.first { it.label == selected }) }
    val slots = times.distinct().sorted()
    val custom = slots.filter { it in overrides }
    if (slots.size < 2 && custom.isEmpty()) return

    var open by rememberSaveable { mutableStateOf(false) }
    val summary = when (custom.size) {
        0 -> "All ${slots.size} reminders follow ${priority.label}"
        1 -> "${clockText(custom.single())} · ${overrides.getValue(custom.single()).label}"
        else -> "${custom.size} of ${slots.size} reminders customized"
    }
    RoutineListRow(Symbol.Clock, "Priority by time", summary, { open = true })
    if (open) ReminderPrioritySheet(priority, slots, overrides, { open = false }) {
        setOverrides(it)
        open = false
    }
}

@Composable
private fun ReminderPrioritySheet(
    priority: RoutinePriority,
    slots: List<Int>,
    overrides: Map<Int, RoutinePriority>,
    close: () -> Unit,
    apply: (Map<Int, RoutinePriority>) -> Unit
) {
    var draft by rememberReminderPriorities(overrides)
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val minute = editing?.takeIf { it in slots }
    PickerPanel(
        title = if (minute == null) "Priority by time" else "${clockText(minute)} priority",
        dismiss = close,
        footer = {
            if (minute == null) FormActionRow("Apply changes", draft != overrides, close) { apply(draft) }
            else TextButton(onClick = { editing = null }) { Text(com.personalhealth.core.ui.appText("Back to times")) }
        }
    ) {
        if (minute == null) {
            Caption("Choose a time to give it a different priority on Today. The default is ${priority.label}.")
            for (time in slots) {
                SettingLine(clockText(time), draft[time]?.label ?: "Default", { editing = time })
            }
        } else {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PickerOption("Follow routine", minute !in draft, {
                    draft = draft - minute
                    editing = null
                }, Modifier.fillMaxWidth(), detail = "Currently ${priority.label}. Updates with the routine.")
                for (level in RoutinePriority.entries) {
                    PickerOption(level.label, draft[minute] == level, {
                        draft = draft + (minute to level)
                        editing = null
                    }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
