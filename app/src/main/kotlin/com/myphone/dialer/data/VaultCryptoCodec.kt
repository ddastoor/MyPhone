package com.myphone.dialer.data

import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import com.myphone.dialer.system.runCatchingLogged

@Serializable
internal data class EncryptedVaultEnvelope(
    val format: String = FORMAT_ID,
    val version: Int = ENVELOPE_VERSION,
    val kdf: String = KDF_ALGORITHM,
    val iterations: Int = PBKDF2_ITERATIONS,
    val salt: String,
    val iv: String,
    val ciphertext: String,
) {
    companion object {
        const val FORMAT_ID = "myphone-vault-encrypted"
        const val ENVELOPE_VERSION = 1
        const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val PBKDF2_ITERATIONS = 120_000
    }
}

/**
 * 100% offline, zero-dependency AES-256-GCM authenticated encryption for MyPhone Vault backups
 * (`.myphone` files) using Android's native `javax.crypto` (`PBKDF2WithHmacSHA256` + `AES/GCM/NoPadding`).
 */
object VaultCryptoCodec {

    const val MIN_PASSPHRASE_LENGTH = 6
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val MIN_ALLOWED_ITERATIONS = 10_000
    private const val MAX_ALLOWED_ITERATIONS = 1_000_000
    private val AAD_BYTES = "MYPHONE_VAULT_ENC_V1".toByteArray(Charsets.UTF_8)

    private val secureRandom = SecureRandom()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun validatePassphrase(passphrase: String): String? {
        if (passphrase.length < MIN_PASSPHRASE_LENGTH) {
            return "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters"
        }
        return null
    }

    fun isEncryptedEnvelope(rawContent: String): Boolean {
        val cleaned = rawContent.removePrefix("\uFEFF").trim()
        if (!cleaned.startsWith("{")) return false
        return runCatchingLogged {
            val root = json.parseToJsonElement(cleaned)
            val obj = root as? kotlinx.serialization.json.JsonObject ?: return@runCatchingLogged false
            val fmt = (obj["format"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            fmt == EncryptedVaultEnvelope.FORMAT_ID
        }.getOrDefault(false)
    }

    fun encrypt(
        plainVaultJson: String,
        passphrase: String,
        iterations: Int = EncryptedVaultEnvelope.PBKDF2_ITERATIONS,
    ): Result<String> {
        validatePassphrase(passphrase)?.let { msg ->
            return Result.failure(IllegalArgumentException(msg))
        }
        if (iterations !in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) {
            return Result.failure(IllegalArgumentException("Unsupported KDF iteration count"))
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val keyBytes = deriveKeyBytes(passphrase, salt, iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(AAD_BYTES)
            val encryptedBytes = cipher.doFinal(plainVaultJson.toByteArray(Charsets.UTF_8))
            val envelope = EncryptedVaultEnvelope(
                iterations = iterations,
                salt = encodeBase64(salt),
                iv = encodeBase64(iv),
                ciphertext = encodeBase64(encryptedBytes),
            )
            Result.success(json.encodeToString(envelope))
        } catch (e: GeneralSecurityException) {
            Result.failure(IllegalStateException("Unable to encrypt Vault backup", e))
        } finally {
            keyBytes.fill(0)
        }
    }

    fun decrypt(
        encryptedEnvelopeJson: String,
        passphrase: String,
    ): Result<String> {
        if (passphrase.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your Vault passphrase"))
        }
        val cleaned = encryptedEnvelopeJson.removePrefix("\uFEFF").trim()
        val envelope = runCatchingLogged {
            json.decodeFromString<EncryptedVaultEnvelope>(cleaned)
        }.getOrElse { e ->
            return Result.failure(IllegalArgumentException("Invalid encrypted Vault file", e))
        }

        if (envelope.format != EncryptedVaultEnvelope.FORMAT_ID ||
            envelope.version != EncryptedVaultEnvelope.ENVELOPE_VERSION
        ) {
            return Result.failure(IllegalArgumentException("Unsupported encrypted Vault format"))
        }
        if (envelope.kdf != EncryptedVaultEnvelope.KDF_ALGORITHM) {
            return Result.failure(IllegalArgumentException("Unsupported Vault key derivation algorithm"))
        }
        if (envelope.iterations !in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) {
            return Result.failure(IllegalArgumentException("Unsupported Vault KDF iteration count"))
        }

        val salt = decodeBase64(envelope.salt)
            ?: return Result.failure(IllegalArgumentException("Corrupted Vault salt"))
        val iv = decodeBase64(envelope.iv)
            ?: return Result.failure(IllegalArgumentException("Corrupted Vault IV"))
        val ciphertext = decodeBase64(envelope.ciphertext)
            ?: return Result.failure(IllegalArgumentException("Corrupted Vault ciphertext"))

        if (salt.size < 8 || iv.size != IV_BYTES || ciphertext.size < 16) {
            return Result.failure(IllegalArgumentException("Corrupted encrypted Vault payload"))
        }

        val keyBytes = deriveKeyBytes(passphrase, salt, envelope.iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(AAD_BYTES)
            val plainBytes = cipher.doFinal(ciphertext)
            Result.success(String(plainBytes, Charsets.UTF_8))
        } catch (_: AEADBadTagException) {
            Result.failure(IllegalArgumentException("Wrong passphrase or corrupted Vault file"))
        } catch (e: GeneralSecurityException) {
            Result.failure(IllegalArgumentException("Wrong passphrase or corrupted Vault file", e))
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun deriveKeyBytes(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(EncryptedVaultEnvelope.KDF_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun encodeBase64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decodeBase64(encoded: String): ByteArray? =
        runCatchingLogged { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull()
}
