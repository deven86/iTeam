package com.jondhale.iteam

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Fitness on Android through Health Connect (20 Dec 2026) — Android's own health store, which Google Fit, Samsung
 * Health, Fitbit and watch apps write to. In place of the iPhone's Apple Health. iTeam reads steps, weight and workouts
 * (with the person's permission, on this phone only) and can save the person's own gym sessions as workouts.
 * Nothing goes to iTeam's server.
 */
object HealthLink {
    val perms = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(ExerciseSessionRecord::class))

    /** "ready", "update" (Health Connect needs installing / updating) or "none" (not on this phone). */
    fun state(ctx: Context): String = when (HealthConnectClient.getSdkStatus(ctx)) {
        HealthConnectClient.SDK_AVAILABLE -> "ready"
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> "update"
        else -> "none"
    }

    fun granted(ctx: Context): Set<String> = runCatching {
        runBlocking { HealthConnectClient.getOrCreate(ctx).permissionController.getGrantedPermissions() }
    }.getOrDefault(emptySet())

    data class Summary(val stepsToday: Long, val steps7: Long, val weightKg: Double?, val weightAt: Long?, val workouts: List<Triple<Long, String, Long>>)

    /** Steps today and in the last 7 days, the newest weight, and the last 14 days' workouts (time, name, minutes). */
    fun summary(ctx: Context): Summary = runBlocking {
        val c = HealthConnectClient.getOrCreate(ctx)
        val have = c.permissionController.getGrantedPermissions()
        val now = Instant.now()
        val today = now.atZone(ZoneId.systemDefault()).truncatedTo(ChronoUnit.DAYS).toInstant()
        fun steps(from: Instant): Long = if (HealthPermission.getReadPermission(StepsRecord::class) !in have) 0L else runCatching {
            runBlocking { c.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(from, now)))[StepsRecord.COUNT_TOTAL] ?: 0L }
        }.getOrDefault(0L)
        val w = if (HealthPermission.getReadPermission(WeightRecord::class) !in have) null else runCatching {
            c.readRecords(ReadRecordsRequest(WeightRecord::class, TimeRangeFilter.between(now.minus(180, ChronoUnit.DAYS), now), ascendingOrder = false, pageSize = 1)).records.firstOrNull()
        }.getOrNull()
        val ex = if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) !in have) emptyList() else runCatching {
            c.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.between(now.minus(14, ChronoUnit.DAYS), now), ascendingOrder = false, pageSize = 20)).records
        }.getOrDefault(emptyList())
        Summary(steps(today), steps(today.minus(6, ChronoUnit.DAYS)), w?.weight?.inKilograms, w?.time?.toEpochMilli(),
            ex.map { Triple(it.startTime.toEpochMilli(), it.title ?: "Workout", Duration_min(it.startTime, it.endTime)) })
    }

    private fun Duration_min(a: Instant, b: Instant) = java.time.Duration.between(a, b).toMinutes()

    /** Saves one of my own gym sessions as a strength workout (needs the write permission). */
    fun saveWorkout(ctx: Context, at: Long, minutes: Int, title: String) {
        val end = Instant.ofEpochMilli(at); val start = end.minus(minutes.toLong(), ChronoUnit.MINUTES)
        runBlocking {
            HealthConnectClient.getOrCreate(ctx).insertRecords(listOf(ExerciseSessionRecord(
                startTime = start, startZoneOffset = null, endTime = end, endZoneOffset = null,
                metadata = Metadata.manualEntry(), exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
                title = title.ifBlank { "Gym (iTeam)" })))
        }
    }
}
