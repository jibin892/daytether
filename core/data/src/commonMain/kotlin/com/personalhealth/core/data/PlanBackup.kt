package com.personalhealth.core.data

import com.personalhealth.core.model.Plan
import com.personalhealth.core.model.Role
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Portable, versioned snapshot of everything saved in the user's plan. */
object PlanBackupCodec {
    const val MAX_BACKUP_CHARACTERS = 16_000_000
    private const val FORMAT = "daytether-plan-backup"
    private const val FORMAT_VERSION = 1
    private val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(plan: Plan): String {
        val contents = codec.encodeToString(
            PlanBackup.serializer(),
            PlanBackup(format = FORMAT, formatVersion = FORMAT_VERSION, plan = plan)
        )
        require(contents.length <= MAX_BACKUP_CHARACTERS) { "This plan is too large to export as one backup file." }
        return contents
    }

    fun decode(contents: String): Plan {
        require(contents.isNotBlank() && contents.length <= MAX_BACKUP_CHARACTERS) { "Backup file is empty or too large." }
        val backup = codec.decodeFromString(PlanBackup.serializer(), contents)
        require(backup.format == FORMAT) { "This file is not a Daytether backup." }
        require(backup.formatVersion == FORMAT_VERSION) { "This backup was created by a newer version of Daytether." }
        val plan = backup.plan
        require(plan.version == 1) { "This backup needs a newer version of Daytether." }
        require(plan.people.isNotEmpty()) { "The backup has no profiles." }
        require(plan.people.count { it.role == Role.SELF } == 1) { "The backup must contain one owner profile." }
        require(plan.people.map { it.id }.distinct().size == plan.people.size && plan.people.all {
            it.id.isNotBlank() && it.id.length <= 160 && it.name.isNotBlank() && it.name.length <= 100 &&
                (it.photo?.length ?: 0) <= 131_072
        }) { "The backup has invalid profile data." }
        require(plan.routines.map { it.id }.distinct().size == plan.routines.size) {
            "The backup has an invalid routine list."
        }
        val people = plan.people.mapTo(hashSetOf()) { it.id }
        require(plan.routines.all { routine ->
            routine.id.isNotBlank() && routine.person in people && routine.owner in people &&
                routine.times.size <= 64 && routine.times.all { it in 0..1439 }
        }) { "The backup contains a routine with invalid people or times." }
        require(plan.records.all { it.key.isNotBlank() }) {
            "The backup has an invalid activity history."
        }
        return plan
    }

    @Serializable
    private data class PlanBackup(val format: String, val formatVersion: Int, val plan: Plan)
}
