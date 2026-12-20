package com.personalhealth.core.health

import android.content.Context
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord
import android.health.connect.datatypes.Device
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.StepsRecord
import android.os.OutcomeReceiver
import com.personalhealth.core.model.WatchSource
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors

/** Health Connect identifies a writing app, and may optionally identify its contributing devices. */
@android.annotation.TargetApi(34)
fun discoverActivitySources(ctx: Context, steps: Boolean, energy: Boolean, done: (List<WatchSource>, String) -> Unit) {
    val manager = ctx.getSystemService(HealthConnectManager::class.java)
    if (manager == null) { done(emptyList(), "Health Connect is unavailable on this device."); return }
    val now = Instant.now()
    val range = TimeInstantRangeFilter.Builder().setStartTime(now.minus(7, ChronoUnit.DAYS)).setEndTime(now).build()
    val worker = Executors.newSingleThreadExecutor()
    val devices = mutableMapOf<String, MutableSet<String>>()
    var failed = false
    fun <T : Record> scan(type: Class<T>, token: Long?, complete: () -> Unit) {
        val request = ReadRecordsRequestUsingFilters.Builder(type).setTimeRangeFilter(range).setPageSize(1000).apply {
            if (token != null) setPageToken(token)
        }.build()
        try {
            manager.readRecords(request, worker, object : OutcomeReceiver<ReadRecordsResponse<T>, HealthConnectException> {
                override fun onResult(result: ReadRecordsResponse<T>) {
                    for (record in result.records) {
                        val meta = record.metadata
                        val pkg = meta.dataOrigin.packageName
                        // Built-in phone steps have used both legacy and per-device origins.
                        if (pkg == "android" || pkg.startsWith("com.android.healthconnect.phone.")) continue
                        val names = devices.getOrPut(pkg) { mutableSetOf() }
                        val device = meta.device
                        when (device?.type) {
                            Device.DEVICE_TYPE_WATCH, Device.DEVICE_TYPE_FITNESS_BAND -> {
                                names += listOfNotNull(device.manufacturer, device.model).filter { it.isNotBlank() }
                                    .joinToString(" ").ifBlank { "Wearable" }
                            }
                        }
                    }
                    if (result.nextPageToken == -1L) complete() else scan(type, result.nextPageToken, complete)
                }
                override fun onError(error: HealthConnectException) { failed = true; complete() }
            })
        } catch (_: Exception) { failed = true; complete() }
    }
    fun finish() {
        val sources = devices.map { (pkg, names) ->
            val label = runCatching {
                ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
            WatchSource(pkg, label, names.sorted().joinToString(", "))
        }.sortedBy { it.label }
        val message = when {
            failed -> "Some sources could not be read. Check access in Health Connect and refresh."
            sources.isEmpty() -> "No syncing app shared steps or active energy in the past 7 days. Sync your watch in its companion app and refresh."
            else -> "Choose the app that syncs the wearer’s activity."
        }
        worker.shutdown()
        ctx.mainExecutor.execute { done(sources, message) }
    }
    fun scanEnergy() {
        if (energy) scan(ActiveCaloriesBurnedRecord::class.java, null, ::finish) else finish()
    }
    if (steps) scan(StepsRecord::class.java, null, ::scanEnergy) else scanEnergy()
}
