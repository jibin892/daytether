package com.personalhealth.core.domain

import com.personalhealth.core.model.Prefs

const val MAX_DAILY_TIMES = 12

/** Both endpoints are reminders. Intervals differ by at most one minute after rounding. */
fun evenlySpacedTimes(first: Int, last: Int, count: Int): List<Int> {
    if (count !in 2..MAX_DAILY_TIMES || first !in 0..1439 || last !in 0..1439) return emptyList()
    val gaps = count - 1
    val span = last - first
    if (span < gaps) return emptyList()
    return List(count) { index -> first + (span * index + gaps / 2) / gaps }
}

fun Prefs.isQuietAt(minute: Int): Boolean = quiet && when {
    quietStart > quietEnd -> minute >= quietStart || minute < quietEnd
    else -> minute in quietStart until quietEnd
}
