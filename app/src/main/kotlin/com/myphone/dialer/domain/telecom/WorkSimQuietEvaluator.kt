package com.myphone.dialer.domain.telecom

import com.myphone.dialer.data.AppSettings
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * Evaluates whether an incoming call on the configured Work SIM should be silenced
 * due to Work SIM Quiet schedule (after hours / weekends) or manual Quick Settings tile.
 * Always lets Emergency, VIP, and Delivery Pass callers ring through normally.
 */
object WorkSimQuietEvaluator {

    fun isScheduleWindowActive(
        startMinute: Int,
        endMinute: Int,
        weekendsEnabled: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        if (weekendsEnabled && (zdt.dayOfWeek == DayOfWeek.SATURDAY || zdt.dayOfWeek == DayOfWeek.SUNDAY)) {
            return true
        }
        val currentMinute = zdt.hour * 60 + zdt.minute
        val normStart = ((startMinute % 1440) + 1440) % 1440
        val normEnd = ((endMinute % 1440) + 1440) % 1440
        return if (normStart == normEnd) {
            true
        } else if (normStart < normEnd) {
            currentMinute in normStart until normEnd
        } else {
            // Overnight window (e.g. 19:00 -> 09:00)
            currentMinute >= normStart || currentMinute < normEnd
        }
    }

    fun isWorkSimQuietActive(
        settings: AppSettings,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (settings.workSimAccountId.isBlank() && settings.workSimLabel.isBlank()) return false
        if (settings.workSimQuietManualEnabled) return true
        if (!settings.workSimQuietScheduleEnabled) return false
        return isScheduleWindowActive(
            startMinute = settings.workSimQuietStartMinute,
            endMinute = settings.workSimQuietEndMinute,
            weekendsEnabled = settings.workSimQuietWeekends,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )
    }

    fun matchesWorkSim(
        settings: AppSettings,
        incomingAccountId: String?,
        incomingSimLabel: String?,
    ): Boolean {
        val configuredId = settings.workSimAccountId.trim()
        val configuredLabel = settings.workSimLabel.trim()
        if (configuredId.isEmpty() && configuredLabel.isEmpty()) return false
        if (configuredId.isNotEmpty() && !incomingAccountId.isNullOrBlank()) {
            if (configuredId.equals(incomingAccountId.trim(), ignoreCase = true)) return true
        }
        if (configuredLabel.isNotEmpty() && !incomingSimLabel.isNullOrBlank()) {
            if (configuredLabel.equals(incomingSimLabel.trim(), ignoreCase = true)) return true
        }
        return false
    }

    fun shouldSilenceIncomingCall(
        settings: AppSettings,
        incomingAccountId: String?,
        incomingSimLabel: String?,
        isEmergencyNumber: Boolean,
        isVipContact: Boolean,
        deliveryPassActive: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (isEmergencyNumber || isVipContact || deliveryPassActive) return false
        if (!isWorkSimQuietActive(settings, nowMillis, zoneId)) return false
        return matchesWorkSim(settings, incomingAccountId, incomingSimLabel)
    }

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val norm = ((minuteOfDay % 1440) + 1440) % 1440
        val hour24 = norm / 60
        val min = norm % 60
        val amPm = if (hour24 < 12) "AM" else "PM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return if (min == 0) "$hour12 $amPm" else String.format(java.util.Locale.US, "%d:%02d %s", hour12, min, amPm)
    }
}
