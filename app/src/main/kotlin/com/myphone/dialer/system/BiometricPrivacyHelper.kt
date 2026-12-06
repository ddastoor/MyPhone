package com.myphone.dialer.system

import android.app.KeyguardManager
import android.content.Context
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
 * Native Android 10+ (minSdk = 29) BiometricPrompt / device credential authenticator
 * requiring ZERO extra libraries and gracefully handling devices with no lock screen configured.
 */
object BiometricPrivacyHelper {

    fun isDeviceAuthenticationAvailable(context: Context): Boolean {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        if (keyguard?.isDeviceSecure == true) return true
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bm = context.getSystemService(BiometricManager::class.java)
                bm?.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                ) == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun authenticate(
        context: Context,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit,
    ) {
        if (!isDeviceAuthenticationAvailable(context)) {
            onFailure("No device lock screen (PIN, pattern, or fingerprint) is configured on this phone.")
            return
        }
        runCatching {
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
                        onFailure(errString?.toString()?.takeIf { it.isNotBlank() } ?: "Authentication cancelled")
                    }

                    override fun onAuthenticationFailed() {
                        // Prompt remains open for retry; no terminal callback needed
                    }
                },
            )
        }.onFailure { err ->
            onFailure(err.message ?: "Biometric prompt unavailable on this device")
        }
    }
}
