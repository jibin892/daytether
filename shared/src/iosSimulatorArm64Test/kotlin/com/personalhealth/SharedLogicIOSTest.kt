@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
package com.personalhealth

import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import com.personalhealth.core.model.*
import kotlin.test.*

class SharedLogicIOSTest {
    @Test fun english() = journey(AppLanguage.ENGLISH)
    @Test fun malayalam() = journey(AppLanguage.MALAYALAM)
    @Test fun arabic() = journey(AppLanguage.ARABIC)
    @Test fun hindi() = journey(AppLanguage.HINDI)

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
            else onAllNodesWithText(text).onFirst()
            node.assertExists().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            waitForIdle()
        }
        setContent { App(session) }
        hit("Get started")
        hit("Water")
        hit("Continue · 1 selected")
        hit("Back")
        hit("Continue · 1 selected")
        hit("Create my reminders")
        assertEquals(Kind.WATER, session.plan.routines.single().kind)
        assertEquals(language, AppSession(device).plan.prefs.language)
        hit("Plan")
        hit("Family")
        hit("Me")
        hit("Manage data")
        onNodeWithText(label("Import backup")).assertExists()
        hit("Reminder settings")
        runOnIdle { assertTrue(session.back()) }
        hit("Today")
        hit("Add a routine")
        onNodeWithText(label("What would you like to remember?")).assertExists()
        hit("Cancel")
        hit("At set times")
        onNodeWithText(label("Add another time")).assertExists()
        hit("Cancel")
        hit("During work")
        onNodeWithText(label("Interval")).assertExists()
    }
}
