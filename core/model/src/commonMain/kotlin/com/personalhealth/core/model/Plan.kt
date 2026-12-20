package com.personalhealth.core.model

import kotlinx.serialization.Serializable

enum class RoutineGroup(val label: String) {
    DAILY("Daily life"), MOVE("Movement & fitness"), WORK("Work & study"),
    MIND("Mind & downtime"), FAMILY("Family & home"), CARE("Care reminders")
}

@Serializable
enum class Kind(val label: String, val defaultTitle: String, val minute: Int, val group: RoutineGroup) {
    WATER("Water", "Drink water", 600, RoutineGroup.DAILY),
    MEAL("Meals", "Lunch", 780, RoutineGroup.DAILY),
    SLEEP("Sleep", "Wind down", 1320, RoutineGroup.DAILY),
    WAKE("Wake up", "Wake up", 420, RoutineGroup.DAILY),
    ACTIVITY("Movement", "Take a walk", 1080, RoutineGroup.MOVE),
    SPORT("Sport", "Badminton", 1080, RoutineGroup.MOVE),
    CUSTOM("Custom", "My routine", 720, RoutineGroup.DAILY),
    VISIT("Appointment", "Appointment", 600, RoutineGroup.CARE),
    VACCINE("Vaccination", "Vaccination visit", 600, RoutineGroup.CARE),
    DOSE("Medicine or vitamin", "Medicine or vitamin reminder", 480, RoutineGroup.CARE),
    PERSONAL_CARE("Personal care", "Brush and floss", 1260, RoutineGroup.DAILY),
    MEAL_PREP("Meal prep", "Prepare tomorrow’s lunch", 1170, RoutineGroup.DAILY),
    OUTDOORS("Time outdoors", "Step outside", 750, RoutineGroup.DAILY),
    STRETCH("Stretching", "Stretch break", 630, RoutineGroup.MOVE),
    WORKOUT("Workout", "Go to the gym", 1080, RoutineGroup.MOVE),
    YOGA("Yoga", "Yoga practice", 450, RoutineGroup.MOVE),
    EYE_BREAK("Screen and eye break", "Look away from the screen", 660, RoutineGroup.WORK),
    POSTURE("Posture check", "Check my desk posture", 630, RoutineGroup.WORK),
    STAND("Standing break", "Stand up from my desk", 900, RoutineGroup.WORK),
    FOCUS("Focus time", "Start a focus session", 540, RoutineGroup.WORK),
    STUDY("Study or practice", "Practice a skill", 1020, RoutineGroup.WORK),
    BREATHING("Breathing break", "Pause for a few breaths", 720, RoutineGroup.MIND),
    MEDITATE("Meditation", "Take a quiet moment", 450, RoutineGroup.MIND),
    JOURNAL("Journaling", "Write a journal entry", 1230, RoutineGroup.MIND),
    READ("Reading", "Read a few pages", 1260, RoutineGroup.MIND),
    HOBBY("Hobby time", "Spend time on a hobby", 1110, RoutineGroup.MIND),
    CHECK_IN("Family check-in", "Call a family member", 1140, RoutineGroup.FAMILY),
    SCHOOL("School preparation", "Pack the school bag", 1170, RoutineGroup.FAMILY),
    CHORES("Household task", "Take care of a chore", 1080, RoutineGroup.FAMILY),
    PET("Pet care", "Feed the pet", 480, RoutineGroup.FAMILY),
    EXAM("Exam", "Exam", 540, RoutineGroup.WORK),
    ASSIGNMENT("Assignment deadline", "Assignment", 1439, RoutineGroup.WORK),
    DIET("Diet plan", "My diet plan", 480, RoutineGroup.DAILY);

