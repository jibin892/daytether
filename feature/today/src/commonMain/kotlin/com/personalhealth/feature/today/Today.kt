package com.personalhealth.feature.today

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.progressSemantics
import com.personalhealth.core.designsystem.*
import com.personalhealth.core.domain.*
import com.personalhealth.core.model.*
import com.personalhealth.core.model.Role as PersonRole
import com.personalhealth.core.ui.*

@Composable fun rememberWorkBreakHighlight(plan:Plan, window:WorkWindow?, focus:TodayHighlight?, now:Long):Boolean {
    return remember(plan,window,focus,now) {
        if (window == null || (plan.workBreak.priority == RoutinePriority.NORMAL &&
            (focus == null || focus.due.priority == RoutinePriority.NORMAL))) false
        else workBreakLeadsToday(plan.workBreak.priority, plan.workAlertsIn(window, now).firstOrNull()?.whenMs, focus, now)
    }
}

@Composable fun Today(plan: Plan, now: Long, onShare: (Due, ShareDestination) -> Unit, onLog:(Due)->Unit, onLater:(Due,Long)->Unit, onSkip:(Due)->Unit,
    onEdit:(Routine)->Unit, onAdd:()->Unit, completeNow:(Due)->Unit, onWake:(String)->Unit, onPause:()->Unit, showFocus: Boolean = true, clockRunning: Boolean = true, deviceActivity:@Composable ()->Unit = {}, workBreaks:@Composable ()->Unit = {}, track:RoutineTrack=RoutineTrack.NEUTRAL, recentSkip:Due?=null, undoSkip:()->Unit={}, onContact:(Due,Person,ContactAction)->Unit, onSuggestion:(Routine,Int?)->Unit) {
    val date = today(now)
    val zone = kotlinx.datetime.TimeZone.currentSystemDefault()
    val rows = remember(plan, date, zone) { dueForDay(plan, date, zone) }
    val future = remember(plan, date, zone) { plan.upcomingRoutines(timeOn(shiftDay(date, 1), 0, zone), zone = zone, prioritizeTies = true) }
    val notices = remember(plan, date, zone) { advanceNoticesForDay(plan, date, zone) }
    val logged = remember(plan.records) { plan.records.associateBy { it.key } }
    val selfId = plan.people.firstOrNull { it.role == PersonRole.SELF }?.id
    val household = rows.any { it.routine.person != selfId }
    val open = rows.filter { it.key !in logged }
    val next = todayHighlight(open, future.firstOrNull(), notices, now, usePriorities = true, zone = zone)
    val done = rows.count { logged[it.key]?.outcome == Outcome.DONE }
    val skipped = rows.count { logged[it.key]?.outcome == Outcome.SKIPPED }
    var showRecorded by rememberSaveable(date) { mutableStateOf(false) }
    var expanded by rememberSaveable(date) { mutableStateOf("") }
    PageTitle("Today", localizedCopy(dateLabel(date), LocalAppLanguage.current), eyebrow=true) { if (rows.isNotEmpty() || future.isNotEmpty() || notices.isNotEmpty() || !showFocus) AddRoutineButton(onAdd) }
    val workWindow = remember(plan, now) { plan.workWindows(now, daysAhead = 0).firstOrNull { it.contains(now) } }
    Spread(first = {
        val workFirst = rememberWorkBreakHighlight(plan, workWindow, next, now)
        if(workFirst && showFocus) workBreaks()
        val latestSkip = recentSkip?.takeIf { logged[it.key]?.outcome == Outcome.SKIPPED && rows.any { row -> row.key == it.key } }
        if(showFocus || workFirst) DailyFocus(plan,now,rows,next,done,skipped,onAdd,completeNow,onEdit,clockRunning,onShare,onSkip,
            recentSkip = latestSkip, undoSkip = undoSkip, onContact = onContact)
        if(workWindow != null && !workFirst) workBreaks()
        if (rows.isNotEmpty() || track == RoutineTrack.RESTART) {
            key(date) { DailyProgress(rows.size, done, skipped, household, track) }
        }
        val wakePeople = plan.routines.filter { !it.archived && it.timing==Timing.AFTER_WAKE && date>=it.start &&
            (it.end==null || date<=it.end.orEmpty()) && (if(it.days.isEmpty()) it.start==date else weekday(date) in it.days) }.map{it.person}.distinct()
        for(id in wakePeople) if(id+"@"+date !in plan.wakeTimes) Action("Record wake-up · ${plan.name(id)}",{onWake(id)})
        if(date in plan.pausedDays) Panel { Caption("Flexible reminders are paused today.");Action("Resume reminders",onPause) }
    }, second = {
        if (notices.isNotEmpty()) Panel {
            SectionTitle(if (notices.any { it.at > it.due.millis }) "Reminders today" else "Advance reminders")
            var showAll by rememberSaveable(date) { mutableStateOf(false) }
            (if (showAll) notices else notices.take(3)).forEachIndexed { index, notice ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                RoutineListRow(Symbol.Bell, "${clockText(minuteAt(notice.at))} · ${notice.due.title}",
                    "${if (notice.at > notice.due.millis) "Follow-up · " else ""}${notice.eventDetail()} · ${plan.name(notice.due.routine.person)}", { onEdit(notice.due.routine) })
            }
            if (notices.size > 3) Action(if (showAll) "Show fewer" else "Show all ${notices.size} reminders", { showAll = !showAll })
        }
        if(rows.isNotEmpty()) {
            if (open.isEmpty()) {
                SettingLine("Recorded today", if (rows.size == 1) "1 routine" else "${rows.size} routines",
                    { showRecorded = !showRecorded }, expanded = showRecorded)
            } else {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(com.personalhealth.core.ui.appText("Your schedule"), style = MaterialTheme.typography.titleLarge)
                    Text(appTextFormat("%s remaining", open.size), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val visible = if (showRecorded) rows else open
            val groups = remember(visible) { visible.scheduleGroups() }
            val totals = remember(rows) { rows.groupingBy { it.scheduleGroupKey }.eachCount() }
            val crossesPeriods = groups.any { period(it.first()) != period(it.last()) }
            if (groups.isNotEmpty()) Panel {
                groups.forEachIndexed { index, times -> key(times.first().routine.id, times.first().title) {
                    val first = times.first()
                    val total = totals.getValue(first.scheduleGroupKey)
                    val repeated = total > 1
                    var showTimes by rememberSaveable(date) { mutableStateOf(false) }
                    if (!crossesPeriods && (index == 0 || period(groups[index - 1].first()) != period(first))) {
                        Kicker(period(first))
                    } else if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (repeated) {
                        val pending = times.filter { it.key !in logged }
                        val nextTime = pending.firstOrNull { it.millis <= now && now < (it.windowClosesAt() ?: (it.millis + 60_000L)) }
                            ?: pending.firstOrNull { it.millis >= now } ?: pending.lastOrNull()
                        val detail = listOfNotNull(plan.name(first.routine.person).takeIf { plan.people.size > 1 }, appTextFormat("%s of %s remaining", pending.size, total))
                            .joinToString(" · ")
                        val nextStatus = nextTime?.let {
                            if (it.millis > now) null else routineCountdown(it.millis, it.windowClosesAt(), now)
                        }
                        val urgency = nextTime?.takeIf { it.millis <= now }
                            ?.let { overdueLevel(it.millis, it.windowClosesAt(), now) }?.let { overduePalette(it) }
                        ScheduleDisclosure(first.title, first.routine.kind.symbol(), detail, (nextTime ?: first).scheduleTime(), showTimes,
                            toggle = { showTimes = !showTimes }, statusText = nextStatus,
                            statusColor = urgency?.foreground, statusBackground = urgency?.background)
                    }
                    val occurrences: @Composable () -> Unit = {
                      Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                       for (d in times) key(d.key) {
                        val r = d.routine
                        val record = logged[d.key]
                        val selected = expanded == d.key
                        val status = when (record?.outcome) {
                            Outcome.DONE -> "Recorded"
                            Outcome.SKIPPED -> "Skipped"
                            null -> routineCountdown(d.millis, d.windowClosesAt(), now)
                        }
                        val urgency = if (record == null) overdueLevel(d.millis, d.windowClosesAt(), now)?.let { overduePalette(it) } else null
                        val toggle = { expanded = if (selected) "" else d.key }
                        if (repeated) {
                            SettingLine(d.scheduleTime(), status, toggle, expanded = selected,
                                valueColor = urgency?.foreground, valueBackground = urgency?.background)
                        } else {
                            ScheduleDisclosure(d.title, r.kind.symbol(), plan.name(r.person).takeIf { plan.people.size > 1 },
                                d.scheduleTime(), selected, toggle, statusText = status,
                                statusColor = urgency?.foreground, statusBackground = urgency?.background)
                        }
                        ReminderActions(d, record, plan, now, selected, completeNow, onEdit, onLog, onSkip, onLater, onContact, onShare)
                       }
                      }
                    }
                    if (repeated) ScheduleReveal(showTimes, occurrences) else occurrences()
                } }
            }
            if(open.isNotEmpty() && done+skipped>0) Action(if(showRecorded) "Hide recorded routines" else "Show recorded routines (${done+skipped})",{showRecorded=!showRecorded})
        }
        UpcomingRoutines(plan, future, now, completeNow, onShare)
        if (workWindow == null) workBreaks()
        if (selfId != null) SleepSummary(plan,selfId)
        deviceActivity()
        val canPause = open.any { it.routine.alert && it.routine.kind.flexibleAlerts } ||
            (plan.workAlerts(now, daysAhead = 0).any { today(it.whenMs) == date })
        if (date !in plan.pausedDays && canPause)
            MenuRow(Symbol.Bell,"Pause flexible reminders today",onPause)
        plan.routines.firstNotNullOfOrNull { r->plan.suggestedMinute(r)?.let { r to it } }?.let { (r,time)->
            Panel { SectionTitle("Adjust ${r.title}?"); Caption("Your recent logs cluster around ${clockText(time)}.")
                Actions { Action("Use ${clockText(time)}",{onSuggestion(r,time)}); Action("Dismiss",{onSuggestion(r,null)}) } }
        }
    })
}

@Composable
fun TaskCompletionNotice(event: CompletionEvent?, dismiss: (CompletionEvent) -> Unit) {
    val currentDismiss by rememberUpdatedState(dismiss)
    val timeout = androidx.compose.ui.platform.LocalAccessibilityManager.current
        ?.calculateRecommendedTimeoutMillis(2500L, containsIcons = true, containsText = true) ?: 2500L
    LaunchedEffect(event?.id) {
        if (event != null) {
            kotlinx.coroutines.delay(timeout)
            currentDismiss(event)
        }
    }
    val colors = MaterialTheme.colorScheme
    val reduced = prefersReducedMotion()
    var last by remember { mutableStateOf(event) }
    SideEffect { if (event != null) last = event }
    AnimatedVisibility(event != null, enter = fadeIn(tween(DurationFast)), exit = fadeOut(tween(DurationFast))) {
        val shown = event ?: last ?: return@AnimatedVisibility
        Surface(Modifier.widthIn(max=480.dp).fillMaxWidth().semantics {
            liveRegion = LiveRegionMode.Polite
        }, shape = RoundedCornerShape(20.dp), color = colors.inverseSurface,
            contentColor = colors.inverseOnSurface, shadowElevation = 4.dp) {
            Row(Modifier.padding(14.dp), verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                key(shown.id) {
                    val scale = remember { Animatable(if (reduced) 1f else .8f) }
                    LaunchedEffect(reduced) {
                        if (reduced) scale.snapTo(1f) else scale.animateTo(1f, SpringGentle)
                    }
                    Box(Modifier.size(32.dp).graphicsLayer { scaleX=scale.value;scaleY=scale.value }
                        .background(colors.primaryContainer, CircleShape), contentAlignment=Alignment.Center) {
                        Glyph(Symbol.Check, size=18.dp, tint=colors.onPrimaryContainer)
                    }
                }
                Text(appTextFormat("Nice work — %s is done.", shown.title), Modifier.weight(1f),
                    style=MaterialTheme.typography.titleSmall, maxLines=3, overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ReminderActions(d: Due, record: Entry?, plan: Plan, now: Long, selected: Boolean,
    completeNow: (Due) -> Unit, onEdit: (Routine) -> Unit, onLog: (Due) -> Unit,
    onSkip: (Due) -> Unit, onLater: (Due, Long) -> Unit, onContact:(Due,Person,ContactAction)->Unit, onShare:(Due, ShareDestination)->Unit) {
    val r = d.routine
    ScheduleReveal(selected) {
        Column(Modifier.fillMaxWidth().padding(start=4.dp,bottom=8.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            d.dietInstructions.takeIf { it.isNotBlank() }?.let { Caption(it) }
            if(record!=null) Caption(if(record.outcome==Outcome.SKIPPED) "This reminder was skipped" else "Recorded by ${plan.name(record.recorder)}")
            else {
                if(r.person!=r.owner) Caption("Assigned to ${plan.name(r.owner)}")
                if(r.kind==Kind.DOSE) Caption("Giving this dose has not been confirmed on this device.")
                val contact = plan.people.firstOrNull { it.id == r.person && it.role != PersonRole.SELF }
                if (d.millis <= now && contact?.whatsappNumber?.isNotBlank() == true) {
                    ReminderContactActions(contact) { onContact(d, contact, it) }
                }
            }
            var more by remember(d.key) { mutableStateOf(false) }
            val special = r.kind.clinical || r.kind.studentEvent
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                if (record == null) {
                    FilledTonalButton(onClick = { completeNow(d) },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(appText(r.kind.completionLabel))
                    }
                    if (!special && now >= d.millis) {
                        TextButton(onClick = { onSkip(d) },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Glyph(Symbol.Skip, size = 16.dp)
                            Spacer(Modifier.width(5.dp))
                            Text(appText("Skip"))
                        }
                    }
                } else {
                    TextButton(onClick = { onEdit(r) }) { Text(appText("Edit reminder")) }
                }
                Row {
                    IconButton(onClick = { onShare(d, ShareDestination.WHATSAPP) }) {
                        Glyph(Symbol.Share, description = appTextFormat("Share %s via WhatsApp", d.title), size = 20.dp)
                    }
                    IconButton(onClick = { more = true }) {
                        Glyph(Symbol.More, description = appTextFormat("More options for %s", d.title), size = 20.dp)
                    }
                }
            }
            if (more) PickerPanel(d.title, { more = false }) {
                Caption("${plan.name(r.person)} · ${clockText(minuteAt(d.millis))}")
                if (record == null) {
                    if (!special) {
                        val until = d.snoozeTime(now)
                        val dayLabel = if (today(until) == today(now)) "" else "${dateLabel(today(until))} · "
                        MenuRow(Symbol.Clock, "Snooze until $dayLabel${clockText(minuteAt(until))}") {
                            more = false
                            onLater(d, until)
                        }
                    }
                    val logLabel = if (d.meals.any { it.substitutes.isNotEmpty() }) "Log meal or substitute" else "Record with details"
                    MenuRow(Symbol.Check, logLabel) { more = false; onLog(d) }
                    MenuRow(Symbol.Edit, if (special) "Edit date" else "Edit reminder") { more = false; onEdit(r) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (plan.people.any { it.id == r.person && it.instagramHandle != null }) {
                    MenuRow(Symbol.Person, "Open Instagram chat") { more = false; onShare(d, ShareDestination.INSTAGRAM) }
                }
                MenuRow(Symbol.Share, "More apps") { more = false; onShare(d, ShareDestination.OTHER_APPS) }
            }
        }
    }
}

private fun period(due: Due) = when (minuteAt(due.millis) / 60) {
    in 0..11 -> "Morning"
    in 12..16 -> "Afternoon"
    else -> "Evening"
}

@Composable private fun DailyProgress(total: Int, done: Int, skipped: Int, household: Boolean, track: RoutineTrack) {
    val fraction = if (total == 0) 0f else done.toFloat() / total
    val sweep = animateFloatAsState(fraction, tween(if (prefersReducedMotion()) 0 else 320, easing = FastOutSlowInEasing), label = "Completed routines")
    val colors = MaterialTheme.colorScheme
    GlassSurface {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (total > 0) {
                val largeText = LocalDensity.current.fontScale > 1.35f
                Box(Modifier.size(if (largeText) 48.dp else 62.dp).progressSemantics(fraction), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                        val stroke = 5.dp.toPx()
                        val inset = Offset(stroke / 2, stroke / 2)
                        val bounds = Size(size.width - stroke, size.height - stroke)
                        drawArc(colors.outlineVariant, 0f, 360f, false, inset, bounds, style = Stroke(stroke))
                        if (sweep.value > 0f) drawArc(Brush.linearGradient(listOf(colors.tertiary, colors.primary)),
                            -90f, 360f * sweep.value, false, inset, bounds, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                    val percent by remember(sweep) { derivedStateOf { (sweep.value * 100).roundToInt() } }
                    val complete = done == total && percent == 100
                    if (largeText || complete) Glyph(if (complete) Symbol.Check else Symbol.Target, size = 20.dp, tint = colors.primary)
                    else Text("$percent%", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                SectionTitle(if (household) "Household progress" else "Daily progress")
                if (total > 0) Text(appTextFormat("%s of %s complete", done, total), style = MaterialTheme.typography.bodyLarge)
                when {
                    skipped > 0 -> Caption(appTextFormat("%s remaining · %s skipped", total - done - skipped, skipped))
                    track == RoutineTrack.LOW_EVENING_PROGRESS -> Caption("Fewer than a quarter of your due personal reminders are complete")
                    track == RoutineTrack.RESTART -> Caption("No personal routines completed in the last two days")
                    track == RoutineTrack.ON_TRACK -> Caption("Your routines are on track")
                }
            }
        }
    }
}

private fun AdvanceNotice.eventDetail() =
    "${due.routine.kind.label} · ${dateLabel(today(due.millis))} at ${clockText(minuteAt(due.millis))}"

@Composable fun DailyFocus(plan:Plan, now:Long, rows:List<Due>, highlight:TodayHighlight?, done:Int, skipped:Int, onAdd:()->Unit, completeNow:(Due)->Unit,
    onEdit:(Routine)->Unit = {}, clockRunning: Boolean = true, onShare:(Due, ShareDestination)->Unit, onSkip:(Due)->Unit = {},
    recentSkip: Due? = null, undoSkip: () -> Unit = {}, onContact:(Due,Person,ContactAction)->Unit) {
    val next = highlight?.due
    val focusNotice = highlight?.notice
    val priority = next?.priority?.takeIf { it != RoutinePriority.NORMAL }
    val language = LocalAppLanguage.current
    fun priorityDetail(detail: String) = priority?.let {
        detail + " · " + localizedCopy("${it.label} priority", language)
    } ?: detail
    if (focusNotice != null) {
        val due = focusNotice.due
        val noticeLabel = if (focusNotice.at > due.millis) "Follow-up reminder" else "Advance reminder"
        FocusCard(label=noticeLabel, title=due.title, time=clockText(minuteAt(focusNotice.at)),
            detail=priorityDetail(focusNotice.eventDetail()), button="View details", click={onEdit(due.routine)}, form=due.routine.kind.art(),
            onShare = { onShare(due, it) }, instagramAvailable = plan.people.firstOrNull {
                it.id == due.routine.person && it.role != PersonRole.SELF
            }?.instagramHandle != null,
            status={ RoutineTimer(focusNotice.at, null, now, clockRunning) })
        if (recentSkip != null) SkipUndoAction(recentSkip, undoSkip)
        return
    }
    if(next==null) {
        if (rows.isEmpty()) {
            Cover("Today’s plan", "Your day is open", "Add your first routine for today.", "Add a routine", onAdd)
        } else {
            Cover("Today’s plan", "All accounted for", listOfNotNull(
                "$done recorded".takeIf { done > 0 },
                "$skipped skipped".takeIf { skipped > 0 },
            ).joinToString(" · "))
        }
        if (recentSkip != null) SkipUndoAction(recentSkip, undoSkip)
        return
    }
    val due=next
    val focusClock by rememberCountdownClock(due.millis, due.windowClosesAt(), now, clockRunning)
    val skip: (() -> Unit)? = if (!due.routine.kind.clinical && !due.routine.kind.studentEvent) {
        { onSkip(due) }
    } else null
    val date = today(due.millis)
    val day = when (date) {
        today(now) -> "Today"
        shiftDay(today(now), 1) -> "Tomorrow"
        else -> dateLabel(date)
    }
    val contact = plan.people.firstOrNull {
        it.id == due.routine.person && it.role != PersonRole.SELF && it.whatsappNumber?.isNotBlank() == true
    }
    FocusCard(
        label = "Up next", title = due.title, time = due.scheduleTime(),
        detail = priorityDetail("${appText(day)} · ${plan.name(due.routine.person)}"),
        button = due.routine.kind.completionLabel, click = { completeNow(due) }, form = due.routine.kind.art(),
        onShare = { onShare(due, it) }, onSkip = skip, skipAvailable = focusClock >= due.millis,
        skipLabel = if (due.routine.days.isEmpty() || due.routine.times.size > 1) "Skip" else "Skip today",
        instagramAvailable = plan.people.firstOrNull {
            it.id == due.routine.person && it.role != PersonRole.SELF
        }?.instagramHandle != null,
        contactActions = if (focusClock >= due.millis && contact != null) ({
            ReminderContactActions(contact) { onContact(due, contact, it) }
        }) else null,
        status = { RoutineTimer(due.millis, due.windowClosesAt(), focusClock, running = false) }
    )
    if (recentSkip != null) SkipUndoAction(recentSkip, undoSkip)
}

@Composable
private fun SkipUndoAction(due: Due, undo: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(appTextFormat("Skipped %s · %s", due.title, clockText(minuteAt(due.millis))),
            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = undo, modifier = Modifier.heightIn(min = 48.dp)) { Text(com.personalhealth.core.ui.appText("Undo")) }
    }
}
