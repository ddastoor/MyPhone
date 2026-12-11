package com.myphone.dialer.domain.telecom

import com.myphone.dialer.data.AppSettings
import java.time.ZoneId

/**
 * Opt-in "Quiet hours for Work contacts": during the Work quiet hours (the same times as Work SIM
 * quiet hours), anyone tagged Work rings silently on any SIM and, if unanswered, gets
 * [AUTO_REPLY_MESSAGE]. A second call within [REPEAT_WINDOW_MILLIS] rings normally (urgent).
 * VIPs, emergency numbers and Delivery Pass always ring.
 */
object WorkContactQuiet {

    const val WORK_TAG = "Work"
    const val REPEAT_WINDOW_MILLIS = 5 * 60_000L
    const val AUTO_REPLY_MESSAGE = "Off work right now. I'll call you back tomorrow."

    fun isWorkContact(tags: Collection<String>): Boolean = tags.any { it.trim().equals(WORK_TAG, ignoreCase = true) }

    fun isQuietTime(settings: AppSettings, nowMillis: Long = System.currentTimeMillis(), zoneId: ZoneId = ZoneId.systemDefault()): Boolean =
        WorkSimQuietEvaluator.isScheduleWindowActive(
            startMinute = settings.workSimQuietStartMinute,
            endMinute = settings.workSimQuietEndMinute,
            weekendsEnabled = settings.workSimQuietWeekends,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )

    fun shouldSilence(
        settings: AppSettings,
        callerTags: Collection<String>,
        isVipContact: Boolean,
        isEmergencyNumber: Boolean,
        deliveryPassActive: Boolean,
        calledWithinRepeatWindow: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean =
        settings.workContactsQuietEnabled &&
            isWorkContact(callerTags) &&
            !isVipContact &&
            !isEmergencyNumber &&
            !deliveryPassActive &&
            !calledWithinRepeatWindow &&
            isQuietTime(settings, nowMillis, zoneId)
}
