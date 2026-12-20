package com.personalhealth.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class BreakPrompt(val label: String, val instruction: String) {
    EYES("Eye break", "Look away from your screen and focus on something across the room."),
    MOVE("Movement break", "Step away for a short walk or change position."),
    REST("Seated break", "Find a seat and take a moment off your feet."),
    WATER("Water break", "Pause for a drink of water."),
}

@Serializable
data class WorkHours(val startMinute: Int = 540, val endMinute: Int = 1020, val days: Set<Int> = (1..5).toSet()) {
    val valid get() = startMinute in 0..1439 && endMinute in 0..1439 && startMinute != endMinute &&
        days.isNotEmpty() && days.all { it in 1..7 }
}

@Serializable
data class WorkBreak(
    val prompt: BreakPrompt = BreakPrompt.EYES,
    val everyMinutes: Int = 120,
    val lengthHours: Int = 8,
    val anchor: Long = 0,
    val endsAt: Long = 0,
    val ring: Boolean = false,
    val duringQuietHours: Boolean = false,
    val hours: WorkHours? = null,
    val followSleep: Boolean = true,
    val fallbackWake: Int? = null,
    val skippedShift: String? = null,
    val savedHours: WorkHours? = null,
    val priority: RoutinePriority = RoutinePriority.NORMAL,
)
