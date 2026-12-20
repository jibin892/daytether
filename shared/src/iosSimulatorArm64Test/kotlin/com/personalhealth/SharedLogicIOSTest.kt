@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package com.personalhealth

import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import com.personalhealth.core.model.*
import com.personalhealth.core.domain.nowMs
import com.personalhealth.core.domain.today
import kotlin.test.*

class SharedLogicIOSTest {
    @Test fun english() = journey(AppLanguage.ENGLISH)
    @Test fun malayalam() = journey(AppLanguage.MALAYALAM)
    @Test fun arabic() = journey(AppLanguage.ARABIC)
    @Test fun hindi() = journey(AppLanguage.HINDI)

    @Test fun weeklySummaryAndAgendaFollowMember() = runSkikoComposeUiTest(size = Size(390f, 844f)) {
        val session = AppSession(PreviewDevice())
        val now = nowMs()
        val owner = Person("self", "Ari", Role.SELF)
        val family = Person("family", "Sam", Role.ADULT)
        val first = Routine("a", "Morning glass", Kind.WATER, owner.id, owner.id, today(now), listOf(480))
        val second = first.copy(id = "b", title = "Afternoon glass", person = family.id, times = listOf(840))
        val logged = Entry("log", first.id, owner.id, first.title, first.kind, Outcome.DONE, now, now,
            owner.id, owner.id, amount = 250.0, unit = "mL")
        assertTrue(session.update(Plan(people = listOf(owner, family), routines = listOf(first, second),
            records = listOf(logged), introSeen = true)))
        setContent { App(session) }
        fun tap(text: String) {
            onAllNodesWithText(text).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitForIdle()
        }
        tap("Plan")
        tap("View week")
        onNodeWithText("250 mL water logged").assertExists()
        tap("Progress for")
        tap(family.name)
        onNodeWithText(first.title).assertDoesNotExist()
        onNodeWithText(second.title).assertExists()
        onNodeWithText("250 mL water logged").assertDoesNotExist()
        tap("Progress for")
        tap("Everyone")
        onNodeWithText(first.title).assertExists()
        onNodeWithText("250 mL water logged").assertExists()
    }

    private fun journey(language: AppLanguage) = runSkikoComposeUiTest(
        size = Size(390f, 844f), density = Density(1f, if (language == AppLanguage.MALAYALAM) 1.5f else 1f)
    ) {
        val device = PreviewDevice().apply { alertsAllowed = true }
        val session = AppSession(device)
        assertTrue(session.update(Plan(prefs = Prefs(language = language))))
        fun label(key: String) = localizedCopy(key, language)
        fun hit(key: String) {
            val text = label(key)
            val node = if (key in listOf("Plan", "Family", "Me", "Today"))
                onNode(hasText(text) and SemanticsMatcher.expectValue(
                    androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab
                ))
            else onAllNodes(hasText(text) and hasClickAction() and !hasSetTextAction()).onFirst()
            node.assertExists().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitForIdle()
        }
        setContent { App(session) }
        hit("Get started")
        hit("More reminder types")
        hit("Show fewer options")
        hit("Water")
        hit("Continue · 1 selected")
        hit("Back")
        hit("Continue · 1 selected")
        hit("Create my reminders")
        assertEquals(Kind.WATER, session.plan.routines.single().kind)
        assertEquals(language, AppSession(device).plan.prefs.language)
        hit("Plan")
        hit("View week")
        onNodeWithText(label("Completed this week")).assertExists()
        hit("Progress for")
        hit("Everyone")
        runOnIdle { assertTrue(session.back()) }
        hit("Family")
        hit("Me")
        hit("Manage data")
        onNodeWithText(label("Import backup")).assertExists()
        hit("Reminder settings")
        hit("Ringing reminders")
        onNodeWithText(label("Device checks")).assertExists()
        hit("Quiet hours")
        hit("Mute flexible routines")
        hit("Hide task names in notifications")
        hit("Save preferences")
        assertTrue(session.plan.prefs.privateAlerts)
        assertFalse(session.plan.prefs.quiet)
        hit("Reminder settings")
        runOnIdle { assertTrue(session.back()) }
        hit("Today")
        hit("Add a routine")
        onNodeWithText(label("What would you like to remember?")).assertExists()
        hit("Choose a type")
        onNode(hasSetTextAction() and hasText(label("Search routine types"))).performTextInput(label("Meals"))
        waitForIdle()
        hit("Meals")
        hit("Continue")
        hit("Use a custom meal instead")
        onNodeWithText(label("Routine name")).assertExists()
        hit("Choose breakfast, lunch or dinner")
        hit("Continue")
        hit("Breakfast")
        hit("Dinner")
        hit("Create meal reminders")
        assertEquals(listOf(label("Breakfast"), label("Dinner")), session.plan.routines.takeLast(2).map { it.title })
        hit("At set times")
        onNodeWithText(label("Add another time")).assertExists()
        hit("Cancel")
        hit("During work")
        onNodeWithText(label("Interval")).assertExists()
        hit("Cancel")
        hit("Family")
        hit("Add member")
        hit("Cancel")
        hit("Me")
        hit("Appearance")
        hit("Dark")
        assertEquals(Appearance.DARK, session.plan.prefs.appearance)
        hit("Appearance")
        hit("Light")
        assertEquals(Appearance.LIGHT, session.plan.prefs.appearance)
        hit("Today")
    }
}
