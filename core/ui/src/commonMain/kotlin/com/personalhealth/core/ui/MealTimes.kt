package com.personalhealth.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.personalhealth.core.domain.clockText
import com.personalhealth.core.model.MealOccasion
import com.personalhealth.core.model.RoutineDefaults
import com.personalhealth.core.model.Prefs

data class MealTime(val name: String, val minute: Int, val selected: Boolean = false)
private val mealSaver = listSaver<List<MealTime>, Any>(
    save = { rows -> rows.flatMap { listOf(it.name, it.minute, it.selected) } },
    restore = { values -> values.chunked(3).map { MealTime(it[0] as String, it[1] as Int, it[2] as Boolean) } }
)

@Composable fun rememberMealTimes(defaults: RoutineDefaults = RoutineDefaults()) = rememberSaveable(stateSaver = mealSaver) {
    mutableStateOf(listOf(MealOccasion.BREAKFAST, MealOccasion.LUNCH, MealOccasion.DINNER).map {
        MealTime(it.label, requireNotNull(defaults.mealMinute(it)))
    })
}

@Composable fun MealTimes(rows: List<MealTime>, prefs: Prefs?, customMeal: () -> Unit, change: (List<MealTime>) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    fun replace(row: MealTime) { change(rows.map { if (it.name == row.name) row else it }) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 9.dp)) {
        SectionTitle("Meal times")
        Spacer(Modifier.height(4.dp))
        for (meal in rows) key(meal.name) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 284.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val icon = when (meal.name) {
                    "Breakfast" -> Symbol.Sun
                    "Dinner" -> Symbol.Moon
                    else -> Symbol.Meal
                }
                val timeButton: @Composable () -> Unit = {
                    val time = clockText(meal.minute)
                    val timeDescription = appTextFormat("Change %s time, %s", appText(meal.name), appText(time))
                    FilledTonalButton(onClick = { editing = meal.name },
                        modifier = Modifier.heightIn(min = 48.dp).semantics {
                            contentDescription = timeDescription
                        },
                        contentPadding = PaddingValues(horizontal = if (stacked) 10.dp else 9.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (meal.selected) colors.primaryContainer else colors.surfaceContainer,
                            contentColor = if (meal.selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        )) {
                        Text(appText(time), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(4.dp))
                        Glyph(Symbol.Edit, size = 16.dp)
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .toggleable(meal.selected, role = Role.Switch) { replace(meal.copy(selected = it)) }
                    .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconTile(icon, 34.dp)
                    Column(Modifier.weight(1f)) {
                        Text(appText(meal.name), style = MaterialTheme.typography.titleSmall)
                        if (stacked) timeButton()
                    }
                    if (!stacked) timeButton()
                    Switch(checked = meal.selected, onCheckedChange = null,
                        thumbContent = if (meal.selected) ({ Glyph(Symbol.Check, size = 13.dp, tint = colors.primary) }) else null)
                }
            }
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .52f))
        }
        MenuRow(Symbol.Edit, "Use a custom meal instead", customMeal)
        QuietTimeNote(rows.filter { it.selected }.map { it.minute }, prefs)
    }
    rows.firstOrNull { it.name == editing }?.let { meal ->
        ClockDialog(meal.minute, { replace(meal.copy(minute = it, selected = true)); editing = null },
            { editing = null }, title = appTextFormat("%s time", appText(meal.name)), confirmLabel = if (meal.selected) "Use time" else "Turn on reminder")
    }
}
