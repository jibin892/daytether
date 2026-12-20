package com.personalhealth

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.*
import androidx.test.platform.app.InstrumentationRegistry
import com.personalhealth.core.model.*
import org.junit.Assert.*
import org.junit.Test

/** The test owns an in-memory session. No notifications or messages leave the device. */
class LanguageJourneyTest {
    private val driver = InstrumentationRegistry.getInstrumentation()

    private fun findRoot(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findRoot(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> =
        listOf(node) + node.children.flatMap(::nodes)

    @Test fun firstRunAndNavigation() {
        val context = driver.targetContext
        org.junit.Assume.assumeTrue("Run with -PisolatedUiTests=true", context.packageName.endsWith(".uitest"))
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 29)
        val activity = driver.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            for (language in AppLanguage.entries) {
                val device = PreviewDevice().apply { alertsAllowed = true }
                val session = AppSession(device)
                driver.runOnMainSync {
                    activity.setContent {
                        androidx.compose.runtime.key(language) { App(session, androidRoutineOptions = true) }
                    }
                }
                fun hit(key: String, click: Boolean = true, tab: Boolean = false, translated: Boolean = true) {
                    val expected = if (translated) localizedCopy(key, language) else key
                    val deadline = SystemClock.elapsedRealtime() + 6000
                    var found = false
                    var labels = emptyList<String>()
                    while (!found && SystemClock.elapsedRealtime() < deadline) {
                        SystemClock.sleep(90)
                        driver.runOnMainSync {
                            val all = android.view.inspector.WindowInspector.getGlobalWindowViews()
                                .asReversed().mapNotNull(::findRoot).flatMap { nodes(it.semanticsOwner.rootSemanticsNode) }
                            labels = all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
                            val match = all.firstOrNull { node ->
                                (!tab || node.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.Tab) &&
                                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == expected } == true &&
                                    (!click || node.config.getOrNull(SemanticsActions.OnClick) != null)
                            }
                            if (match != null) found = !click || match.config[SemanticsActions.OnClick].action?.invoke() == true
                        }
                    }
                    assertTrue("$language missing $key in $labels", found)
                }
                if (language != AppLanguage.ENGLISH) {
                    hit("Language", translated = false)
                    hit(language.nativeName, translated = false)
                }
                hit("Get started")
                hit("More reminder types")
                hit("Show fewer options")
                hit("Water")
                hit("Continue · 1 selected")
                hit("Back")
                hit("Continue · 1 selected")
                hit("Create my reminders")
                hit("Plan", tab = true)
                hit("View week")
                hit("Completed this week", click = false)
                hit("Progress for")
                hit("Everyone")
                driver.runOnMainSync { assertTrue(session.back()) }
                hit("Family", tab = true)
                hit("Me", tab = true)
                hit("Manage data")
                hit("Import backup", click = false)
                hit("Reminder settings")
                hit("Reminders", click = false)
                hit("Ringing reminders")
                hit("Device checks", click = false)
                hit("Quiet hours")
                hit("Mute flexible routines")
                hit("Hide task names in notifications")
                hit("Save preferences")
                hit("Today", tab = true)
                hit("Add a routine")
                hit("What would you like to remember?", click = false)
                hit("Choose a type")
                hit("Meals")
                hit("Continue")
                hit("Use a custom meal instead")
                hit("Routine name", click = false)
                hit("Choose breakfast, lunch or dinner")
                hit("Continue")
                hit("Breakfast")
                hit("Dinner")
                hit("Create meal reminders")
                hit("Your schedule", click = false)
                hit("At set times")
                hit("Add another time", click = false)
                hit("Cancel")
                hit("During work")
                hit("Interval", click = false)
                hit("Cancel")
                hit("Family", tab = true)
                hit("Add member")
                hit("Cancel")
                hit("Me", tab = true)
                hit("Appearance")
                hit("Dark")
                hit("Appearance")
                hit("Light")
                hit("Today", tab = true)
                assertTrue(device.value?.isNotEmpty() == true)
            }
        } finally {
            driver.runOnMainSync { activity.finish() }
        }
    }
}
