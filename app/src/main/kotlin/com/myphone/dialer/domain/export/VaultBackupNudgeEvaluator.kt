package com.myphone.dialer.domain.export

import kotlin.math.max

data class VaultBackupNudgeStatus(
    val shouldNudge: Boolean,
    val statusLabel: String,
    val daysSinceLastBackup: Int?,
)

/**
 * Pure offline evaluator for the Monthly Vault Backup Reminder Nudge.
 * - Never nags when a backup was taken within the last 30 days.
 * - Never nags when the user dismissed the nudge within the last 30 days.
 * - Surfaces a helpful reminder when 30+ days have elapsed since the last backup
 *   (or when no backup has ever been created yet and the user has local data worth protecting).
 */
object VaultBackupNudgeEvaluator {

    const val NUDGE_INTERVAL_DAYS = 30
    const val DAY_MILLIS = 24L * 60L * 60L * 1_000L
    const val NUDGE_INTERVAL_MILLIS = NUDGE_INTERVAL_DAYS * DAY_MILLIS

    fun evaluate(
        lastBackupAtMillis: Long,
        nudgeDismissedAtMillis: Long,
        hasLocalDataToProtect: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
    ): VaultBackupNudgeStatus {
        val recentlyDismissed = nudgeDismissedAtMillis > 0L &&
            (nowMillis - nudgeDismissedAtMillis) < NUDGE_INTERVAL_MILLIS

        if (lastBackupAtMillis <= 0L) {
            return VaultBackupNudgeStatus(
                shouldNudge = hasLocalDataToProtect && !recentlyDismissed,
                statusLabel = "No Vault backup yet",
                daysSinceLastBackup = null,
            )
        }

        val elapsedMillis = max(0L, nowMillis - lastBackupAtMillis)
        val days = (elapsedMillis / DAY_MILLIS).toInt()
        val label = when (days) {
            0 -> "Last backup: Today"
            1 -> "Last backup: Yesterday"
            else -> "Last backup: $days days ago"
        }

        return VaultBackupNudgeStatus(
            shouldNudge = days >= NUDGE_INTERVAL_DAYS && !recentlyDismissed,
            statusLabel = label,
            daysSinceLastBackup = days,
        )
    }
}
