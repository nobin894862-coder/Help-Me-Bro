package com.example.core.safety

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private const val TAG = "AppSecurityManager"
private const val SALT = "help_me_bro_vault_salt_2026"

data class OwnerProfile(
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val photoUri: String = "",
    val isLinked: Boolean = false,
    val linkedAt: Long = 0L,
    val authProvider: String = "NONE" // "GOOGLE", "PHONE", "NONE"
)

data class SecurityConfig(
    val isPinEnabled: Boolean = false,
    val isBiometricEnabled: Boolean = true,
    val autoLockOnExit: Boolean = true,
    val flagSecureAntiSnoop: Boolean = true,
    val wipeDataOnTenFails: Boolean = false,
    val customCockpitThemePhotoUri: String = ""
)

object AppSecurityManager {
    private const val LEGACY_PREFS_NAME = "help_me_bro_security_prefs"
    private const val ENCRYPTED_PREFS_NAME = "help_me_bro_encrypted_security_prefs"
    private const val KEY_MIGRATED = "migrated_to_encrypted_v1"
    private const val KEY_PIN_HASH = "master_pin_hash"
    private const val KEY_PIN_SALT = "master_pin_salt"
    private const val KEY_PIN_ALGO = "master_pin_algo"
    private const val ALGO_PBKDF2 = "PBKDF2_SHA256_V1"
    private const val KEY_PIN_ENABLED = "is_pin_enabled"
    private const val KEY_BIOMETRIC_ENABLED = "is_biometric_enabled"
    private const val KEY_AUTOLOCK_EXIT = "autolock_on_exit"
    private const val KEY_FLAG_SECURE = "flag_secure_anti_snoop"
    private const val KEY_OWNER_NAME = "owner_name"
    private const val KEY_OWNER_EMAIL = "owner_email"
    private const val KEY_OWNER_PHONE = "owner_phone"
    private const val KEY_OWNER_PHOTO = "owner_photo_uri"
    private const val KEY_COCKPIT_THEME_PHOTO = "custom_cockpit_theme_photo_uri"
    private const val KEY_OWNER_LINKED = "owner_is_linked"
    private const val KEY_AUTH_PROVIDER = "owner_auth_provider"
    private const val KEY_LINKED_AT = "owner_linked_at"

    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    private val _ownerProfile = MutableStateFlow(OwnerProfile())
    val ownerProfile: StateFlow<OwnerProfile> = _ownerProfile.asStateFlow()

    private val _securityConfig = MutableStateFlow(SecurityConfig())
    val securityConfig: StateFlow<SecurityConfig> = _securityConfig.asStateFlow()

    private val _failedAttempts = MutableStateFlow(0)
    val failedAttempts: StateFlow<Int> = _failedAttempts.asStateFlow()

    private val _lockoutUntilMs = MutableStateFlow(0L)
    val lockoutUntilMs: StateFlow<Long> = _lockoutUntilMs.asStateFlow()

    @Volatile
    private var isInitialized = false

