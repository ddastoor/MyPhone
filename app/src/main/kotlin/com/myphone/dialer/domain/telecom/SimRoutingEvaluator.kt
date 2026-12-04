package com.myphone.dialer.domain.telecom

import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.telecom.SimAccountOption
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@Serializable
data class SimRoutingRule(
    val id: String = "",
    val label: String = "",
    val contactTag: String? = null,
    val dialPrefix: String? = null,
    val workHoursOnly: Boolean = false,
    val simSlotIndex: Int = 0,
    val accountId: String = "",
    val enabled: Boolean = true,
)

/**
 * Pure offline rule evaluator for automatic dual-SIM selection by contact tag, dial prefix,
 * and optional work-hours schedule (Monday–Friday, 09:00–17:59).
 */
object SimRoutingEvaluator {

    fun isWorkHours(
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val dow = zdt.dayOfWeek
        val isWeekday = dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY
        return isWeekday && zdt.hour in 9..17
    }

    fun findMatchingRule(
        rawNumber: String,
        contactTags: Set<String>,
        rules: List<SimRoutingRule>,
        defaultCountryIso: String = "US",
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): SimRoutingRule? {
        if (rules.isEmpty()) return null
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        val lookupKey = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)

        for (rule in rules) {
            if (!rule.enabled) continue
            if (rule.workHoursOnly && !isWorkHours(nowMillis, zoneId)) continue

            val requiredTag = rule.contactTag?.trim()?.takeIf { it.isNotEmpty() }
            if (requiredTag != null && contactTags.none { it.equals(requiredTag, ignoreCase = true) }) {
                continue
            }

            val requiredPrefix = rule.dialPrefix?.trim()?.takeIf { it.isNotEmpty() }
            if (requiredPrefix != null) {
                val cleanPrefix = PhoneNumberNormalizer.sanitizeIncomingHandle(requiredPrefix)
                    .ifEmpty { requiredPrefix }
                val matchesPrefix = sanitized.startsWith(cleanPrefix) ||
                    lookupKey.startsWith(cleanPrefix) ||
                    rawNumber.trim().lowercase(Locale.ROOT).startsWith(requiredPrefix.lowercase(Locale.ROOT))
                if (!matchesPrefix) continue
            }

            if (requiredTag == null && requiredPrefix == null && !rule.workHoursOnly) {
                continue
            }
            return rule
        }
        return null
    }

    fun selectTargetSim(
        rawNumber: String,
        contactTags: Set<String>,
        rules: List<SimRoutingRule>,
        availableSims: List<SimAccountOption>,
        defaultCountryIso: String = "US",
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): SimAccountOption? {
        if (availableSims.isEmpty()) return null
        val rule = findMatchingRule(
            rawNumber = rawNumber,
            contactTags = contactTags,
            rules = rules,
            defaultCountryIso = defaultCountryIso,
            nowMillis = nowMillis,
            zoneId = zoneId,
        ) ?: return null

        val byAccountId = rule.accountId.trim().takeIf { it.isNotEmpty() }?.let { accId ->
            availableSims.firstOrNull { it.accountId == accId }
        }
        return byAccountId ?: availableSims.firstOrNull { it.index == rule.simSlotIndex }
    }
}
