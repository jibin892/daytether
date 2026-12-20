package com.personalhealth.feature.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.personalhealth.core.designsystem.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.*
import com.personalhealth.core.ui.*

internal fun Due.scheduleTime(): String {
    val close = windowClosesAt() ?: return clockText(minuteAt(millis))
    val endDay = if (today(close) == today(millis)) "" else "${dateLabel(today(close))} · "
    return "${clockText(minuteAt(millis))} – $endDay${clockText(minuteAt(close))}"
}

private fun durationText(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) + 999) / 1_000
    val minutes = (totalSeconds + 59) / 60
    val hours = minutes / 60
    return when {
        hours >= 24 -> listOfNotNull("${hours / 24}d", "${hours % 24}h".takeIf { hours % 24 != 0L }).joinToString(" ")
        hours > 0 -> listOfNotNull("${hours}h", "${minutes % 60}m".takeIf { minutes % 60 != 0L }).joinToString(" ")
        else -> "${minutes} min"
    }
}

internal fun routineCountdown(at: Long, end: Long?, now: Long): String = when {
    now < at -> "In ${durationText(at - now)}"
    end != null && now < end -> "Window open · ${durationText(end - now)} left"
    end != null && now - end < 60_000 -> "Window ended"
    end != null -> "Window ended · ${durationText(now - end)} overdue"
    now - at < 60_000 -> "Due now"
    else -> "${durationText(now - at)} overdue"
}

internal enum class OverdueLevel { AMBER, ORANGE, RED }
internal data class OverduePalette(val foreground: Color, val background: Color)

internal fun overdueLevel(at: Long, end: Long?, now: Long): OverdueLevel? {
    val elapsed = now - (end ?: at)
    return when {
        elapsed < 60_000L -> null
        elapsed < 30 * 60_000L -> OverdueLevel.AMBER
        elapsed < 2 * 60 * 60_000L -> OverdueLevel.ORANGE
        else -> OverdueLevel.RED
    }
}

@Composable
internal fun overduePalette(level: OverdueLevel): OverduePalette {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .4f
    return when (level) {
        OverdueLevel.AMBER -> OverduePalette(
            if (dark) Color(0xFFFFD166) else Color(0xFF755700),
            if (dark) Color(0xFF443713) else Color(0xFFFFF1C7))
        OverdueLevel.ORANGE -> OverduePalette(
            if (dark) Color(0xFFFFB16B) else Color(0xFF8C3C00),
            if (dark) Color(0xFF4A2D1A) else Color(0xFFFFE4CD))
        OverdueLevel.RED -> OverduePalette(colors.onErrorContainer, colors.errorContainer)
    }
}

@Composable
internal fun RoutineTimer(at: Long, end: Long?, now: Long, running: Boolean) {
    val clock by rememberCountdownClock(at, end, now, running)
    val target = if (clock < at) at else end
    if (target != null && clock < target) {
        key(at, end, running, target) {
            CountdownDigits(if (clock < at) "Starts in" else "Window closes in", target - clock, compact = true)
        }
    } else {
        Text(appText(routineCountdown(at, end, clock)), style = MaterialTheme.typography.labelLarge,
            color = overdueLevel(at, end, clock)?.let { overduePalette(it).foreground }
                ?: MaterialTheme.colorScheme.secondary)
    }
}

internal val Kind.completionLabel get() = when (this) {
    Kind.WATER -> "Drank water"
    Kind.SLEEP -> "Went to bed"
    Kind.WAKE -> "Woke up"
    Kind.ASSIGNMENT -> "Mark submitted"
    Kind.EXAM -> "Finished exam"
    Kind.DOSE -> "I gave this dose"
    Kind.VACCINE -> "Vaccine received"
    Kind.VISIT -> "Attended visit"
    else -> "Mark complete"
}

private fun Due.upcomingTime(tomorrow: String): String {
    val date = today(millis)
    return "${if (date == tomorrow) "Tomorrow" else dateLabel(date)} · ${scheduleTime()}"
}

// A diet plan can have differently named meals at different times.
internal val Due.scheduleGroupKey get() = routine.id to title

internal fun List<Due>.scheduleGroups(): List<List<Due>> =
    groupBy { it.scheduleGroupKey }.values.toList()

