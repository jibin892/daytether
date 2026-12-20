package com.personalhealth.core.health

import android.content.Context
import android.health.connect.*
import android.health.connect.datatypes.*
import android.os.OutcomeReceiver
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object HealthReader {
    fun history(ctx: Context, steps: Boolean, energy: Boolean, source: String? = null, since: LocalDate? = null, finish: (Map<String,Long>,Map<String,Double>,Boolean)->Unit) {
        val manager = ctx.getSystemService(HealthConnectManager::class.java) ?: run { finish(emptyMap(),emptyMap(),false); return }
        val end = LocalDate.now().atStartOfDay()
        val start = maxOf(end.minusDays(29).toLocalDate(), since ?: end.minusDays(29).toLocalDate()).atStartOfDay()
        if (start >= end) { finish(emptyMap(), emptyMap(), true); return }
        val range = LocalTimeRangeFilter.Builder().setStartTime(start).setEndTime(end).build()
        fun <T: Any> days(type: AggregationType<T>, done: (Map<String,T>,Boolean)->Unit) {
            val request = AggregateRecordsRequest.Builder<T>(range).addAggregationType(type).apply {
                if (source != null) addDataOriginsFilter(DataOrigin.Builder().setPackageName(source).build())
            }.build()
            try {
                manager.aggregateGroupByPeriod(request, java.time.Period.ofDays(1), ctx.mainExecutor,
                    object : OutcomeReceiver<List<AggregateRecordsGroupedByPeriodResponse<T>>, HealthConnectException> {
                        override fun onResult(result: List<AggregateRecordsGroupedByPeriodResponse<T>>) {
                            done(result.mapNotNull { row -> row.get(type)?.let { row.startTime.toLocalDate().toString() to it } }.toMap(),true)
                        }
                        override fun onError(error: HealthConnectException) = done(emptyMap(),false)
                    })
            } catch (_: Exception) { done(emptyMap(),false) }
        }
        fun calories(counts: Map<String,Long>, ok: Boolean) {
            if (energy) days(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) { values, success ->
                finish(counts, values.mapValues { it.value.inCalories / 1000 }, ok && success)
            } else finish(counts,emptyMap(),ok)
        }
        if (steps) days(StepsRecord.STEPS_COUNT_TOTAL, ::calories) else calories(emptyMap(),true)
    }

    fun read(ctx:Context,steps:Boolean,energy:Boolean,source:String?=null,finish:(Long?,Double?)->Unit) {
        val manager=ctx.getSystemService(HealthConnectManager::class.java)?:run{finish(null,null);return}
        val range=TimeInstantRangeFilter.Builder().setStartTime(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant())
            .setEndTime(Instant.now()).build()
        fun <T:Any> aggregate(type:AggregationType<T>, cb:(T?)->Unit) {
            val request=AggregateRecordsRequest.Builder<T>(range).addAggregationType(type).apply {
                if (source != null) addDataOriginsFilter(DataOrigin.Builder().setPackageName(source).build())
            }.build()
            try { manager.aggregate(request,ctx.mainExecutor,object:OutcomeReceiver<AggregateRecordsResponse<T>,HealthConnectException>{
                override fun onResult(result:AggregateRecordsResponse<T>){cb(result.get(type))}
                override fun onError(error:HealthConnectException){cb(null)}
            }) } catch(_:Exception){cb(null)}
        }
        fun readEnergy(count:Long?) {
            if(energy) aggregate(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL){finish(count,it?.inCalories?.div(1000))}
            else finish(count,null)
        }
        if(steps) aggregate(StepsRecord.STEPS_COUNT_TOTAL,::readEnergy) else readEnergy(null)
    }
}
