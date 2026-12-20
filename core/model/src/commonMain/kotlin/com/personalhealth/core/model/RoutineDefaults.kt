package com.personalhealth.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class DefaultAlert(val label: String) {
    BY_ROUTINE("Choose for me"), NOTIFICATION("Send a notification"), ALARM("Ring an alarm"), OFF("No alert");

    fun rings(kind: Kind) = this == ALARM || (this == BY_ROUTINE && kind == Kind.WAKE)
}

@Serializable
enum class DefaultRepeat(val label: String, val days: Set<Int>) {
    DAILY("Every day", (1..7).toSet()), WEEKDAYS("Weekdays", (1..5).toSet()), WEEKENDS("Weekends", setOf(6, 7))
}

@Serializable
enum class RoutineTimeSlot(val label: String, val suggested: Int) {
    WAKE("Wake up", Kind.WAKE.minute), BED("Bedtime", Kind.SLEEP.minute), WATER("Water", Kind.WATER.minute),
    BREAKFAST("Breakfast", 480), LUNCH("Lunch", 780), DINNER("Dinner", 1140),
    WORKOUT("Exercise", Kind.WORKOUT.minute), STUDY("Study or practice", Kind.STUDY.minute),
    ADVANCE("Exam and deadline advance notice", 1080), CUSTOM("Custom routine", Kind.CUSTOM.minute)
}

@Serializable
data class RoutineDefaults(
    val alert: DefaultAlert = DefaultAlert.BY_ROUTINE,
    val repeat: DefaultRepeat = DefaultRepeat.DAILY,
    val priority: RoutinePriority = RoutinePriority.NORMAL,
    val times: Map<RoutineTimeSlot, Int> = emptyMap(),
    val reminderTiming: ReminderTiming = ReminderTiming()
) {
    fun minute(slot: RoutineTimeSlot): Int = times[slot]?.takeIf { it in 0..1439 } ?: slot.suggested

    fun minute(kind: Kind): Int = when (kind) {
        Kind.WAKE -> minute(RoutineTimeSlot.WAKE)
        Kind.SLEEP -> minute(RoutineTimeSlot.BED)
        Kind.WATER -> minute(RoutineTimeSlot.WATER)
        Kind.MEAL -> minute(RoutineTimeSlot.LUNCH)
        Kind.STUDY -> minute(RoutineTimeSlot.STUDY)
        Kind.ACTIVITY, Kind.SPORT, Kind.WORKOUT -> minute(RoutineTimeSlot.WORKOUT)
        Kind.CUSTOM -> minute(RoutineTimeSlot.CUSTOM)
        else -> kind.minute
    }

    fun mealMinute(occasion: MealOccasion): Int? = when (occasion) {
        MealOccasion.BREAKFAST -> minute(RoutineTimeSlot.BREAKFAST)
        MealOccasion.LUNCH -> minute(RoutineTimeSlot.LUNCH)
        MealOccasion.DINNER -> minute(RoutineTimeSlot.DINNER)
        MealOccasion.DRINK -> times[RoutineTimeSlot.WATER]?.takeIf { it in 0..1439 }
        else -> occasion.suggestedMinute
    }
}
