package com.personalhealth.feature.tracking

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.ActivityDay
import com.personalhealth.core.ui.*
import kotlin.math.roundToLong

@Composable fun ActivityHistory(history: Map<String, ActivityDay>, today: String, close: () -> Unit) {
    var end by rememberSaveable(today) { mutableStateOf(today) }
    var selected by rememberSaveable(today) { mutableStateOf(today) }
    var energy by rememberSaveable { mutableStateOf(false) }
    val dates = remember(end) { (-6..0).map { shiftDay(end, it) } }
    val earliest = minOf(shiftDay(today, -29), history.keys.minOrNull() ?: today)
    fun moveWeek(delta: Int) { end=shiftDay(end,delta); selected=shiftDay(selected,delta) }
    val metric = if (energy) "active kcal" else "steps"
    val values = dates.map { day -> history[day]?.let { if (energy) it.energy else it.steps?.toDouble() } }
    val peak = values.filterNotNull().maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val colors = MaterialTheme.colorScheme
    PickerPanel("Activity history", close, footer = { TextButton(onClick=close) { Text(com.personalhealth.core.ui.appText("Close")) } }) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Steps","Active kcal").forEachIndexed { index, label ->
                SegmentedButton(energy == (index == 1), { energy=index==1 }, SegmentedButtonDefaults.itemShape(index, 2)) { Text(label) }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            IconButton({moveWeek(-7)}, enabled=dates.first()>earliest) { Glyph(Symbol.Back, description="Previous week") }
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
                Text("${dateLabel(dates.first())} – ${dateLabel(end)}", style=MaterialTheme.typography.labelLarge)
            }
            IconButton({moveWeek(7)},enabled=end<today) { Glyph(Symbol.Chevron,description="Next week") }
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement=Arrangement.spacedBy(3.dp)) {
            dates.forEachIndexed { index, date ->
                val value=values[index]
                val description=appTextFormat("%s, %s", appText(dateLabel(date)), value?.let { "${it.roundToLong()} $metric" } ?: appText("No reading"))
                Column(Modifier.weight(1f).selectable(selected==date,role=Role.RadioButton){selected=date}
                    .semantics { contentDescription=description },
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.height(100.dp).fillMaxWidth(),contentAlignment=Alignment.BottomCenter) {
                        if(value!=null) Box(Modifier.fillMaxWidth(.55f)
                            .height((3 + 95 * value / peak).dp).background(if(selected==date) colors.primary else colors.secondary,
                                RoundedCornerShape(topStart=5.dp,topEnd=5.dp)))
                        else Text(com.personalhealth.core.ui.appText("–"),color=colors.onSurfaceVariant)
                    }
                    Text(listOf("M","T","W","T","F","S","S")[weekday(date)-1],style=MaterialTheme.typography.labelMedium)
                    Text(date.takeLast(2).toInt().toString(),style=MaterialTheme.typography.labelSmall,
                        color=if(selected==date) colors.primary else colors.onSurfaceVariant)
                }
            }
        }
        HorizontalDivider()
        val selectedValue=values[dates.indexOf(selected).coerceIn(0,6)]
        SectionTitle(if(selected==today) "Today · ${dateLabel(selected)}" else dateLabel(selected))
        Text(selectedValue?.let { "${it.roundToLong()} $metric" } ?: "No reading for this day.",
            style=MaterialTheme.typography.titleMedium)
        if (values.any { it == null }) Caption("A dash means no reading was available.")
    }
}
