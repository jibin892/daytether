package com.personalhealth.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.Prefs
import com.personalhealth.core.designsystem.prefersReducedMotion

@Composable
fun DailyReminderTimes(
    times: List<Int>,
    onChange: (List<Int>) -> Unit,
    quietHours: Prefs? = null,
    singleLabel: String = "Reminder time",
) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (times.size == 1) {
        ClockField(singleLabel, clockText(times.first())) { value ->
            parseTime(value)?.let { onChange(listOf(it)) }
        }
    } else if (times.isNotEmpty()) {
        val summary = if (times.size <= 3) times.joinToString(" · ", transform = ::clockText)
            else appTextFormat("%s reminders", times.size) + " · ${clockText(times.first())}–${clockText(times.last())}"
        SettingLine("Reminder times", summary, { expanded = !expanded }, expanded)
        val reduced = prefersReducedMotion()
        androidx.compose.animation.AnimatedVisibility(expanded,
            enter = if (reduced) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.expandVertically(),
            exit = if (reduced) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.shrinkVertically()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (time in times) AssistChip(onClick = { editing = time }, label = { Text(clockText(time)) })
            }
        }
    }
    QuietTimeNote(times, quietHours)
    val selected = editing
    if (selected != null) {
        val excluded = times.filterNot { it == selected }.toSet()
        fun close() { editing = null }
        ClockDialog(selected, { value ->
            onChange((excluded + value).sorted())
            close()
        }, ::close, excluded = excluded, remove = if (times.size > 1) ({
            onChange(times.filterNot { it == selected })
            close()
        }) else null)
    }
}

@Composable
fun ReminderTimeOptions(times:List<Int>, allowSpread:Boolean, quietHours:Prefs?, onChange:(List<Int>)->Unit) {
    var spread by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    if(allowSpread) {
        SettingLine("Times per day",if(times.size==1) "Once" else "${times.size} times",{spread=true})
    } else if(times.size<MAX_DAILY_TIMES) {
        TextButton(onClick = { adding = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Glyph(Symbol.Plus, size = 18.dp)
            Spacer(Modifier.width(6.dp))
            Text(appText("Add another time"))
        }
    }
    if(spread) SpreadTimesDialog(times,quietHours,{onChange(it);spread=false},{spread=false})
    if(adding) ClockDialog(((times.lastOrNull()?:660)+60)%1440,{onChange((times+it).sorted());adding=false},
        {adding=false},excluded=times.toSet())
}

@Composable
internal fun QuietTimeNote(times: List<Int>, prefs: Prefs?) {
    val muted = if (prefs == null) 0 else times.count(prefs::isQuietAt)
    if (muted > 0) Caption(if (muted == 1) "1 reminder falls in quiet hours and won’t alert."
        else "$muted reminders fall in quiet hours and won’t alert.")
}

private fun intervalText(minutes: Int): String {
    val hours = minutes / 60
    val remainder = minutes % 60
    return listOfNotNull(
        if (hours > 0) "$hours hr" else null,
        if (remainder > 0) "$remainder min" else null,
    ).joinToString(" ")
}

@Composable
private fun TimeTile(label: String, minute: Int, modifier: Modifier, edit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(colors.surfaceContainer)
        .clickable(role = Role.Button, onClickLabel = appTextFormat("Edit %s time", label), onClick = edit)
        .heightIn(min = 54.dp).padding(horizontal = 11.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Kicker(label)
            Text(clockText(minute), style = MaterialTheme.typography.titleSmall)
        }
        Glyph(Symbol.Edit, size = 15.dp, tint = colors.primary)
    }
}

