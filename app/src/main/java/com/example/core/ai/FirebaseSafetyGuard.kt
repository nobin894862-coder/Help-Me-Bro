package com.example.core.ai

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

private const val TAG = "FirebaseSafetyGuard"

/**
 * Exception thrown when neither FirebaseApp nor a user-configured Gemini API key is available.
 * Caught cleanly by ViewModels to show a friendly Bengali/English setup message in the UI.
 */
class AiNotConfiguredException : IllegalStateException(
    "AI চালু করতে সেটিংস থেকে আপনার Gemini API Key যোগ করুন।"
)

/**
 * Defensive guard ensuring the app NEVER crashes when google-services.json is missing
 * or FirebaseApp is not initialized.
 */
object FirebaseSafetyGuard {

    /**
     * Checks whether Firebase already has a valid initialized instance.
     * Always call before touching Firebase.ai, FirebaseApp.getInstance(), App Check, or Crashlytics.
     */
    fun isFirebaseAvailable(context: Context): Boolean {
        return try {
            FirebaseApp.getApps(context.applicationContext).isNotEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to inspect FirebaseApp list", e)
            false
        }
    }

    /**
     * Initializes FirebaseApp ONLY when valid resource configuration (google-services.json) exists.
     * Returns true if Firebase is initialized and ready, false otherwise (never throws).
     */
    fun ensureFirebaseInitialized(context: Context): Boolean {
        val appContext = context.applicationContext
        return try {
            if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                return true
            }
            val options = FirebaseOptions.fromResource(appContext)
            if (options == null || options.applicationId.isBlank() || options.apiKey.isBlank()) {
                Log.i(TAG, "No valid Firebase config found; skipping Firebase initialization.")
                return false
            }
            FirebaseApp.initializeApp(appContext, options) != null ||
                FirebaseApp.getApps(appContext).isNotEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Firebase initialization skipped cleanly", e)
            false
        }
    }
}