    val clinical get() = group == RoutineGroup.CARE
    val studentEvent get() = this == EXAM || this == ASSIGNMENT
    val flexibleAlerts get() = !clinical && this != WAKE && !studentEvent
}
@Serializable enum class Role(val label: String) { SELF("Me"), ADULT("Adult"), CHILD("Child") }
enum class ShareDestination { WHATSAPP, INSTAGRAM, OTHER_APPS }
enum class ContactAction { WHATSAPP, CALL, MESSAGE }
data class CompletionEvent(val id: Int, val title: String)
@Serializable data class Person(
    val id: String, val name: String, val role: Role, val photo: String? = null,
    val lifestyle: Lifestyle = Lifestyle(), val childStage: ChildStage? = null, val activity: String = "",
    val whatsappNumber: String? = null, val instagramHandle: String? = null
)
@Serializable enum class RoutinePriority(val label: String) { LOW("Low"), NORMAL("Normal"), HIGH("High") }
@Serializable enum class Timing { FIXED, WINDOW, AFTER_WAKE }
@Serializable enum class MealOccasion(val label: String, val suggestedMinute: Int?) {
    BREAKFAST("Breakfast", 480), LUNCH("Lunch", 780), DINNER("Dinner", 1140),
    SNACK("Snack", 960), DRINK("Drink", null), BEFORE_TRAINING("Before training", null),
    AFTER_TRAINING("After training", null), CUSTOM("Specific time", null)
}
@Serializable data class DietMeal(val name: String, val minute: Int, val instructions: String = "",
    val occasion: MealOccasion = MealOccasion.CUSTOM, val substitutes: List<String> = emptyList()) {
    val substituteLabel get() = substitutes.takeIf { it.isNotEmpty() }?.joinToString(" or ", prefix = "Instead, you can have ")
}
@Serializable data class StudyReminders(
    val daysBefore: Int = 1, val advanceMinute: Int = 1080,
    val minutesBefore: Int = 0, val atEvent: Boolean = true,
    val advanceMinutesBefore: Int? = null,
) {
    val hasReminderTime get() = atEvent || daysBefore > 0 || minutesBefore > 0 || (advanceMinutesBefore ?: 0) > 0
}
@Serializable data class StudySession(val id: String, val subject: String, val date: String, val minute: Int)
const val DEFAULT_EXAM_ALARM_MINUTES = 30
@Serializable data class ReminderOffset(
    val before: Boolean, val amount: Int, val calendarDays: Boolean = false, val clockMinute: Int? = null
) {
    fun fitsTimes(minutes: List<Int>) = !calendarDays || amount != 0 || clockMinute == null || minutes.isEmpty() ||
        minutes.all { if (before) clockMinute < it else clockMinute > it }

    val valid get() = if (calendarDays) amount in (if (clockMinute == null) 1 else 0)..30 &&
        (clockMinute == null || clockMinute in 0..1439) else amount in 1..43_200 && clockMinute == null
}
@Serializable data class ReminderTiming(val atTime: Boolean = true, val offsets: List<ReminderOffset> = emptyList())
@Serializable data class Routine(
    val id: String, val title: String, val kind: Kind, val person: String, val owner: String,
    val start: String, val times: List<Int>, val days: Set<Int> = emptySet(),
    val end: String? = null, val note: String = "", val alert: Boolean = true,
    val archived: Boolean = false, val zone: String? = null,
    val timing: Timing = Timing.FIXED, val windowEnd: Int? = null, val wakeDelay: Int = 30,
    val prepareDayBefore: Boolean = false, val sourceUpdateId: String? = null, val ring: Boolean = false,
    val studyReminders: StudyReminders? = null, val dietMeals: List<DietMeal> = emptyList(),
    val priority: RoutinePriority = RoutinePriority.NORMAL, val reminderPriorities: Map<Int, RoutinePriority> = emptyMap(),
    val reminderTiming: ReminderTiming = ReminderTiming(), val workBreakSlot: Boolean = false,
    val studySessions: List<StudySession> = emptyList()
)
@Serializable enum class Outcome { DONE, SKIPPED }
@Serializable data class Entry(
    val key: String, val routineId: String, val person: String, val title: String,
    val kind: Kind, val outcome: Outcome, val at: Long, val saved: Long,
    val actor: String, val recorder: String, val detail: String = "",
    val amount: Double? = null, val unit: String = "", val originalDate: String = "", val instructions: String = "", val bedtimeLogged: Boolean = false
)
@Serializable data class Change(val key: String, val text: String, val at: Long, val person: String)
@Serializable enum class Appearance { SYSTEM, LIGHT, DARK }
@Serializable enum class AppLanguage(val tag: String, val nativeName: String) {
    ENGLISH("en", "English (default)"), MALAYALAM("ml", "മലയാളം"), ARABIC("ar", "العربية"), HINDI("hi", "हिन्दी")
}
@Serializable data class Prefs(
    val quietStart: Int = 1320, val quietEnd: Int = 420, val quiet: Boolean = true,
    val privateAlerts: Boolean = false, val suggestions: Boolean = true,
    val dismissed: Set<String> = emptySet(), val appearance: Appearance = Appearance.SYSTEM, val liveCountdown: Boolean = false,
    val noteBedtimeOpens: Boolean = true, val routineDefaults: RoutineDefaults = RoutineDefaults(),
    val language: AppLanguage = AppLanguage.ENGLISH
)
@Serializable data class SharedSchedule(val start: String, val days: Set<Int>, val times: List<Int>, val end: String? = null)
@Serializable data class FamilyUpdate(
    val version: Int = 1, val id: String, val person: String, val task: String,
    val kind: String, val whenText: String, val status: String, val sharedAt: Long,
    val reminderDate: String? = null, val reminderMinute: Int? = null, val reminderAt: Long? = null, val senderId: String? = null,
    val schedule: SharedSchedule? = null
)
@Serializable data class AlertTest(val id: String, val at: Long, val ring: Boolean) {
    val key get() = "test-alert:$id"
    val title get() = if (ring) "Test alarm" else "Test notification"
    fun spec(language: AppLanguage = AppLanguage.ENGLISH) = AlertSpec(
        key, at, localizedCopy(title, language), localizedCopy("A preview from Daytether.", language), "test",
        ring = ring, language = language.tag
    )
}
@Serializable data class Plan(
    val version: Int = 1, val people: List<Person> = emptyList(),
    val routines: List<Routine> = emptyList(), val records: List<Entry> = emptyList(),
    val snoozes: Map<String,Long> = emptyMap(), val changes: List<Change> = emptyList(),
    val inbox: List<FamilyUpdate> = emptyList(), val prefs: Prefs = Prefs(),
    val wakeTimes: Map<String,Long> = emptyMap(), val pausedDays: Set<String> = emptySet(),
    val workBreak: WorkBreak = WorkBreak(), val alertTests: List<AlertTest> = emptyList(),
    val activityHistory: Map<String, ActivityDay> = emptyMap(), val introSeen: Boolean = false,
    val bedtimeActivity: Map<String, BedtimeActivity> = emptyMap(),
    val watchLinks: List<WatchLink> = emptyList(),
    val memberActivity: Map<String, Map<String, ActivityDay>> = emptyMap()
) {
    fun name(id: String) = people.firstOrNull { it.id == id }?.name ?: id
}
data class Due(val routine: Routine, val day: String, val minute: Int, val millis: Long, val studySession: StudySession? = null) {
    val key get() = occurrenceKey(routine.id, day, minute,
        studySession?.id?.takeUnless { it.startsWith("legacy-") })
    val priority get() = routine.reminderPriorities[minute] ?: routine.priority
    val examAlarmAt: Long? get() {
        if (routine.kind != Kind.EXAM || !routine.alert || !routine.ring) return null
        val lead = routine.studyReminders?.minutesBefore?.takeIf { it > 0 } ?: DEFAULT_EXAM_ALARM_MINUTES
        return millis - lead * 60_000L
    }
    val meals get() = routine.dietMeals.filter { it.minute == minute }
    val title get() = studySession?.subject?.takeIf { it.isNotBlank() }
        ?: meals.joinToString(" + ") { it.name }.ifEmpty { routine.title }
    val dietInstructions: String get() {
        val items = meals
        return items.mapNotNull { item ->
            val text = listOfNotNull(item.instructions.takeIf { it.isNotBlank() }, item.substituteLabel).joinToString("\n")
            if (text.isEmpty()) null else if (items.size == 1) text else "${item.name} · $text"
        }.joinToString("\n")
    }
}
fun occurrenceKey(id: String, date: String, minute: Int, sessionId: String? = null) =
    "$id@$date@$minute" + (sessionId?.let { "@$it" } ?: "")
@Serializable data class AlertSpec(val key: String, val whenMs: Long, val title: String, val body: String, val category: String, val ring:Boolean=false, val live:Boolean=false,
    val silent: Boolean = false, val ringUntil: Long? = null, val language: String = "en")
@Serializable data class Readings(val steps: Long? = null, val energy: Double? = null, val message: String = "Connect your device to see today’s activity.", val at: Long? = null, val lastSuccessAt: Long? = null, val automatic: Boolean = false)

@Serializable data class ActivityDay(val steps: Long? = null, val energy: Double? = null)

@Serializable data class BedtimeActivity(val person: String, val planned: Long, val lastOpen: Long)
