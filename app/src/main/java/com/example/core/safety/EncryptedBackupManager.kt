package com.example.core.safety

import android.content.Context
import android.util.Base64
import com.example.core.agent.RoutineMacroManager
import com.example.core.agent.ScreenMemoryVault
import com.example.core.preferences.UserExperiencePrefs
import com.example.data.local.AgentCorrectionRuleEntity
import com.example.data.local.HelpMeBroDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class BackupRestoreResult(
    val success: Boolean,
    val macrosImported: Int = 0,
    val rulesImported: Int = 0,
    val memoriesImported: Int = 0,
    val errorBn: String = "",
    val errorEn: String = ""
)

/**
 * Password-locked AES-256-GCM backup & restore codec using PBKDF2WithHmacSHA256.
 * Never exports Master PIN hashes, salts, or API keys.
 */
object EncryptedBackupManager {
    private const val FORMAT_TAG = "HMB_BACKUP_V1"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    const val MIN_PASSWORD_LENGTH = 6

    /** Pure payload encryption (unit-test friendly without needing SAF URIs). */
    fun encryptPayload(plainJson: String, password: String): String {
        require(password.length >= MIN_PASSWORD_LENGTH) { "Password must be at least $MIN_PASSWORD_LENGTH chars" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveAesKey(password, salt, PBKDF2_ITERATIONS)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        return JSONObject()
            .put("format", FORMAT_TAG)
            .put("iterations", PBKDF2_ITERATIONS)
            .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ciphertext", Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
            .toString()
    }

    /** Pure payload decryption; fails closed on wrong password or tampered data. */
    fun decryptPayload(envelopeText: String, password: String): String {
        require(password.length >= MIN_PASSWORD_LENGTH) { "Password must be at least $MIN_PASSWORD_LENGTH chars" }
        val env = JSONObject(envelopeText)
        require(env.optString("format") == FORMAT_TAG) { "Invalid backup format" }
        val iterations = env.optInt("iterations", PBKDF2_ITERATIONS).coerceIn(10_000, 500_000)
        val salt = Base64.decode(env.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(env.getString("iv"), Base64.NO_WRAP)
        val cipherBytes = Base64.decode(env.getString("ciphertext"), Base64.NO_WRAP)

        val key = deriveAesKey(password, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, Charsets.UTF_8)
    }

    suspend fun buildEncryptedBackup(
        context: Context,
        password: String,
        includeScreenMemory: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        if (password.length < MIN_PASSWORD_LENGTH) {
            return@withContext Result.failure(IllegalArgumentException("Password too short"))
        }
        runCatching {
            val appCtx = context.applicationContext
            UserExperiencePrefs.init(appCtx)
            RoutineMacroManager.init(appCtx)
            ScreenMemoryVault.init(appCtx)

            val db = HelpMeBroDatabase.getInstance(appCtx)
            val rules = runCatching { db.dao().observeCorrectionRules().first() }.getOrDefault(emptyList())
            val rulesJson = JSONArray().apply {
                rules.forEach { rule ->
                    put(
                        JSONObject()
                            .put("text", SecretRedactor.redact(rule.correctionText))
                            .put("pkg", rule.targetPackage)
                            .put("enabled", rule.isEnabled)
                    )
                }
            }

            val payload = JSONObject()
                .put("exportedAtMs", System.currentTimeMillis())
                .put("preferences", UserExperiencePrefs.exportToJson())
                .put("customMacros", RoutineMacroManager.exportCustomMacrosJson())
                .put("correctionRules", rulesJson)
                .put(
                    "screenMemories",
                    if (includeScreenMemory) ScreenMemoryVault.exportJson() else JSONArray()
                )
            encryptPayload(payload.toString(), password)
        }
    }

    suspend fun restoreFromEncryptedBackup(
        context: Context,
        envelopeText: String,
        password: String
    ): BackupRestoreResult = withContext(Dispatchers.IO) {
        if (password.length < MIN_PASSWORD_LENGTH) {
            return@withContext BackupRestoreResult(
                success = false,
                errorBn = "কমপক্ষে ৬ অক্ষরের পাসওয়ার্ড দিন।",
                errorEn = "Enter at least a 6-character password."
            )
        }
        try {
            val plain = decryptPayload(envelopeText, password)
            val obj = JSONObject(plain)
            val appCtx = context.applicationContext

            obj.optJSONObject("preferences")?.let { prefs ->
                UserExperiencePrefs.importFromJson(appCtx, prefs)
            }
            val macrosCount = obj.optJSONArray("customMacros")?.let { arr ->
                RoutineMacroManager.importCustomMacrosJson(appCtx, arr)
            } ?: 0
            val memCount = obj.optJSONArray("screenMemories")?.let { arr ->
                ScreenMemoryVault.importJson(appCtx, arr)
            } ?: 0

            val db = HelpMeBroDatabase.getInstance(appCtx)
            val existingRules = runCatching { db.dao().observeCorrectionRules().first() }.getOrDefault(emptyList())
            val existingTexts = existingRules.map { it.correctionText.lowercase() }.toMutableSet()
            var rulesImported = 0
            obj.optJSONArray("correctionRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val text = SecretRedactor.redact(o.optString("text").trim())
                    val pkg = o.optString("pkg").trim()
                    if (text.isNotBlank() && existingTexts.add(text.lowercase())) {
                        db.dao().insertCorrectionRule(
                            AgentCorrectionRuleEntity(
                                correctionText = text,
                                targetPackage = pkg,
                                isEnabled = o.optBoolean("enabled", true)
                            )
                        )
                        rulesImported++
                    }
                }
            }

            BackupRestoreResult(
                success = true,
                macrosImported = macrosCount,
                rulesImported = rulesImported,
                memoriesImported = memCount
            )
        } catch (_: javax.crypto.AEADBadTagException) {
            BackupRestoreResult(
                success = false,
                errorBn = "ভুল পাসওয়ার্ড অথবা ব্যাকআপ ফাইলটি পরিবর্তিত হয়েছে।",
                errorEn = "Wrong password or backup file was tampered with."
            )
        } catch (_: Exception) {
            BackupRestoreResult(
                success = false,
                errorBn = "ব্যাকআপ ফাইলটি পড়া যায়নি — সঠিক ফাইল ও পাসওয়ার্ড দিন।",
                errorEn = "Could not restore backup — check file and password."
            )
        }
    }

    private fun deriveAesKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }
}
