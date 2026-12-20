package com.personalhealth.core.model

import kotlinx.serialization.Serializable

@Serializable
data class WatchLink(
    val id: String,
    val source: String,
    val label: String,
    val person: String,
    val firstDay: String,
    val disconnectedDay: String? = null
)

data class WatchSource(val packageName: String, val label: String, val reportedDevices: String)
