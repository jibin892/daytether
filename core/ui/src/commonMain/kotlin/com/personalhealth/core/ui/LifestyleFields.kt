package com.personalhealth.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.personalhealth.core.model.*


@Composable fun rememberLifestyle(initial: Lifestyle = Lifestyle()) =
    rememberSaveable(stateSaver = listSaver<Lifestyle,String>(
        save={ listOf(it.level?.name.orEmpty(), it.course, it.work?.name.orEmpty()) + it.roles.map(DailyRole::name) },
        restore={ Lifestyle(it.drop(3).map(DailyRole::valueOf).toSet(), it[0].ifBlank { null }?.let(StudyLevel::valueOf),
            it[1], it[2].ifBlank { null }?.let(WorkPattern::valueOf)) })) { mutableStateOf(initial) }

@Composable fun LifestyleFields(
    value: Lifestyle, heading: String = "What does your day include?",
    roles: List<DailyRole> = DailyRole.entries, schoolClasses: Boolean = false,
    optionDetails: Map<DailyRole, String> = emptyMap(), change: (Lifestyle)->Unit
) {
    SectionTitle(heading)
    Caption(if (optionDetails.isEmpty()) "Choose any that fit, or leave this blank."
        else "Pick any that fit. This helps us suggest routines for your day.")
    fun toggleRole(role: DailyRole) {
        val roles=if(role in value.roles) value.roles-role else value.roles+role
        change(value.copy(roles=roles, level=value.level.takeIf { DailyRole.STUDENT in roles },
            course=if(DailyRole.STUDENT in roles) value.course else "", work=value.work.takeIf { DailyRole.WORK in roles }))
    }
    if (optionDetails.isEmpty()) {
        Choices(roles.map { it.label }, value.roles.map { it.label }.toSet()) { label ->
            toggleRole(DailyRole.entries.first { it.label == label })
        }
    } else {
        val colors = MaterialTheme.colorScheme
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 360.dp && LocalDensity.current.fontScale < 1.45f) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (pair in roles.chunked(columns)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (role in pair) {
                            val selected = role in value.roles
                            Surface(
                                Modifier.weight(1f),
                                color = if (selected) colors.primaryContainer else colors.surfaceContainer,
                                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                shape = RoundedCornerShape(17.dp),
                                border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant)
                            ) {
                                Row(
                                    Modifier.toggleable(selected, role = Role.Checkbox) { toggleRole(role) }
                                        .heightIn(min = 74.dp).padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    IconTile(role.dailyRoleSymbol(), 34.dp)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(appText(role.label), style = MaterialTheme.typography.titleSmall)
                                        Text(appText(optionDetails.getValue(role)), style = MaterialTheme.typography.bodySmall,
                                            color = if (selected) colors.onPrimaryContainer.copy(alpha = .82f) else colors.onSurfaceVariant)
                                    }
                                    if (selected) Glyph(Symbol.Check, size = 17.dp, tint = colors.primary)
                                }
                            }
                        }
                        if (pair.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    if (DailyRole.STUDENT in value.roles && schoolClasses) {
        val upperClasses = listOf(StudyLevel.CLASS_10, StudyLevel.CLASS_11, StudyLevel.CLASS_12)
        val another = "Another class"
        val classes = (1..9).map { "Class $it" } + upperClasses.map { it.label } + another
        val selected = when (val level = value.level) {
            null -> "Choose class"
            StudyLevel.SCHOOL -> value.course.ifBlank { another }
            StudyLevel.OTHER -> another
            else -> level.label
        }
        SettingMenu("School class", selected, classes) { label ->
            val level = upperClasses.firstOrNull { it.label == label }
            change(when {
                label == selected -> value
                label == another -> value.copy(level = StudyLevel.OTHER, course = "")
                level != null -> value.copy(level = level, course = "")
                else -> value.copy(level = StudyLevel.SCHOOL, course = label)
            })
        }
        if (value.level == StudyLevel.OTHER || (value.level == StudyLevel.SCHOOL && value.course !in classes)) {
            Field("Class name · optional", value.course, { change(value.copy(course = it.take(60))) }, placeholder = "e.g. Year 8")
        }
    } else if (DailyRole.STUDENT in value.roles) {
        SettingMenu("Class or degree",value.level?.label ?: "Choose level",StudyLevel.entries.map { it.label }) { label ->
            change(value.copy(level=StudyLevel.entries.first { it.label==label },course=""))
        }
        if (value.level in listOf(StudyLevel.SCHOOL,StudyLevel.UNDERGRAD,StudyLevel.OTHER))
            Field("Class or course · optional",value.course,{change(value.copy(course=it.take(60)))},placeholder="e.g. Class 9 or B.Com.")
    }
    if (DailyRole.WORK in value.roles) SettingMenu("Type of work",value.work?.label ?: "Choose work pattern",WorkPattern.entries.map { it.label }) { label ->
        change(value.copy(work=WorkPattern.entries.first { it.label==label }))
    }
}

private fun DailyRole.dailyRoleSymbol() = when (this) {
    DailyRole.STUDENT -> Symbol.Book
    DailyRole.WORK -> Symbol.Target
    DailyRole.TRAINING -> Symbol.Sport
    DailyRole.CARE -> Symbol.People
    DailyRole.MEAL_PLAN -> Symbol.Meal
}
