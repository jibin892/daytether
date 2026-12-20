package com.personalhealth.core.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.KeyboardType
import com.personalhealth.core.domain.clockText
import com.personalhealth.core.domain.parseTime
import com.personalhealth.core.model.*
import kotlinx.serialization.json.Json

fun encodeReminderTiming(value: ReminderTiming) = Json.encodeToString(value)
fun decodeReminderTiming(value: String) = Json.decodeFromString<ReminderTiming>(value)
private val timingSaver = Saver<ReminderTiming, String>(save = { encodeReminderTiming(it) }, restore = ::decodeReminderTiming)

@Composable fun rememberReminderTiming(initial: ReminderTiming) =
    rememberSaveable(stateSaver = timingSaver) { mutableStateOf(initial) }

private fun ReminderOffset.label(language: AppLanguage): String {
    val direction = if (before) "before" else "after"
    val count = if (!calendarDays && amount % 60 == 0) amount / 60 else amount
    val unit = if (calendarDays) "day" else if (count != amount) "hour" else "minute"
    val distance = if (calendarDays && amount == 0) localizedCopy("Same day", language) else {
        val template = if (count == 1) "%s $unit $direction" else "%s ${unit}s $direction"
        localizedCopy(template, language).replaceFirst("%s", count.toString())
    }
    return clockMinute?.let {
        localizedCopy("%s at %s", language).replaceFirst("%s", distance).replaceFirst("%s", clockText(it))
    } ?: distance
}

@Composable fun ReminderTimingField(value: ReminderTiming, minutes: List<Int>, studentEvent: Boolean = false,
                                    label: String = if (studentEvent) "Additional reminders" else "Remind me ahead",
                                    change: (ReminderTiming) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val language = LocalAppLanguage.current
    val summary = when {
        value.offsets.isEmpty() -> if (studentEvent) "Optional" else "At the scheduled time"
        !studentEvent && value.atTime -> "At time + ${value.offsets.size} extra"
        value.offsets.size == 1 -> value.offsets.first().label(language)
        else -> "${value.offsets.size} reminders"
    }
    SettingLine(label, summary, { expanded = !expanded }, expanded)
    if (minutes.isNotEmpty() && value.offsets.any { !it.fitsTimes(minutes) }) Caption("Edit the same-day reminder to match your new schedule.")
    if (expanded) {
        if (!studentEvent && value.offsets.isNotEmpty())
            Toggle("Also alert at the scheduled time", value.atTime) { change(value.copy(atTime = it)) }
        Caption(if (studentEvent) "Add a notification before or after this event."
            else "Choose minutes, hours or days ahead. You can also add a follow-up if it’s still open.")
        value.offsets.forEachIndexed { index, rule -> SettingLine(rule.label(language), "Edit", { editing = index }) }
        MenuRow(Symbol.Plus, "Add a reminder") { editing = value.offsets.size }
    }
    editing?.let { index ->
        val previous = value.offsets.getOrNull(index)
        key(index) {
            var before by rememberSaveable { mutableStateOf(previous?.before ?: true) }
            val units = listOf("Minutes", "Hours", "Days", "Exact clock time")
            var unit by rememberSaveable { mutableStateOf(when {
                previous?.clockMinute != null -> units[3]
                previous?.calendarDays == true -> units[2]
                previous != null && previous.amount % 60 == 0 -> units[1]
                else -> units[0]
            }) }
            var count by rememberSaveable { mutableStateOf((previous?.let { if (unit == units[1]) it.amount / 60 else it.amount } ?: 15).toString()) }
            var minute by rememberSaveable { mutableIntStateOf(previous?.clockMinute ?: 540) }
            val calendar = unit == units[2] || unit == units[3]
            val exact = unit == units[3]
            val limit = if (calendar) 30 else if (unit == units[1]) 720 else 43200
            val range = (if (exact) 0 else 1)..limit
            val amount = count.toIntOrNull()
            val rule = amount?.takeIf { it in range }?.let {
                ReminderOffset(before, if (unit == units[1]) it * 60 else it, calendar, minute.takeIf { exact })
            }
            val wrongSide = minutes.isNotEmpty() && rule?.fitsTimes(minutes) == false
            val duplicate = rule != null && value.offsets.filterIndexed { other, _ -> other != index }.contains(rule)
            PickerPanel(if (previous == null) "Add a reminder" else "Edit reminder", { editing = null },
                footer = { FormActionRow(if (previous == null) "Add reminder" else "Save changes", rule != null && !wrongSide && !duplicate, { editing = null }) {
                    val rows = value.offsets.toMutableList()
                    if (previous == null) rows.add(requireNotNull(rule)) else rows[index] = requireNotNull(rule)
                    change(value.copy(offsets = rows))
                    editing = null
                } }) {
                Choices(listOf("Before", "After"), setOf(if (before) "Before" else "After")) { before = it == "Before" }
                SettingMenu("Timing method", unit, units) { selected ->
                    if (unit != selected) { unit = selected; count = if (selected == "Minutes") "15" else "1" }
                }
                Field(if (exact) (if (before) "Days before" else "Days after") else unit, count, { count = it.filter(Char::isDigit).take(5) },
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
                if (exact) ClockField("Remind me at", clockText(minute)) { minute = parseTime(it) ?: minute }
                Caption(when {
                    rule == null -> "Choose a number from ${range.first} to $limit."
                    wrongSide -> "Choose a time ${if (before) "earlier" else "later"} than every scheduled time, or choose another day."
                    duplicate -> "This reminder is already on the list."
                    else -> rule.label(language)
                })
                if (previous != null) TextButton(onClick = {
                    val rows = value.offsets.filterIndexed { other, _ -> other != index }
                    change(ReminderTiming(value.atTime || rows.isEmpty(), rows))
                    editing = null
                }) { Text(com.personalhealth.core.ui.appText("Remove this reminder")) }
            }
        }
    }
}
