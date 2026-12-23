package com.example.core.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.safety.SensitiveAppGuard
import java.util.Locale

data class LaunchableAppEntry(
    val packageName: String,
    val label: String,
    val isSensitive: Boolean
)

/**
 * Dynamic Installed App Resolver & Launcher.
 * Discovers every launchable application on the device using PackageManager
 * (backed by <queries> MAIN/LAUNCHER in AndroidManifest.xml) with Bengali & English aliases.
 */
object InstalledAppLauncher {

    private val banglaEnglishAliases: Map<String, List<String>> = mapOf(
        "facebook" to listOf("ফেসবুক", "ফেইসবুক", "fb", "facebook"),
        "whatsapp" to listOf("হোয়াটসঅ্যাপ", "হোয়াটসঅ্যাপ", "ওয়াটসঅ্যাপ", "whatsapp", "wa"),
        "youtube" to listOf("ইউটিউব", "youtube", "yt"),
        "messenger" to listOf("মেসেঞ্জার", "messenger"),
        "instagram" to listOf("ইনস্টাগ্রাম", "ইন্সটাগ্রাম", "instagram", "insta", "ig"),
        "chrome" to listOf("ক্রোম", "গুগল ক্রোম", "ব্রাউজার", "chrome", "browser"),
        "telegram" to listOf("টেলিগ্রাম", "telegram", "tg"),
        "tiktok" to listOf("টিকটক", "tiktok"),
        "settings" to listOf("সেটিংস", "সেটিং", "settings"),
        "camera" to listOf("ক্যামেরা", "camera"),
        "calculator" to listOf("ক্যালকুলেটর", "calculator", "calc"),
        "gallery" to listOf("গ্যালারি", "ফটো", "photos", "gallery"),
        "maps" to listOf("ম্যাপ", "ম্যাপস", "maps", "google maps"),
        "gmail" to listOf("জিমেইল", "মেইল", "ইমেইল", "gmail", "email"),
        "play store" to listOf("প্লে স্টোর", "play store", "playstore"),
        "bkash" to listOf("বিকাশ", "bkash"),
        "nagad" to listOf("নগদ", "nagad"),
        "rocket" to listOf("রকেট", "rocket"),
        "upay" to listOf("উপায়", "উপায়", "upay"),
        "quotex" to listOf("কোটেক্স", "quotex"),
        "apexpulse" to listOf("অ্যাপেক্সপালস", "apexpulse"),
        "imo" to listOf("ইমো", "imo")
    )

    private val canonicalPackages: Map<String, List<String>> = mapOf(
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "youtube" to listOf("com.google.android.youtube"),
        "messenger" to listOf("com.facebook.orca", "com.facebook.mlite"),
        "instagram" to listOf("com.instagram.android"),
        "chrome" to listOf("com.android.chrome"),
        "telegram" to listOf("org.telegram.messenger"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "settings" to listOf("com.android.settings"),
        "gmail" to listOf("com.google.android.gm"),
        "maps" to listOf("com.google.android.apps.maps"),
        "play store" to listOf("com.android.vending"),
        "bkash" to listOf("com.bKash.customerapp", "com.bkash.customerapp"),
        "nagad" to listOf("com.konasl.nagad"),
        "rocket" to listOf("com.dbbl.rocket"),
        "upay" to listOf("com.sslwireless.upay"),
        "imo" to listOf("com.imo.android.imoim")
    )

    fun canonicalAppKey(rawQuery: String): String? {
        val cleaned = rawQuery.trim().lowercase(Locale.ROOT)
        if (cleaned.isBlank()) return null
        return banglaEnglishAliases.entries.firstOrNull { (key, aliases) ->
            cleaned == key || aliases.any { cleaned.contains(it) }
        }?.key
    }

    fun listLaunchableApps(context: Context): List<LaunchableAppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
            LaunchableAppEntry(
                packageName = pkg,
                label = label,
                isSensitive = SensitiveAppGuard.isSensitivePackage(pkg)
            )
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    fun resolveApp(context: Context, rawQuery: String): LaunchableAppEntry? {
        val cleaned = rawQuery.trim().lowercase(Locale.ROOT)
        if (cleaned.isBlank()) return null

        val installed = listLaunchableApps(context)
        val canonicalKey = canonicalAppKey(cleaned)

        // 1. Canonical alias match against installed packages first
        if (canonicalKey != null) {
            val preferredPkgs = canonicalPackages[canonicalKey].orEmpty()
            preferredPkgs.forEach { pkg ->
                installed.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }?.let { return it }
            }
            installed.firstOrNull { it.label.lowercase(Locale.ROOT).contains(canonicalKey) }?.let { return it }
        }

        // 2. Exact label match
        installed.firstOrNull { it.label.equals(cleaned, ignoreCase = true) }?.let { return it }

        // 3. Partial label or package name match
        installed.firstOrNull {
            it.label.lowercase(Locale.ROOT).contains(cleaned) ||
                it.packageName.lowercase(Locale.ROOT).contains(cleaned)
        }?.let { return it }

        // 4. Reverse containment (query contains app label, length >= 3)
        installed.firstOrNull { entry ->
            val l = entry.label.lowercase(Locale.ROOT)
            l.length >= 3 && cleaned.contains(l)
        }?.let { return it }

        return null
    }

    fun launchPackage(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return false
        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isKnownSensitiveQuery(rawQuery: String): Boolean {
        val key = canonicalAppKey(rawQuery)
        if (key != null && key in setOf("bkash", "nagad", "rocket", "upay")) return true
        return SensitiveAppGuard.isSensitivePackage(rawQuery)
    }
}
