package com.personalhealth.core.domain

import com.personalhealth.core.model.Due
import com.personalhealth.core.model.RoutinePriority
import kotlinx.datetime.TimeZone

data class TodayHighlight(val due: Due, val notice: AdvanceNotice? = null) {
    val at get() = notice?.at ?: due.millis
}

/** Selects the home card only. Schedules, notifications and chronological agenda rows keep their own order. */
fun todayHighlight(open: List<Due>, nextDay: Due?, notices: List<AdvanceNotice>, now: Long,
    usePriorities: Boolean, zone: TimeZone = TimeZone.currentSystemDefault()): TodayHighlight? {
    if (!usePriorities || (open.none { it.priority != RoutinePriority.NORMAL } &&
            notices.none { it.due.priority != RoutinePriority.NORMAL } && nextDay?.priority != RoutinePriority.HIGH)) {
        val next = open.firstOrNull { it.millis <= now && now < (it.windowClosesAt(zone) ?: (it.millis + 60_000)) }
            ?: open.firstOrNull { it.millis > now } ?: nextDay ?: open.lastOrNull()
        val notice = notices.firstOrNull { it.at >= now }
        val focusNotice = if (next == null) notice ?: notices.lastOrNull() else notice?.takeIf { it.at < next.millis }
        return focusNotice?.let { TodayHighlight(it.due, it) } ?: next?.let { TodayHighlight(it) }
    }
    val items = buildList {
        open.forEach { add(TodayHighlight(it)) }
        notices.forEach { add(TodayHighlight(it.due, it)) }
        if (nextDay != null) add(TodayHighlight(nextDay))
    }
    return items.minWithOrNull(compareBy<TodayHighlight> { item ->
        val close = if (item.notice == null) item.due.windowClosesAt(zone) else null
        timeGroup(item.at, close, now, item.due.priority, item.notice != null,
            item.notice == null && item.due.key == nextDay?.key)
    }
        .thenByDescending { it.due.priority }
        .thenBy { if (it.at < now) -it.at else it.at }
        .thenBy { it.due.key })
}

private fun timeGroup(at:Long, close:Long?, now:Long, priority:RoutinePriority, advance:Boolean, laterDay:Boolean):Int = when {
    at <= now && now < (close ?: (at + 60_000)) -> 0
    at > now && at - now <= 15 * 60_000 -> 1
    at < now && !advance && close == null && priority == RoutinePriority.HIGH -> 2
    at > now && !laterDay -> 3
    laterDay -> 4
    !advance -> 5
    else -> 6
}

fun workBreakLeadsToday(priority:RoutinePriority, at:Long?, focus:TodayHighlight?, now:Long,
    zone:TimeZone = TimeZone.currentSystemDefault()):Boolean {
    if (at == null) return false
    if (focus == null) return priority == RoutinePriority.HIGH
    if (focus.due.priority == RoutinePriority.NORMAL && priority == RoutinePriority.NORMAL) return false
    val workGroup = timeGroup(at, null, now, priority, advance=false, laterDay=false)
    val close = if (focus.notice == null) focus.due.windowClosesAt(zone) else null
    val focusGroup = timeGroup(focus.at, close, now, focus.due.priority, focus.notice != null,
        localTime(focus.at,zone).date > localTime(now,zone).date)
    return when {
        workGroup != focusGroup -> workGroup < focusGroup
        priority != focus.due.priority -> priority > focus.due.priority
        else -> at < focus.at
    }
}
