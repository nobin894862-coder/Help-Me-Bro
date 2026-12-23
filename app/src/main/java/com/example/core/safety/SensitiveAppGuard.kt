package com.example.core.safety

/**
 * Privacy shield that immediately blocks Accessibility screen reading and visual screenshots
 * whenever a banking, mobile financial service (MFS), crypto wallet, payment, or password manager
 * application is in the foreground.
 */
object SensitiveAppGuard {

    private val exactSensitivePackages = setOf(
        "com.bKash.customerapp",
        "com.bkash.customerapp",
        "com.konasl.nagad",
        "com.dbbl.mbs.apps.main",
        "com.dbbl.rocket",
        "com.sslwireless.upay",
        "com.islamibankbd.cellfin",
        "com.citybank.citytouch",
        "com.ebl.skybanking",
        "com.bracbank.astha",
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.nbu.paisa.user",
        "com.paypal.android.p2pmobile",
        "com.binance.dev",
        "com.wallet.crypto.trustapp",
        "com.x8bit.bitwarden",
        "com.agilebits.onepassword",
        "keepass2android.keepass2android"
    )

    private val sensitiveKeywords = listOf(
        "bkash",
        "nagad",
        "rocket",
        "nexuspay",
        "cellfin",
        "citytouch",
        "skybanking",
        "upay",
        "bank",
        "banking",
        "wallet",
        "paypal",
        "binance",
        "coinbase",
        "metamask",
        "authenticator",
        "password",
        "keepass",
        "bitwarden",
        "1password"
    )

    fun isSensitivePackage(packageName: String): Boolean {
        val cleaned = packageName.trim()
        if (cleaned.isEmpty()) return false
        if (cleaned.startsWith("com.example") || cleaned.startsWith("com.aistudio.helpmebro")) return false
        if (exactSensitivePackages.any { it.equals(cleaned, ignoreCase = true) }) {
            return true
        }
        val lower = cleaned.lowercase()
        val tokens = lower.split('.', '_', '-')
        return sensitiveKeywords.any { kw -> tokens.any { tok -> tok.contains(kw) } }
    }
}
