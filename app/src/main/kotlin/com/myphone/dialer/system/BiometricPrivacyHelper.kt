package com.myphone.dialer.system

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

enum class BiometricHub {
    PAYMENT_LEDGER,
    VOICE_MEMOS,
    CALL_INSIGHTS,
    VAULT_BACKUP,
    GUEST_DIALER_EXIT,
}

/**
 * 2-tier native Android 10+ (minSdk = 29) authenticator requiring ZERO extra libraries:
 * - Tier 1: Native BiometricPrompt (Fingerprint / Face / Device Credential) when USE_BIOMETRIC
 *   is granted and supported.
 * - Tier 2: Automatic fallback to Android's native KeyguardManager device PIN/pattern/password
 *   confirmation intent whenever BiometricPrompt is unavailable, throws, or hits an OEM/hardware
 *   error — preventing user lockouts while preserving real OS credential verification.
 */
object BiometricPrivacyHelper {

    fun hasBiometricPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.USE_BIOMETRIC) ==
            PackageManager.PERMISSION_GRANTED

    fun isDeviceSecure(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun canUseBiometricPrompt(context: Context): Boolean {
        if (!hasBiometricPermission(context)) return false
        return runCatchingLogged {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bm = context.getSystemService(BiometricManager::class.java)
                bm?.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                ) == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                isDeviceSecure(context)
            }
        }.getOrDefault(false)
    }

    fun isDeviceAuthenticationAvailable(context: Context): Boolean =
        isDeviceSecure(context) || canUseBiometricPrompt(context)

    @Suppress("DEPRECATION")
    fun createDeviceCredentialFallbackIntent(
        context: Context,
        title: String,
        subtitle: String,
    ): Intent? {
        val keyguard = context.getSystemService(KeyguardManager::class.java) ?: return null
        if (!keyguard.isDeviceSecure) return null
        return runCatchingLogged {
            keyguard.createConfirmDeviceCredentialIntent(title, subtitle)
        }.getOrNull()
    }

    internal fun isUserCancelledError(errorCode: Int): Boolean =
        errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
            errorCode == 13 // BIOMETRIC_ERROR_NEGATIVE_BUTTON (AndroidX / OEM code 13)

    fun authenticate(
        context: Context,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onLaunchDeviceCredentialFallback: ((Intent) -> Unit)? = null,
        onFailure: (String) -> Unit,
    ) {
        if (!isDeviceAuthenticationAvailable(context)) {
            onFailure("No device lock screen (PIN, pattern, or fingerprint) is configured on this phone.")
            return
        }

        fun tryDeviceCredentialFallback(reason: String) {
            val fallbackIntent = createDeviceCredentialFallbackIntent(context, title, subtitle)
            if (fallbackIntent != null && onLaunchDeviceCredentialFallback != null) {
                onLaunchDeviceCredentialFallback(fallbackIntent)
            } else {
                onFailure(reason)
            }
        }

        if (!canUseBiometricPrompt(context)) {
            tryDeviceCredentialFallback("Biometric prompt unavailable; confirm device PIN or pattern.")
            return
        }

        runCatchingLogged {
            val builder = BiometricPrompt.Builder(context)
                .setTitle(title)
                .setSubtitle(subtitle)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            val prompt = builder.build()
            val signal = CancellationSignal()
            val executor = ContextCompat.getMainExecutor(context)
            prompt.authenticate(
                signal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        val message = errString?.toString()?.takeIf { it.isNotBlank() } ?: "Authentication cancelled"
                        if (isUserCancelledError(errorCode)) {
                            onFailure(message)
                        } else {
                            tryDeviceCredentialFallback(message)
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // Prompt remains open for retry; no terminal callback needed
                    }
                },
            )
        }.onFailure { err ->
            tryDeviceCredentialFallback(err.message ?: "Biometric prompt unavailable on this device")
        }
    }
}
