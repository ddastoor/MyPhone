package com.myphone.dialer.domain.export

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.myphone.dialer.data.MyPhoneVaultPayload
import com.myphone.dialer.data.VaultAppSettingsDto
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

enum class VaultBackupCategory(
    val title: String,
    val description: String,
) {
    BLOCKING_AND_SPAM(
        title = "Blocked rules & spam list",
        description = "Exact & wildcard (* / ?) rules, spam reports, and verified safe callers",
    ),
    CONTACTS_AND_ORGANIZATION(
        title = "Contacts, VIP, tags & SIMs",
        description = "VIP & contact tags, speed dials (2–9), preferred SIMs, ringtones/vibrations, cadences & local contacts",
    ),
    CALL_MEMORY_AND_REMINDERS(
        title = "Call notes, reminders & talking points",
        description = "Pinned call notes, starred calls, talking points checklists & callback reminders",
    ),
    PRODUCTIVITY_AND_PAYMENTS(
        title = "Payments, UPI, snippets & IVR",
        description = "Vendor payment ledger, contact UPI IDs, quick snippets & saved IVR shortcuts",
    ),
    APP_SETTINGS(
        title = "App preferences & schedules",
        description = "Theme, spam mode, schedules, SIM routing, My Card, quick replies, Daily Digest & Safe Exit",
    ),
}

data class VaultDeviceCapabilities(
    val hasDeviceLockOrBiometric: Boolean = true,
    val hasCameraFlash: Boolean = true,
    val hasDualSim: Boolean = true,
    val hasVipSupport: Boolean = true,
    val sdkInt: Int = Build.VERSION.SDK_INT,
) {
    companion object {
        fun detect(context: Context): VaultDeviceCapabilities {
            val hasLock = runCatchingLogged {
                val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                km?.isDeviceSecure == true
            }.getOrDefault(false)

            val hasFlash = runCatchingLogged {
                context.packageManager?.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH) == true
            }.getOrDefault(false)

            val hasDualSim = try {
                val hasPhonePerm = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_PHONE_STATE,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasPhonePerm) {
                    val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                    (sm?.activeSubscriptionInfoCount ?: 0) >= 2
                } else {
                    false
                }
            } catch (_: SecurityException) {
                false
            } catch (_: Throwable) {
                false
            }

            return VaultDeviceCapabilities(
                hasDeviceLockOrBiometric = hasLock,
                hasCameraFlash = hasFlash,
                hasDualSim = hasDualSim,
                hasVipSupport = true,
                sdkInt = Build.VERSION.SDK_INT,
            )
        }
    }
}

data class VaultInventorySnapshot(
    val countsByCategory: Map<VaultBackupCategory, Int>,
    val unavailableCategories: Set<VaultBackupCategory> = emptySet(),
) {
    val totalDataItems: Int
        get() = VaultBackupCategory.entries
            .filter { it != VaultBackupCategory.APP_SETTINGS }
            .sumOf { countsByCategory[it] ?: 0 }

    fun countFor(category: VaultBackupCategory): Int = countsByCategory[category] ?: 0

    fun isAvailable(category: VaultBackupCategory): Boolean = category !in unavailableCategories
}

data class VaultBackupPreview(
    val version: Int,
    val exportedAtMillis: Long,
    val wasEncrypted: Boolean,
    val payload: MyPhoneVaultPayload,
    val countsByCategory: Map<VaultBackupCategory, Int>,
    val availableCategories: Set<VaultBackupCategory>,
    val totalRecords: Int,
    val capabilityHints: List<String> = emptyList(),
)

object VaultBackupCapabilityAdapter {

    fun adaptSettingsForDevice(
        settings: VaultAppSettingsDto,
        capabilities: VaultDeviceCapabilities,
    ): Pair<VaultAppSettingsDto, List<String>> {
        var adapted = settings
        val notes = mutableListOf<String>()

        val anyBiometricLockEnabled = settings.biometricLockPaymentLedger ||
            settings.biometricLockVoiceMemos ||
            settings.biometricLockCallInsights ||
            settings.biometricLockVaultBackup
        if (!capabilities.hasDeviceLockOrBiometric && anyBiometricLockEnabled) {
            adapted = adapted.copy(
                biometricLockPaymentLedger = false,
                biometricLockVoiceMemos = false,
                biometricLockCallInsights = false,
                biometricLockVaultBackup = false,
            )
            notes.add("Device PIN/biometric lock is not enabled on this phone — hub biometric locks were left off to prevent lockout.")
        }

        if (!capabilities.hasCameraFlash && !settings.flashOnRingMode.equals("OFF", ignoreCase = true)) {
            adapted = adapted.copy(flashOnRingMode = "OFF")
            notes.add("No camera flash detected on this device — flash-on-ring was set to Off.")
        }

        if (!capabilities.hasVipSupport && !settings.vipUrgentRingMode.equals("OFF", ignoreCase = true)) {
            adapted = adapted.copy(vipUrgentRingMode = "OFF")
            notes.add("VIP priority escalation is unavailable on this device — VIP ring escalation was set to Off.")
        }

        if (!capabilities.hasDualSim && (settings.simRoutingRules.isNotEmpty() || settings.workSimQuietManualEnabled || settings.workSimQuietScheduleEnabled)) {
            notes.add("Single-SIM device detected — dual-SIM routing rules were restored safely as fallback.")
        }

        return adapted to notes
    }

    fun collectPreviewHints(
        payload: MyPhoneVaultPayload,
        capabilities: VaultDeviceCapabilities,
    ): List<String> {
        val (_, settingsHints) = adaptSettingsForDevice(payload.settings, capabilities)
        val all = settingsHints.toMutableList()
        if (!capabilities.hasDualSim && payload.preferredSims.isNotEmpty()) {
            all.add("Single-SIM device detected — ${payload.preferredSims.size} preferred SIM mapping(s) will fall back to your active SIM.")
        }
        return all.distinct()
    }

    fun buildTimestampedFilename(
        encrypted: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowMillis))
        val ext = if (encrypted) "myphone" else "json"
        return "myphone-vault-$dateStamp.$ext"
    }
}
