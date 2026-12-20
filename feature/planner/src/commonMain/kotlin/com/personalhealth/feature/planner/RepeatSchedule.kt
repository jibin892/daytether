package com.personalhealth.feature.planner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalhealth.core.ui.Caption
import com.personalhealth.core.ui.Glyph
import com.personalhealth.core.ui.LocalAppLanguage
import com.personalhealth.core.ui.SectionTitle
import com.personalhealth.core.ui.Symbol
import com.personalhealth.core.ui.appText
import com.personalhealth.core.model.AppLanguage
import com.personalhealth.core.model.localizedCopy
import com.personalhealth.core.model.localizedWeekdayShort

internal enum class RepeatMode(val label: String) { ONCE("One time"), DAILY("Every day"), CUSTOM("Choose days") }

internal val everyDay = (1..7).toSet()
private val weekdays = (1..5).toSet()
private val weekends = setOf(6, 7)
private val dayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
internal val selectedDaysSaver = Saver<Set<Int>, IntArray>(save = { it.toIntArray() }, restore = { it.toSet() })

internal fun repeatDaysLabel(days: Set<Int>, language: AppLanguage = AppLanguage.ENGLISH): String = when (days) {
    everyDay -> localizedCopy("Every day", language)
    weekdays -> localizedCopy("Weekdays", language)
    weekends -> localizedCopy("Weekends", language)
    emptySet<Int>() -> localizedCopy("Choose days", language)
    else -> days.sorted().joinToString(if (language == AppLanguage.ARABIC) "، " else ", ") {
        localizedWeekdayShort(it - 1, language)
    }
}

@Composable
internal fun RepeatSchedule(mode: RepeatMode, days: Set<Int>, selectMode: (RepeatMode) -> Unit, selectDays: (Set<Int>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val language = LocalAppLanguage.current
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        val stackModes = maxWidth < 254.dp * textScale
        val dayColumns = (maxWidth / (44.dp * textScale)).toInt().let { if (it >= 7) 7 else it.coerceIn(1, 4) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("Repeat")
            FlowRow(Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = if (stackModes) 1 else 3) {
                for (option in RepeatMode.entries) {
                    val chosen = mode == option
                    val shape = RoundedCornerShape(14.dp)
                    Box(Modifier.weight(1f).clip(shape)
                        .background(if (chosen) colors.primary else colors.surfaceContainer)
                        .border(1.dp, if (chosen) colors.primary else colors.outlineVariant.copy(alpha = .8f), shape)
                        .selectable(chosen, role = Role.RadioButton) { selectMode(option) }
                        .heightIn(min = 50.dp).padding(horizontal = 7.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center) {
                        Text(appText(option.label), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                            color = if (chosen) colors.onPrimary else colors.onSurfaceVariant)
                    }
                }
            }
            Caption(when (mode) {
                RepeatMode.ONCE -> "One reminder on the date you choose below."
                RepeatMode.DAILY -> "Repeats every day using the timing you set below."
                RepeatMode.CUSTOM -> "Choose the days you want this reminder to repeat."
            })
            if (mode == RepeatMode.CUSTOM) {
                Column {
                    for (weekRow in dayNames.indices.chunked(dayColumns)) {
                        Row(Modifier.fillMaxWidth()) {
                            for (index in weekRow) {
                                val day = index + 1
                                val selected = day in days
                                val dayShape = RoundedCornerShape(13.dp)
                                Column(Modifier.weight(1f).clip(dayShape)
                                    .background(if (selected) colors.primaryContainer else colors.surfaceContainer)
                                    .border(1.dp, if (selected) colors.primary.copy(alpha = .55f) else colors.outlineVariant, dayShape)
                                    .toggleable(selected, role = Role.Checkbox) { checked ->
                                        selectDays(if (checked) days + day else days - day)
                                    }.semantics { contentDescription = localizedCopy(dayNames[index], language) }
                                    .heightIn(min = 56.dp).padding(vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                                    Text(localizedWeekdayShort(index, language), style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                                    Box(Modifier.size(22.dp).background(if (selected) colors.primary else Color.Transparent, CircleShape)
                                        .border(1.dp, if (selected) colors.primary else colors.outline, CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        if (selected) Glyph(Symbol.Check, size = 15.dp, tint = colors.onPrimary)
                                    }
                                }
                            }
                            repeat(dayColumns - weekRow.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = days == weekdays, onClick = { selectDays(weekdays) },
                        label = { Text(com.personalhealth.core.ui.appText("Weekdays")) },
                        leadingIcon = if (days == weekdays) {{ Glyph(Symbol.Check, size = 15.dp) }} else null,
                        modifier = Modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(13.dp))
                    FilterChip(selected = days == weekends, onClick = { selectDays(weekends) },
                        label = { Text(com.personalhealth.core.ui.appText("Weekends")) },
                        leadingIcon = if (days == weekends) {{ Glyph(Symbol.Check, size = 15.dp) }} else null,
                        modifier = Modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(13.dp))
                }
                if (days.isEmpty()) Caption("Choose at least one day to save.")
                else Caption("Repeats on ${repeatDaysLabel(days, language)}.")
            }
        }
    }
}