    private fun openPrefs(context: Context): SharedPreferences {
        val appCtx = context.applicationContext
        val securePrefs = try {
            val masterKey = MasterKey.Builder(appCtx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appCtx,
                ENCRYPTED_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable; falling back to private prefs", e)
            return appCtx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        }

        if (!securePrefs.getBoolean(KEY_MIGRATED, false)) {
            val legacy = appCtx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            if (legacy.all.isNotEmpty()) {
                val editor = securePrefs.edit()
                legacy.all.forEach { (k, v) ->
                    when (v) {
                        is String -> editor.putString(k, v)
                        is Boolean -> editor.putBoolean(k, v)
                        is Long -> editor.putLong(k, v)
                        is Int -> editor.putInt(k, v)
                    }
                }
                editor.putBoolean(KEY_MIGRATED, true).apply()
                legacy.edit().clear().apply()
            } else {
                securePrefs.edit().putBoolean(KEY_MIGRATED, true).apply()
            }
        }
        return securePrefs
    }

    fun init(context: Context) {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            val prefs = openPrefs(context)
            val hasPin = prefs.getString(KEY_PIN_HASH, null)?.isNotBlank() == true
            val isPinEnabled = prefs.getBoolean(KEY_PIN_ENABLED, hasPin)

            _securityConfig.value = SecurityConfig(
                isPinEnabled = isPinEnabled,
                isBiometricEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true),
                autoLockOnExit = prefs.getBoolean(KEY_AUTOLOCK_EXIT, true),
                flagSecureAntiSnoop = prefs.getBoolean(KEY_FLAG_SECURE, true),
                wipeDataOnTenFails = false,
                customCockpitThemePhotoUri = prefs.getString(KEY_COCKPIT_THEME_PHOTO, "").orEmpty()
            )

            val isLinked = prefs.getBoolean(KEY_OWNER_LINKED, false)
            _ownerProfile.value = OwnerProfile(
                name = prefs.getString(KEY_OWNER_NAME, "").orEmpty(),
                email = prefs.getString(KEY_OWNER_EMAIL, "").orEmpty(),
                phone = prefs.getString(KEY_OWNER_PHONE, "").orEmpty(),
                photoUri = prefs.getString(KEY_OWNER_PHOTO, "").orEmpty(),
                isLinked = isLinked,
                linkedAt = prefs.getLong(KEY_LINKED_AT, 0L),
                authProvider = prefs.getString(KEY_AUTH_PROVIDER, "NONE").orEmpty()
            )

            if (isPinEnabled) {
                _isAppLocked.value = true
            }
            isInitialized = true
        }
    }

    fun isPinSet(context: Context): Boolean {
        val prefs = openPrefs(context)
        return prefs.getString(KEY_PIN_HASH, null)?.isNotBlank() == true
    }

    fun setMasterPin(context: Context, pin: String) {
        val saltBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltB64 = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val hash = derivePbkdf2Hash(pin.trim(), saltBytes)
        val prefs = openPrefs(context)
        prefs.edit()
            .putString(KEY_PIN_HASH, hash)
            .putString(KEY_PIN_SALT, saltB64)
            .putString(KEY_PIN_ALGO, ALGO_PBKDF2)
            .putBoolean(KEY_PIN_ENABLED, true)
            .apply()

        _securityConfig.value = _securityConfig.value.copy(isPinEnabled = true)
        _failedAttempts.value = 0
        _lockoutUntilMs.value = 0L
    }

    fun removeMasterPin(context: Context) {
        val prefs = openPrefs(context)
        prefs.edit()
            .remove(KEY_PIN_HASH)
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_ALGO)
            .putBoolean(KEY_PIN_ENABLED, false)
            .apply()

        _securityConfig.value = _securityConfig.value.copy(isPinEnabled = false)
        _isAppLocked.value = false
        _failedAttempts.value = 0
        _lockoutUntilMs.value = 0L
    }

    fun verifyPin(context: Context, enteredPin: String): Boolean {
        val now = System.currentTimeMillis()
        if (now < _lockoutUntilMs.value) {
            return false
        }

        val prefs = openPrefs(context)
        val savedHash = prefs.getString(KEY_PIN_HASH, null)
        if (savedHash.isNullOrBlank()) {
            // Fail closed if PIN lock is enabled but hash is missing or corrupted
            return !_securityConfig.value.isPinEnabled
        }

        val cleanPin = enteredPin.trim()
        val algo = prefs.getString(KEY_PIN_ALGO, null)
        val saltB64 = prefs.getString(KEY_PIN_SALT, null)
        val isMatch = if (algo == ALGO_PBKDF2 && !saltB64.isNullOrBlank()) {
            val saltBytes = Base64.decode(saltB64, Base64.NO_WRAP)
            val candidateHash = derivePbkdf2Hash(cleanPin, saltBytes)
            constantTimeEquals(savedHash, candidateHash)
        } else {
            // Backward compatibility with legacy static-salt SHA-256 hash; upgrades immediately on match
            val legacyMatch = constantTimeEquals(savedHash, legacySha256Hash(cleanPin))
            if (legacyMatch) {
                setMasterPin(context, cleanPin)
            }
            legacyMatch
        }

        if (isMatch) {
            _failedAttempts.value = 0
            _lockoutUntilMs.value = 0L
            _isAppLocked.value = false
            return true
        } else {
            val nextFails = _failedAttempts.value + 1
            _failedAttempts.value = nextFails
            if (nextFails >= 5) {
                _lockoutUntilMs.value = now + 30_000L
                Log.w(TAG, "5 wrong PIN attempts detected. Vault locked for 30 seconds.")
            }
            return false
        }
    }

    fun unlockViaBiometric() {
        val now = System.currentTimeMillis()
        if (now < _lockoutUntilMs.value) return
        _failedAttempts.value = 0
        _lockoutUntilMs.value = 0L
        _isAppLocked.value = false
    }

    fun lockApp() {
        if (_securityConfig.value.isPinEnabled) {
            _isAppLocked.value = true
        }
    }

    fun onAppForegrounded() = Unit

    fun onAppBackgrounded() {
        if (_securityConfig.value.isPinEnabled && _securityConfig.value.autoLockOnExit) {
            _isAppLocked.value = true
        }
    }

    fun toggleFlagSecure(context: Context, enabled: Boolean) {
        openPrefs(context).edit().putBoolean(KEY_FLAG_SECURE, enabled).apply()
        _securityConfig.value = _securityConfig.value.copy(flagSecureAntiSnoop = enabled)
    }

    fun toggleBiometric(context: Context, enabled: Boolean) {
        openPrefs(context).edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
        _securityConfig.value = _securityConfig.value.copy(isBiometricEnabled = enabled)
    }

    fun toggleAutoLockOnExit(context: Context, enabled: Boolean) {
        openPrefs(context).edit().putBoolean(KEY_AUTOLOCK_EXIT, enabled).apply()
        _securityConfig.value = _securityConfig.value.copy(autoLockOnExit = enabled)
    }

    fun setOwnerPhotoUri(context: Context, photoUri: String) {
        val clean = photoUri.trim()
        openPrefs(context).edit().putString(KEY_OWNER_PHOTO, clean).apply()
        _ownerProfile.value = _ownerProfile.value.copy(photoUri = clean)
    }

    fun setCustomCockpitThemePhotoUri(context: Context, photoUri: String) {
        val clean = photoUri.trim()
        openPrefs(context).edit().putString(KEY_COCKPIT_THEME_PHOTO, clean).apply()
        _securityConfig.value = _securityConfig.value.copy(customCockpitThemePhotoUri = clean)
    }

    fun resetCustomCockpitThemePhoto(context: Context) {
        openPrefs(context).edit().remove(KEY_COCKPIT_THEME_PHOTO).apply()
        _securityConfig.value = _securityConfig.value.copy(customCockpitThemePhotoUri = "")
    }

    fun linkOwnerAccount(
        context: Context,
        email: String,
        name: String,
        phone: String,
        provider: String,
        photoUri: String = ""
    ) {
        val cleanEmail = email.trim()
        val cleanName = name.trim().ifBlank { cleanEmail.substringBefore("@") }
        val cleanPhone = phone.trim()
        val cleanPhoto = photoUri.trim().ifBlank { _ownerProfile.value.photoUri }
        val timestamp = System.currentTimeMillis()

        openPrefs(context).edit()
            .putString(KEY_OWNER_NAME, cleanName)
            .putString(KEY_OWNER_EMAIL, cleanEmail)
            .putString(KEY_OWNER_PHONE, cleanPhone)
            .putString(KEY_OWNER_PHOTO, cleanPhoto)
            .putBoolean(KEY_OWNER_LINKED, true)
            .putString(KEY_AUTH_PROVIDER, provider)
            .putLong(KEY_LINKED_AT, timestamp)
            .apply()

        _ownerProfile.value = OwnerProfile(
            name = cleanName,
            email = cleanEmail,
            phone = cleanPhone,
            photoUri = cleanPhoto,
            isLinked = true,
            linkedAt = timestamp,
            authProvider = provider
        )
    }

    fun unlinkOwnerAccount(context: Context) {
        openPrefs(context).edit()
            .remove(KEY_OWNER_NAME)
            .remove(KEY_OWNER_EMAIL)
            .remove(KEY_OWNER_PHONE)
            .remove(KEY_OWNER_PHOTO)
            .putBoolean(KEY_OWNER_LINKED, false)
            .remove(KEY_AUTH_PROVIDER)
            .remove(KEY_LINKED_AT)
            .apply()

        _ownerProfile.value = OwnerProfile()
    }

    fun getSecurityHealthScore(context: Context): Int {
        var score = 35 // Encrypted storage & SecretRedactor v2 active
        if (_securityConfig.value.isPinEnabled && isPinSet(context)) score += 25
        if (_securityConfig.value.flagSecureAntiSnoop) score += 20
        if (_ownerProfile.value.isLinked) score += 20
        return score.coerceIn(0, 100)
    }

    private fun derivePbkdf2Hash(pin: String, saltBytes: ByteArray): String {
        val spec = PBEKeySpec(pin.toCharArray(), saltBytes, 12_000, 256)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            // JVM fallback if PBKDF2WithHmacSHA256 provider unavailable
            val md = MessageDigest.getInstance("SHA-256")
            var acc = saltBytes + pin.toByteArray(Charsets.UTF_8)
            repeat(64) { acc = md.digest(acc) }
            acc.joinToString("") { "%02x".format(it) }
        } finally {
            spec.clearPassword()
        }
    }

    private fun legacySha256Hash(pin: String): String {
        val input = "$SALT:$pin"
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }
}
