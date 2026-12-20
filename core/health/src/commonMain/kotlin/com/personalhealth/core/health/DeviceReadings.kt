package com.personalhealth.core.health

import com.personalhealth.core.model.Readings
import com.personalhealth.core.model.ActivityDay
import kotlinx.serialization.json.Json

fun parseReadings(raw: String): Readings = runCatching { Json.decodeFromString<Readings>(raw) }.getOrDefault(Readings())


fun mergeActivityDays(saved: Map<String, ActivityDay>, incoming: Map<String, ActivityDay>): Map<String, ActivityDay> {
    val merged = saved.toMutableMap()
    for ((date, day) in incoming) {
        val steps = day.steps?.takeIf { it >= 0 }
        val energy = day.energy?.takeIf { it.isFinite() && it >= 0 }
        if (steps == null && energy == null) continue
        val previous = saved[date]
        merged[date] = ActivityDay(steps ?: previous?.steps, energy ?: previous?.energy)
    }
    return merged
}

fun parseActivityHistory(json: String): Map<String,ActivityDay> =
    runCatching { Json.decodeFromString<Map<String,ActivityDay>>(json) }.getOrDefault(emptyMap())
