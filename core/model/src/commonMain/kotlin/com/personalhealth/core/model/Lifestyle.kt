package com.personalhealth.core.model

import kotlinx.serialization.Serializable

@Serializable enum class DailyRole(val label: String) { STUDENT("Studying"), WORK("Working"), TRAINING("Training"), CARE("Caring for family"), MEAL_PLAN("Planning meals") }
@Serializable enum class StudyLevel(val label: String) {
    SCHOOL("School · another class"), CLASS_10("Class 10"), CLASS_11("Class 11"), CLASS_12("Class 12"),
    DIPLOMA("Diploma or vocational"), ENGINEERING("B.E. / B.Tech."), UNDERGRAD("Other undergraduate degree"),
    POSTGRAD("Postgraduate degree"), PHD("PhD / research"), OTHER("Another course")
}
@Serializable enum class WorkPattern(val label: String) {
    DESK("Desk or screen work"), SHIFT("Shift work"), ACTIVE("On my feet"), OTHER("Mixed or other")
}
@Serializable data class Lifestyle(
    val roles: Set<DailyRole> = emptySet(), val level: StudyLevel? = null,
    val course: String = "", val work: WorkPattern? = null
)
data class RoutineStarter(val kind: Kind, val title: String)

fun Lifestyle.starters(): List<RoutineStarter> {
    val groups = DailyRole.entries.filter { it in roles }.map { role -> when(role) {
        DailyRole.STUDENT -> when(level) {
            StudyLevel.PHD -> listOf(RoutineStarter(Kind.ASSIGNMENT,"Thesis milestone"), RoutineStarter(Kind.STUDY,"Research reading"), RoutineStarter(Kind.FOCUS,"Writing session"))
            StudyLevel.POSTGRAD -> listOf(RoutineStarter(Kind.ASSIGNMENT,"Dissertation deadline"), RoutineStarter(Kind.EXAM,"Semester exam"), RoutineStarter(Kind.STUDY,"Seminar preparation"))
            StudyLevel.ENGINEERING -> listOf(RoutineStarter(Kind.ASSIGNMENT,"Lab submission"), RoutineStarter(Kind.EXAM,"Practical exam"), RoutineStarter(Kind.STUDY,"Project work"))
            StudyLevel.DIPLOMA -> listOf(RoutineStarter(Kind.EXAM,"Practical assessment"), RoutineStarter(Kind.ASSIGNMENT,"Workshop record"), RoutineStarter(Kind.STUDY,"Skills practice"))
            StudyLevel.UNDERGRAD -> listOf(RoutineStarter(Kind.EXAM,"Semester exam"), RoutineStarter(Kind.ASSIGNMENT,course.trim().takeIf { it.isNotEmpty() }?.let { "$it assignment" } ?: "Coursework deadline"), RoutineStarter(Kind.STUDY,"Tutorial preparation"))
            StudyLevel.CLASS_10, StudyLevel.CLASS_12 -> listOf(RoutineStarter(Kind.STUDY,"${level.label} revision"), RoutineStarter(Kind.EXAM,"Board exam"), RoutineStarter(Kind.ASSIGNMENT,"Assignment deadline"))
            StudyLevel.CLASS_11, StudyLevel.SCHOOL -> listOf(RoutineStarter(Kind.EXAM,"School exam"), RoutineStarter(Kind.ASSIGNMENT,"Homework deadline"), RoutineStarter(Kind.STUDY,course.trim().takeIf { it.isNotEmpty() }?.let { "$it revision" } ?: "Revision session"))
            else -> listOf(RoutineStarter(Kind.EXAM,"Exam"), RoutineStarter(Kind.ASSIGNMENT,"Assignment deadline"), RoutineStarter(Kind.STUDY,if(course.isBlank()) "Study session" else "$course study session"))
        }
        DailyRole.WORK -> when(work) {
            WorkPattern.SHIFT -> listOf(RoutineStarter(Kind.MEAL_PREP,"Pack a shift meal"), RoutineStarter(Kind.SLEEP,"Wind down after work"))
            WorkPattern.ACTIVE -> listOf(RoutineStarter(Kind.WATER,"Water break"), RoutineStarter(Kind.STRETCH,"Stretch break"))
            else -> listOf(RoutineStarter(Kind.EYE_BREAK,"Screen break"), RoutineStarter(Kind.POSTURE,"Posture check"), RoutineStarter(Kind.FOCUS,"Focus session"))
        }
        DailyRole.TRAINING -> listOf(RoutineStarter(Kind.DIET,"Training-day meals"), RoutineStarter(Kind.WORKOUT,"Training session"), RoutineStarter(Kind.WATER,"Water break"))
        DailyRole.CARE -> listOf(RoutineStarter(Kind.VISIT,"Family appointment"), RoutineStarter(Kind.MEAL_PREP,"Prepare family meals"))
        DailyRole.MEAL_PLAN -> listOf(RoutineStarter(Kind.DIET,"My meal plan"), RoutineStarter(Kind.MEAL_PREP,"Meal prep"))
    } }
    return (0..2).flatMap { index -> groups.mapNotNull { it.getOrNull(index) } }.distinctBy { it.title }
}
