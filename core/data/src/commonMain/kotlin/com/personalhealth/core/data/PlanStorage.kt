package com.personalhealth.core.data

import com.personalhealth.core.model.Plan
import kotlinx.serialization.json.Json

interface LocalStorage {
    fun load(): String?
    fun save(value: String)
}
class PlanStorage(private val local: LocalStorage) {
    private val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun read(): Plan = local.load()?.let { value ->
        codec.decodeFromString<Plan>(value).also { require(it.version == 1) { "This plan needs a newer app version." } }
    } ?: Plan()
    fun write(plan: Plan) = local.save(codec.encodeToString(plan))
}
