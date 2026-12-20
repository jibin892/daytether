package com.personalhealth.feature.family

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.personalhealth.core.model.*
import com.personalhealth.core.ui.*

@Composable fun MemberRoutineIdeas(
    plan: Plan, person: Person, shareIdea: (RoutineStarter, ShareDestination) -> Unit,
    shareAll: (ShareDestination) -> Unit, save: (Person) -> Boolean, start: (RoutineStarter) -> Unit,
    onChoosePhoneContact: (((String) -> Unit) -> Unit)? = null
) = key(person.id) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    val details = remember(person) { person.dailyDetails() }
    val ideas = remember(plan.routines, person) { plan.remainingIdeasFor(person) }
    val ideaRow: @Composable (RoutineStarter) -> Unit = { idea ->
        MemberShareRow(idea.title, { destination -> shareIdea(idea, destination) }, person.instagramHandle != null) {
            MenuRow(idea.kind.symbol(), idea.title) { more = false; start(idea) }
        }
    }
    Panel {
        RoutineListRow(Symbol.Person, if (details.isEmpty()) "Add daily details" else "Edit daily details",
            details.ifEmpty { "Personalize routine ideas for ${person.name}." }, { editing = true })
        if (ideas.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle("Routine ideas for ${person.name}")
            ideas.take(3).forEach { ideaRow(it) }
            Actions {
                ShareShortcut("${person.name}’s ideas", person.instagramHandle != null,
                    onShare = shareAll, label = "Share all ideas")
                if (ideas.size > 3) TextButton(onClick = { more = true }) { Text("See all ${ideas.size} ideas") }
            }
        }
    }
    if (editing) MemberDetailsSheet(person, plan.people, { editing = false }, save,
        onChoosePhoneContact = onChoosePhoneContact)
    if (more) PickerPanel("Routine ideas for ${person.name}", { more = false }) {
        ideas.forEach { ideaRow(it) }
    }
}
