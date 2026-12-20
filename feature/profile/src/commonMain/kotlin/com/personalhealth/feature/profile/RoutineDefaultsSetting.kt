package com.personalhealth.feature.profile

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.model.*
import com.personalhealth.core.ui.*

@Composable
internal fun RoutineDefaultsSetting(current: RoutineDefaults, save: (RoutineDefaults) -> Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingLine("New routine defaults", current.alert.label, { open = true })
    if (!open) return

    var draft by rememberRoutineDefaults(current)
    var timesOpen by rememberSaveable { mutableStateOf(false) }
    PickerPanel("New routine defaults", { open = false }, footer = {
        FormActionRow("Save defaults", true, { open = false }) {
            if (save(draft)) open = false
        }
    }) {
        Caption("Start new routines with these settings. You can change them for each routine.")
        RoutineAlertMenu(draft.alert) { draft = draft.copy(alert = it) }
        RoutineScheduleFields(draft) { draft = it }
        Caption("Extra notices added to each new routine. You can adjust them individually later.")
        ReminderTimingField(draft.reminderTiming, emptyList(), label = "Default reminders") { draft = draft.copy(reminderTiming = it) }
        SettingLine("Usual times", "Meals, activity and more", { timesOpen = !timesOpen }, timesOpen)
        if (timesOpen) RoutineTimeFields(draft) { draft = it }
        if (draft != RoutineDefaults()) {
            TextButton(onClick = { draft = RoutineDefaults() }) { Text(com.personalhealth.core.ui.appText("Restore suggested defaults")) }
        }
    }
}
