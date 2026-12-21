package com.example.core.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.core.agent.ScreenSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AccessibilityBridge {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _latestSnapshot = MutableStateFlow<ScreenSnapshot?>(null)
    val latestSnapshot: StateFlow<ScreenSnapshot?> = _latestSnapshot.asStateFlow()

    @Volatile
    private var serviceRef: HelpMeBroAccessibilityService? = null

    fun attach(service: HelpMeBroAccessibilityService) {
        serviceRef = service
        _isConnected.value = true
    }

    fun detach() {
        serviceRef = null
        _isConnected.value = false
    }

    fun publishSnapshot(snapshot: ScreenSnapshot) {
        _latestSnapshot.value = snapshot
    }

    fun requestImmediateScreenRead(): ScreenSnapshot? {
        return serviceRef?.captureCurrentScreen()
    }

    fun performSafeTap(x: Float, y: Float): Boolean {
        return serviceRef?.dispatchTap(x, y) ?: false
    }

    fun isServiceEnabledInSettings(context: Context): Boolean {
        val expected = ComponentName(context, HelpMeBroAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}

class HelpMeBroAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityBridge.attach(this)
        Log.i(TAG, "Help Me Bro AccessibilityService connected.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank()) return
        val snapshot = captureCurrentScreen(pkg)
        if (snapshot != null) {
            AccessibilityBridge.publishSnapshot(snapshot)
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "AccessibilityService interrupted.")
    }

    override fun onDestroy() {
        AccessibilityBridge.detach()
        super.onDestroy()
    }

    fun captureCurrentScreen(packageHint: String = ""): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty().ifBlank { packageHint }
        val collected = mutableListOf<String>()
        var urlHint = ""
        collectSafeTexts(root, collected, depth = 0) { detectedUrl ->
            if (urlHint.isBlank()) urlHint = detectedUrl
        }
        return ScreenSnapshot(
            packageName = pkg,
            urlHint = urlHint,
            visibleTexts = collected.distinct().take(60),
            isSimulated = false
        )
    }

    private fun collectSafeTexts(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        depth: Int,
        onUrlFound: (String) -> Unit
    ) {
        if (node == null || depth > 14 || out.size >= 80) return
        // STRICT SECURITY: NEVER read password or sensitive input fields
        if (node.isPassword) return

        val viewId = node.viewIdResourceName.orEmpty().lowercase()
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()

        if (viewId.contains("url_bar") && text.isNotBlank()) {
            onUrlFound(text)
        }

        if (text.isNotBlank() && text.length <= 120) {
            out.add(text)
        } else if (desc.isNotBlank() && desc.length <= 120) {
            out.add(desc)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            collectSafeTexts(child, out, depth + 1, onUrlFound)
        }
    }

    fun dispatchTap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 90L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        private const val TAG = "HmbAccessibility"
    }
}
