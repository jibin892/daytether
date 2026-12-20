package com.personalhealth.core.data

import com.personalhealth.core.model.*
import kotlin.test.Test
import kotlin.test.assertEquals

class PlanBackupTest {
    @Test
    fun roundTripsTheCompleteSavedPlan() {
        val plan = Plan(
            people = listOf(
                Person(id = "me", name = "Me", role = Role.SELF),
                Person(id = "child", name = "Maya", role = Role.CHILD)
            ),
            routines = listOf(
                Routine(
                    id = "vitamin-c", title = "Vitamin C", kind = Kind.DOSE,
                    person = "child", owner = "me", start = "2026-12-01", times = listOf(600),
                    days = setOf(3), note = "After breakfast", priority = RoutinePriority.HIGH
                )
            ),
            records = listOf(
                Entry(
                    key = "vitamin-c@2026-12-01@600", routineId = "vitamin-c", person = "child",
                    title = "Vitamin C", kind = Kind.DOSE, outcome = Outcome.DONE, at = 1_796_100_000_000,
                    saved = 1_796_100_000_000, actor = "me", recorder = "me", detail = "After breakfast"
                )
            ),
            snoozes = mapOf("vitamin-c@2026-12-02@600" to 1_796_200_000_000),
            prefs = Prefs(appearance = Appearance.DARK, privateAlerts = true),
            activityHistory = mapOf("2026-12-01" to ActivityDay(steps = 2_000, energy = 110.0)),
            introSeen = true
        )

        assertEquals(plan, PlanBackupCodec.decode(PlanBackupCodec.encode(plan)))
    }
}