@Composable
private fun SpreadTimesDialog(times: List<Int>, quietHours: Prefs?, apply: (List<Int>) -> Unit, dismiss: () -> Unit) {
    val existing = remember(times) { times.distinct().sorted() }
    var count by rememberSaveable { mutableIntStateOf(existing.size.coerceAtLeast(1)) }
    var first by rememberSaveable { mutableIntStateOf(existing.firstOrNull() ?: 480) }
    var last by rememberSaveable { mutableIntStateOf(if (existing.size > 1) existing.last() else maxOf(1080, (first + 120).coerceAtMost(1439))) }
    var custom by rememberSaveable { mutableStateOf(existing.takeIf { it.isNotEmpty() }?.toIntArray()) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var rangeField by rememberSaveable { mutableStateOf<String?>(null) }
    val even = if (count == 1) listOf(first) else evenlySpacedTimes(first, last, count)
    val slots = custom?.toList() ?: even
    val customized = slots != even
    val fewerLabel = appText("Fewer reminders")
    val moreLabel = appText("More reminders")

    fun setCount(value: Int) {
        if (value != count) { count = value; custom = null }
    }
    fun keepTimes(values: List<Int>) {
        val sorted = values.sorted()
        custom = sorted.toIntArray()
        count = sorted.size
        first = sorted.first()
        if (count > 1) last = sorted.last()
    }

    PickerPanel("Daily reminders", dismiss, footer = {
        FormActionRow(if (count == 1) "Use one time" else "Use $count times", slots.isNotEmpty(), dismiss) { apply(slots) }
    }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(com.personalhealth.core.ui.appText("Times per day"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            FilledTonalIconButton(onClick = { setCount(count - 1) }, enabled = count > 1) {
                Text("−", Modifier.semantics { contentDescription = fewerLabel })
            }
            Text(count.toString(), Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.titleLarge)
            FilledTonalIconButton(onClick = { setCount(count + 1) }, enabled = count < MAX_DAILY_TIMES) {
                Text("+", Modifier.semantics { contentDescription = moreLabel })
            }
        }
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (n in listOf(1,3,6)) {
                val selected = count == n
                Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .background(if (selected) colors.primaryContainer else colors.surfaceContainer)
                    .selectable(selected, role = Role.RadioButton) { setCount(n) }.heightIn(min = 44.dp),
                    contentAlignment = Alignment.Center) { Text(if (n == 1) "Once" else "$n times", style = MaterialTheme.typography.labelLarge) }
            }
        }
        if (count > 1) {
            SectionTitle("Time range")
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 290.dp || LocalDensity.current.fontScale > 1.4f
                if (stacked) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    TimeTile("First reminder", first, Modifier.fillMaxWidth()) { rangeField = "first" }
                    TimeTile("Last reminder", last, Modifier.fillMaxWidth()) { rangeField = "last" }
                } else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TimeTile("First reminder", first, Modifier.weight(1f)) { rangeField = "first" }
                    TimeTile("Last reminder", last, Modifier.weight(1f)) { rangeField = "last" }
                }
            }
        }
        if (slots.isEmpty()) {
            Caption(if (last <= first) "Choose a later end time on the same day." else "Allow at least one minute between reminders.")
        } else {
            if (count > 1) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(com.personalhealth.core.ui.appText("Your reminder times"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (customized) TextButton(onClick = { custom = null }) { Text(com.personalhealth.core.ui.appText("Space evenly")) }
                }
                val span = last - first
                val gaps = count - 1
                val interval = intervalText((span + gaps / 2) / gaps)
                Caption(when {
                    customized -> "Custom times. Changing the count or range spaces them evenly again."
                    span % gaps == 0 -> "Every $interval. Tap a time to edit it."
                    else -> "About every $interval. Tap a time to edit it."
                })
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth < 290.dp || LocalDensity.current.fontScale > 1.4f || count == 1) 1 else 2
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for ((row, group) in slots.chunked(columns).withIndex()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((index, minute) in group.withIndex()) {
                            val label = if (count == 1) "Reminder time" else "Reminder ${row * columns + index + 1}"
                            TimeTile(label, minute, Modifier.weight(1f)) { editing = minute }
                        }
                        if (columns == 2 && group.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            QuietTimeNote(slots, quietHours)
            if (count < MAX_DAILY_TIMES) TextButton(onClick = { adding = true }) {
                Glyph(Symbol.Plus, size = 16.dp); Spacer(Modifier.width(5.dp)); Text(com.personalhealth.core.ui.appText("Add a custom time"))
            }
        }
    }
    rangeField?.let { field ->
        val start = field == "first"
        ClockDialog(if (start) first else last, { value ->
            if (value != (if (start) first else last)) {
                if (start) first = value else last = value
                custom = null
            }
            rangeField = null
        }, { rangeField = null }, title = if (start) "First reminder" else "Last reminder")
    }
    editing?.let { minute ->
        ClockDialog(minute, { value -> keepTimes(slots - minute + value); editing = null }, { editing = null },
            excluded = (slots - minute).toSet(),
            remove = if (count > 1) ({ keepTimes(slots - minute); editing = null }) else null,
            title = "Edit reminder ${slots.indexOf(minute) + 1}")
    }
    if (adding) ClockDialog(((slots.lastOrNull() ?: 660) + 60) % 1440,
        { value -> keepTimes(slots + value); adding = false }, { adding = false }, excluded = slots.toSet(),
        title = "Add a custom time")
}
