package com.personalhealth.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalhealth.core.model.*

@Composable fun MemberDetailsSheet(
    member: Person, people: List<Person>, dismiss: () -> Unit, save: (Person) -> Boolean,
    photoRow: (@Composable (String) -> Unit)? = null,
    onChoosePhoneContact: (((String) -> Unit) -> Unit)? = null
) {
    val creating = photoRow != null
    var name by rememberSaveable { mutableStateOf(member.name) }
    var role by rememberSaveable { mutableStateOf(member.role) }
    var stage by rememberSaveable { mutableStateOf(member.childStage) }
    var lifestyle by rememberLifestyle(member.lifestyle)
    var activity by rememberSaveable { mutableStateOf(member.activity) }
    var whatsappNumber by rememberSaveable { mutableStateOf(member.whatsappNumber.orEmpty()) }
    var instagramHandle by rememberSaveable { mutableStateOf(member.instagramHandle.orEmpty()) }
    val duplicate = creating && people.any { it.id != member.id && it.name.equals(name.trim(), ignoreCase = true) }
    PickerPanel(if (creating) "Add family member" else "${member.name}’s details", dismiss, footer = {
        FormActionRow(if (creating) "Save person" else "Save details", name.isNotBlank() && !duplicate, dismiss) {
            val updated = member.copy(name = name.trim(), role = role, childStage = stage,
                lifestyle = lifestyle.copy(course = lifestyle.course.trim()), activity = activity.trim(),
                whatsappNumber = whatsappNumber.trim().takeIf { role != Role.CHILD && it.isNotEmpty() },
                instagramHandle = instagramHandle.trim().removePrefix("@").takeIf { role != Role.CHILD && it.isNotEmpty() })
            if (save(updated)) dismiss()
        }
    }) {
        if (photoRow != null) {
            photoRow(name)
            Field("Name or nickname", name, { name = it.take(60) })
            if (duplicate) Caption("Someone already uses this name. Try a nickname.")
            SectionTitle("Profile type")
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in listOf(Role.CHILD, Role.ADULT)) {
                    PickerOption(option.label, role == option, {
                        if (role != option) {
                            role = option
                            stage = null
                            lifestyle = Lifestyle()
                        }
                    }, Modifier.weight(1f), if (option == Role.CHILD) Symbol.People else Symbol.Person)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        if (role == Role.CHILD) {
            val later = "Choose later"
            SettingMenu("Life stage", stage?.label ?: later, ChildStage.entries.map { it.label } + later) { choice ->
                val next = ChildStage.entries.firstOrNull { it.label == choice }
                if (stage != next) {
                    stage = next
                    lifestyle = if (next == ChildStage.SCHOOL) Lifestyle(roles = setOf(DailyRole.STUDENT)) else Lifestyle()
                }
            }
        }
        if (role != Role.CHILD || stage == ChildStage.SCHOOL || (stage == null && lifestyle.roles.isNotEmpty())) {
            LifestyleFields(lifestyle, heading = "What fills their day?",
                roles = if (role == Role.CHILD) listOf(DailyRole.STUDENT, DailyRole.TRAINING) else DailyRole.entries,
                schoolClasses = stage == ChildStage.SCHOOL
            ) { lifestyle = it }
        }
        if (role != Role.CHILD) {
            SectionTitle("Contact and sharing · optional")
            Caption("A phone number adds quick WhatsApp, call and message actions when their reminder is due. Optional.")
            Field("Phone number for quick contact", whatsappNumber, { whatsappNumber = it.take(32) },
                trailing = if (onChoosePhoneContact == null) null else ({
                    IconButton(onClick = { onChoosePhoneContact.invoke { whatsappNumber = it } }) {
                        Glyph(Symbol.People, description = "Choose a number from contacts", size = 20.dp)
                    }
                }), placeholder = "Country code + number, e.g. +91 98765 43210")
            Field("Instagram username", instagramHandle, { instagramHandle = it.take(60).removePrefix("@") },
                placeholder = "e.g. alex.smith")
        }
        val example = when (stage) {
            ChildStage.BABY -> "e.g. Play on the mat"
            ChildStage.PRESCHOOL -> "e.g. Music and movement"
            else -> "e.g. Piano practice or swimming"
        }
        Field("Favorite activity · optional", activity, { activity = it.take(60) }, placeholder = example)
        Caption("These details personalize the routine ideas on their Family page.")
    }
}