@Composable
internal fun ScheduleDisclosure(title: String, symbol: Symbol, detail: String?, time: String?,
    expanded: Boolean, toggle: () -> Unit, statusText: String? = null, statusColor: Color? = null,
    statusBackground: Color? = null,
    supporting: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val background by animateColorAsState(when {
        pressed -> colors.surfaceContainerHigh
        expanded -> colors.primaryContainer.copy(alpha = .45f)
        else -> Color.Transparent
    }, tween(DurationFast), label = "Schedule selection")
    val state = appText(if (expanded) "Expanded" else "Collapsed")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val large = LocalDensity.current.fontScale > 1.15f
        val showSymbol = maxWidth >= 240.dp && !large
        val stacked = large || maxWidth < 295.dp || time?.contains(" – ") == true
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(background)
            .clickable(interactionSource = interaction, role = Role.Button,
                onClickLabel = appTextFormat(if (expanded) "Hide %s details" else "Show %s details", title),
                onClick = toggle)
            .semantics { stateDescription = state }
            .heightIn(min = 68.dp).padding(horizontal = 6.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (time != null && !stacked) {
                Text(appText(time), Modifier.width(80.dp), style = MaterialTheme.typography.labelLarge,
                    color = colors.primary)
            } else if (showSymbol) IconTile(symbol, 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (stacked && time != null) Text(appText(time), style = MaterialTheme.typography.labelLarge,
                    color = colors.primary)
                detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
                statusText?.let { status ->
                    if (statusColor == null) Caption(status)
                    else Text(appText(status), Modifier.clip(RoundedCornerShape(9.dp))
                        .background(statusBackground ?: statusColor.copy(alpha = .12f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelLarge, color = statusColor)
                }
                supporting?.invoke()
            }
            ActionAffordance(expanded)
        }
    }
}

@Composable
internal fun ScheduleReveal(visible: Boolean, content: @Composable () -> Unit) {
    val reduced = prefersReducedMotion()
    AnimatedVisibility(visible,
        enter = fadeIn(tween(DurationFast)) + expandVertically(tween(if (reduced) 0 else DurationStandard, easing = EaseOut)),
        exit = fadeOut(tween(DurationFast)) + shrinkVertically(tween(if (reduced) 0 else DurationFast, easing = EaseOut))) {
        content()
    }
}

@Composable
internal fun TaskShareButton(plan: Plan, due: Due, share: (Due, ShareDestination) -> Unit) {
    val person = plan.people.firstOrNull {
        it.id == due.routine.person && it.role != com.personalhealth.core.model.Role.SELF
    }
    ShareShortcut("${due.title}, ${dateLabel(today(due.millis))} at ${clockText(minuteAt(due.millis))}",
        person?.instagramHandle != null, onShare = { share(due, it) })
}

@Composable
internal fun UpcomingRoutines(plan: Plan, future: List<Due>, now: Long, complete: (Due) -> Unit,
    share: (Due, ShareDestination) -> Unit) {
    if (future.isEmpty()) return
    val tomorrow = shiftDay(today(now), 1)
    // Keep each occurrence under its own local date, including snoozes that crossed midnight.
    val zone = kotlinx.datetime.TimeZone.currentSystemDefault()
    val groups = remember(future, zone) {
        future.groupBy { today(it.millis) to it.scheduleGroupKey }.values.toList()
    }
    var openRow by rememberSaveable(tomorrow) { mutableStateOf<String?>(null) }
    Panel {
        SectionTitle("Coming up")
        groups.forEachIndexed { index, times ->
            val first = times.first()
            val day = today(first.millis)
            val expanded = first.key == openRow
            if (index == 0 || today(groups[index - 1].first().millis) != day) {
                Kicker(if (day == tomorrow) "Tomorrow" else dateLabel(day))
            } else HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val detail = listOfNotNull(
                plan.name(first.routine.person).takeIf { plan.people.size > 1 },
                appTextFormat("%s reminders", times.size).takeIf { times.size > 1 }
            ).joinToString(" · ").ifEmpty { null }
            ScheduleDisclosure(first.title, first.routine.kind.symbol(), detail, first.scheduleTime(), expanded,
                toggle = { openRow = if (expanded) null else first.key })
            ScheduleReveal(expanded) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (item in times) key(item.key) {
                        if (times.size > 1) Kicker(item.scheduleTime())
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            UpcomingLogButton(item, tomorrow, complete)
                            TaskShareButton(plan, item, share)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingLogButton(due: Due, tomorrow: String, complete: (Due) -> Unit) {
    val description = appTextFormat("Log %s early, %s", due.title, appText(due.upcomingTime(tomorrow)))
    FilledTonalButton(onClick = { complete(due) }, modifier = Modifier.semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
        Glyph(Symbol.Check, size = 15.dp)
        Spacer(Modifier.width(5.dp))
        Text(com.personalhealth.core.ui.appText("Mark done early"), style = MaterialTheme.typography.labelMedium)
    }
}
