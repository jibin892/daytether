package com.personalhealth

import com.personalhealth.core.model.*
import kotlinx.serialization.json.Json
import kotlin.test.*

class WatchActivityTest {
    private val day = "2026-11-26"
    private val base = Plan(people = listOf(Person("one", "Robin", Role.SELF), Person("two", "Kim", Role.ADULT)))
    private val source = WatchSource("example.wear", "Watch sync", "Watch")

    @Test fun linksHaveExclusiveSourcesAndWearersAndSurviveReload() {
        val linked = base.linkWatch(source, "one", day)
        assertEquals(linked, linked.linkWatch(source, "two", day))
        assertEquals(linked, linked.linkWatch(source.copy(packageName="other"), "one", day))
        assertEquals(base, base.linkWatch(source, "absent", day))
        val id = linked.watchLinks.single().id
        val recorded = linked.withWatchDays(id, mapOf(day to ActivityDay(555, 7.0)), day)
        val restored = Json.decodeFromString<Plan>(Json.encodeToString(recorded))
        assertEquals(recorded, restored)
        assertTrue(restored.activityHistory.isEmpty())
        assertNull(restored.memberActivity["two"])
        assertTrue(Json.decodeFromString<Plan>("{}").watchLinks.isEmpty())
    }

    @Test fun transferPreservesPreviousWearerAndRejectsLateOrPreLinkReadings() {
        val linked = base.linkWatch(source, "one", day)
        val first = linked.watchLinks.single()
        val recorded = linked.withWatchDays(first.id, mapOf(day to ActivityDay(300, 4.0)), day)
        val moved = recorded.disconnectWatch(first, day).linkWatch(source, "two", day)
        val next = moved.watchLinks.last()
        assertEquals("2026-11-27", next.firstDay)
        assertEquals(moved, moved.withWatchDays(first.id, mapOf(day to ActivityDay(800)), day))
        val saved = moved.withWatchDays(next.id, mapOf(day to ActivityDay(900), next.firstDay to ActivityDay(42)), next.firstDay)
        assertEquals(mapOf(day to ActivityDay(300, 4.0)), saved.memberActivity["one"])
        assertEquals(mapOf(next.firstDay to ActivityDay(42)), saved.memberActivity["two"])
    }
}
