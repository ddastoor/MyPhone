package com.myphone.dialer.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import com.myphone.dialer.system.runCatchingLogged

data class BackgroundReliabilityStatus(
    val batteryUnrestricted: Boolean,
    val backgroundRestricted: Boolean,
    val exactAlarmsAllowed: Boolean,
    val fullScreenAllowed: Boolean,
    val hasOemAutoStartScreen: Boolean,
) {
    val isFullyProtected: Boolean
        get() = batteryUnrestricted && !backgroundRestricted && exactAlarmsAllowed && fullScreenAllowed
}

object DefaultDialerHelper {

    fun isDefaultDialer(context: Context): Boolean {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
            if (roleManager.isRoleHeld(RoleManager.ROLE_DIALER)) {
                return true
            }
        }
        val telecomManager = context.getSystemService(TelecomManager::class.java)
        return telecomManager?.defaultDialerPackage == context.packageName
    }

    fun isCallScreeningRoleHeld(context: Context): Boolean {
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return false
        return roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
            roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    fun createDefaultDialerRequestIntent(context: Context): Intent? {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
            if (!roleManager.isRoleHeld(RoleManager.ROLE_DIALER)) {
                return roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            }
            return null
        }
        @Suppress("DEPRECATION")
        return Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
            putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
        }
    }

    /** Some phone makers' builds don't offer the Caller ID & spam role at all. */
    fun isCallScreeningRoleAvailable(context: Context): Boolean = runCatchingLogged {
        context.getSystemService(RoleManager::class.java)?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) == true
    }.getOrDefault(false)

    fun createCallScreeningRoleIntent(context: Context): Intent? {
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
        if (!roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) return null
        if (roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) return null
        return roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
    }

    fun requiredRuntimePermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> {
        val perms = mutableListOf(
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_PHONE_NUMBERS,
            Manifest.permission.ANSWER_PHONE_CALLS,
        )
        if (sdkInt >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return perms.toTypedArray()
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val nm = context.getSystemService(NotificationManager::class.java) ?: return true
        return nm.canUseFullScreenIntent()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isBackgroundRestricted(context: Context): Boolean {
        val am = context.getSystemService(ActivityManager::class.java) ?: return false
        return runCatchingLogged { am.isBackgroundRestricted }.getOrDefault(false)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return true
        return runCatchingLogged { am.canScheduleExactAlarms() }.getOrDefault(true)
    }

    fun readBackgroundReliabilityStatus(context: Context): BackgroundReliabilityStatus =
        BackgroundReliabilityStatus(
            batteryUnrestricted = isIgnoringBatteryOptimizations(context),
            backgroundRestricted = isBackgroundRestricted(context),
            exactAlarmsAllowed = canScheduleExactAlarms(context),
            fullScreenAllowed = canUseFullScreenIntent(context),
            hasOemAutoStartScreen = hasDedicatedOemAutoStartScreen(context),
        )

    fun buildBatteryOptimizationIntents(context: Context): List<Intent> = listOf(
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ),
        Intent(Settings.ACTION_SETTINGS),
    )

    @SuppressLint("BatteryLife")
    fun buildDirectBatteryUnrestrictedIntents(context: Context): List<Intent> = buildList {
        if (!isIgnoringBatteryOptimizations(context)) {
            add(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        }
        addAll(buildBatteryOptimizationIntents(context))
    }

    fun openBatteryOptimizationSettings(context: Context): Boolean =
        launchFirstResolvable(context, buildBatteryOptimizationIntents(context))

    fun requestBatteryUnrestricted(context: Context): Boolean =
        launchFirstResolvable(context, buildDirectBatteryUnrestrictedIntents(context))

    fun buildExactAlarmSettingsIntents(context: Context): List<Intent> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(
                Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.fromParts("package", context.packageName, null),
                ),
            )
        }
        add(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ),
        )
        add(Intent(Settings.ACTION_SETTINGS))
    }

    fun openExactAlarmSettings(context: Context): Boolean =
        launchFirstResolvable(context, buildExactAlarmSettingsIntents(context))

    fun buildOemAutoStartIntents(context: Context): List<Intent> = listOf(
        // Xiaomi / Redmi / POCO (MIUI / HyperOS)
        Intent().setComponent(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            ),
        ),
        // Samsung One UI Device Care / Sleeping Apps
        Intent().setComponent(
            ComponentName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.battery.ui.BatteryActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.samsung.android.sm",
                "com.samsung.android.sm.battery.ui.BatteryActivity",
            ),
        ),
        // One UI 5+ moved the battery page.
        Intent().setComponent(
            ComponentName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.battery.BatteryActivity",
            ),
        ),
        // OnePlus / Oppo / Realme (ColorOS / OxygenOS)
        Intent().setComponent(
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.oplus.safecenter",
                "com.oplus.safecenter.permission.startup.StartupAppListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.oneplus.security",
                "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
            ),
        ),
        // Vivo / iQOO (Funtouch / OriginOS)
        Intent().setComponent(
            ComponentName(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            ),
        ),
        // Asus / Huawei / Honor
        Intent().setComponent(
            ComponentName(
                "com.asus.mobilemanager",
                "com.asus.mobilemanager.autostart.AutoStartActivity",
            ),
        ),
        Intent().setComponent(
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
        ),
    )

    /** Xiaomi, Redmi and POCO phones (MIUI / HyperOS). */
    fun isXiaomiFamily(): Boolean =
        Build.MANUFACTURER.lowercase(java.util.Locale.ROOT) in setOf("xiaomi", "redmi", "poco")

    /**
     * MIUI / HyperOS keep their own per-app switches, off by default for apps not installed from
     * their store: "Display pop-up windows while running in the background" and "Show on lock screen"
     * (without them the call screen can't open over other apps or the lock screen) and "Home screen
     * shortcuts". They live on the "Other permissions" page; App info is the fallback.
     */
    fun buildXiaomiOtherPermissionsIntents(context: Context): List<Intent> = listOf(
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName),
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName),
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ),
    )

    fun openXiaomiOtherPermissions(context: Context): Boolean =
        launchFirstResolvable(context, buildXiaomiOtherPermissionsIntents(context))

    fun hasDedicatedOemAutoStartScreen(context: Context): Boolean {
        val pm = context.packageManager ?: return false
        return buildOemAutoStartIntents(context).any { intent ->
            runCatchingLogged { pm.resolveActivity(intent, 0) != null }.getOrDefault(false)
        }
    }

    fun openOemAutoStartSettings(context: Context): Boolean {
        val pm = context.packageManager
        val resolvedOem = if (pm != null) {
            buildOemAutoStartIntents(context).filter { intent ->
                runCatchingLogged { pm.resolveActivity(intent, 0) != null }.getOrDefault(false)
            }
        } else {
            emptyList()
        }
        val candidates = resolvedOem + listOf(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ),
            Intent(Settings.ACTION_SETTINGS),
        )
        return launchFirstResolvable(context, candidates)
    }

    fun buildFullScreenIntentSettingsIntents(context: Context): List<Intent> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(
                Intent(
                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.fromParts("package", context.packageName, null),
                )
            )
        }
        add(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        )
        add(Intent(Settings.ACTION_SETTINGS))
    }

    fun openFullScreenIntentSettings(context: Context): Boolean =
        launchFirstResolvable(context, buildFullScreenIntentSettingsIntents(context))

    fun buildCallingAccountsIntents(): List<Intent> = listOf(
        Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS),
        Intent(TelecomManager.ACTION_SHOW_CALL_SETTINGS),
        Intent(Settings.ACTION_WIRELESS_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )

    fun openCallingAccountsSettings(context: Context): Boolean =
        launchFirstResolvable(context, buildCallingAccountsIntents())

    private fun launchFirstResolvable(context: Context, candidates: List<Intent>): Boolean {
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val started = runCatchingLogged {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }
}
