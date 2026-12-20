package com.personalhealth.core.model

import kotlinx.serialization.Serializable

@Serializable enum class ChildStage(val label: String) {
    BABY("Baby or toddler"), PRESCHOOL("Preschool"), SCHOOL("School-age")
}

fun Person.dailyDetails(): String = buildList {
    if (role == Role.CHILD) childStage?.let { add(it.label) }
    for (dailyRole in DailyRole.entries.filter { it in lifestyle.roles }) {
        add(when (dailyRole) {
            DailyRole.STUDENT -> lifestyle.course.ifBlank {
                if (childStage == ChildStage.SCHOOL && lifestyle.level in listOf(StudyLevel.OTHER, StudyLevel.SCHOOL)) dailyRole.label
                else lifestyle.level?.label ?: dailyRole.label
            }
            DailyRole.WORK -> lifestyle.work?.label ?: dailyRole.label
            else -> dailyRole.label
        })
    }
    if (activity.isNotBlank()) add(activity)
}.joinToString(" · ")

fun Person.routineIdeas(): List<RoutineStarter> = buildList {
    if (activity.isNotBlank()) add(RoutineStarter(Kind.HOBBY, activity.trim()))
    if (role != Role.CHILD) {
        addAll(lifestyle.starters())
        return@buildList
    }
    when (childStage) {
        ChildStage.BABY -> {
            add(RoutineStarter(Kind.MEAL, "Feeding time"))
            add(RoutineStarter(Kind.CUSTOM, "Nap time"))
            add(RoutineStarter(Kind.HOBBY, "Playtime"))
        }
        ChildStage.PRESCHOOL -> {
            add(RoutineStarter(Kind.READ, "Story time"))
            add(RoutineStarter(Kind.OUTDOORS, "Outdoor play"))
            add(RoutineStarter(Kind.SCHOOL, "Preschool pickup"))
        }
        ChildStage.SCHOOL, null -> {
            if (DailyRole.TRAINING in lifestyle.roles) add(RoutineStarter(Kind.SPORT, "Sports practice"))
            addAll(lifestyle.copy(roles = lifestyle.roles - DailyRole.TRAINING).starters())
            if (childStage == ChildStage.SCHOOL) {
                if (DailyRole.STUDENT in lifestyle.roles) add(RoutineStarter(Kind.SCHOOL, "Pack the school bag"))
                add(RoutineStarter(Kind.OUTDOORS, "Outdoor play"))
            }
        }
    }
}.distinctBy { it.title.lowercase() }

fun Plan.routinesFor(person: Person): List<Routine> =
    routines.filter { it.person == person.id && !it.archived }

fun Plan.remainingIdeasFor(person: Person): List<RoutineStarter> {
    val scheduled = routinesFor(person).map { it.title.lowercase() }.toSet()
    return person.routineIdeas().filterNot { it.title.lowercase() in scheduled }
}

val FamilyUpdate.routineIdeaKind: Kind? get() = if (id.startsWith("idea:") && reminderDate == null)
    Kind.entries.firstOrNull { it.label == kind && (!it.clinical || it == Kind.VISIT) } else null
