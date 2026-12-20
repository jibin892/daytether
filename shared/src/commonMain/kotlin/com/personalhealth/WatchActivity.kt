package com.personalhealth

import com.personalhealth.core.domain.*
import com.personalhealth.core.health.mergeActivityDays
import com.personalhealth.core.model.*

interface WatchActivityDevice {
    val supportsWatchActivity: Boolean get() = true
    fun discoverWatchSources(done: (List<WatchSource>, String) -> Unit)
    fun openWatchSettings()
    fun refreshLinkedWatches()
}

internal fun Plan.linkWatch(source: WatchSource, person: String, day: String): Plan {
    if (people.none { it.id == person } || watchLinks.any {
            it.disconnectedDay == null && (it.source == source.packageName || it.person == person)
        }) return this
    // A daily aggregate cannot be split between two wearers on the handover date.
    val handover = watchLinks.any { it.disconnectedDay == day && (it.source == source.packageName || it.person == person) }
    val start = if (handover) shiftDay(day, 1) else day
    return copy(watchLinks = watchLinks + WatchLink(newId(), source.packageName, source.label, person, start))
}

internal fun Plan.disconnectWatch(link: WatchLink, day: String): Plan = copy(watchLinks = watchLinks.mapNotNull {
    when {
        it.id != link.id || it.disconnectedDay != null -> it
        it.firstDay > day -> null
        else -> it.copy(disconnectedDay = day)
    }
})

internal fun Plan.withWatchDays(linkId: String, days: Map<String, ActivityDay>, day: String): Plan {
    val link = watchLinks.firstOrNull { it.id == linkId && it.disconnectedDay == null } ?: return this
    if (people.none { it.id == link.person }) return this
    val previous = memberActivity[link.person].orEmpty()
    val accepted = days.filterKeys { validDay(it) && it >= link.firstDay && it <= day }
    val next = mergeActivityDays(previous, accepted)
    return if (next == previous) this else copy(memberActivity = memberActivity + (link.person to next))
}
