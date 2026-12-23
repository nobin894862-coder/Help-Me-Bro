package com.example.core.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.core.agent.ScreenSnapshot
import com.example.core.overlay.OverlayAgentHub
import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class ScreenVisualFrame(
    val snapshot: ScreenSnapshot,
    val bitmap: Bitmap?,
    val captureMethod: String,
    val capturedAtMs: Long = System.currentTimeMillis()
)

object AccessibilityBridge {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _latestSnapshot = MutableStateFlow<ScreenSnapshot?>(null)
    val latestSnapshot: StateFlow<ScreenSnapshot?> = _latestSnapshot.asStateFlow()

    private val _latestVisualFrame = MutableStateFlow<ScreenVisualFrame?>(null)
    val latestVisualFrame: StateFlow<ScreenVisualFrame?> = _latestVisualFrame.asStateFlow()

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

    fun publishVisualFrame(frame: ScreenVisualFrame) {
        _latestSnapshot.value = frame.snapshot
        _latestVisualFrame.value = frame
    }

    fun requestImmediateScreenRead(): ScreenSnapshot? {
        return serviceRef?.captureCurrentScreen()
    }

    fun requestVisualFrame(maxDimPx: Int = 1080, onResult: (ScreenVisualFrame?) -> Unit) {
        val service = serviceRef
        if (service == null) {
            onResult(null)
            return
        }
        service.captureVisualFrame(maxDimPx) { frame ->
            if (frame != null) {
                publishVisualFrame(frame)
            }
            onResult(frame)
        }
    }

    suspend fun captureVisualFrameSuspend(maxDimPx: Int = 1080): ScreenVisualFrame? {
        val service = serviceRef ?: return _latestVisualFrame.value
        return suspendCancellableCoroutine { cont ->
            service.captureVisualFrame(maxDimPx) { frame ->
                if (frame != null) {
                    publishVisualFrame(frame)
                }
                if (cont.isActive) {
                    cont.resume(frame)
                }
            }
        }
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
        if (SensitiveAppGuard.isSensitivePackage(pkg)) {
            OverlayAgentHub.setSensitiveAppBlocked(true, pkg)
            AccessibilityBridge.publishSnapshot(
                ScreenSnapshot(
                    packageName = pkg,
                    urlHint = "",
                    visibleTexts = emptyList(),
                    isSimulated = false
                )
            )
            return
        }
        OverlayAgentHub.setSensitiveAppBlocked(false, "")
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
        if (SensitiveAppGuard.isSensitivePackage(pkg)) {
            OverlayAgentHub.setSensitiveAppBlocked(true, pkg)
            return ScreenSnapshot(
                packageName = pkg,
                urlHint = "",
                visibleTexts = emptyList(),
                isSimulated = false
            )
        }
        OverlayAgentHub.setSensitiveAppBlocked(false, "")
        val collected = mutableListOf<String>()
        var urlHint = ""
        collectSafeTexts(root, collected, depth = 0) { detectedUrl ->
            if (urlHint.isBlank()) urlHint = SecretRedactor.redact(detectedUrl)
        }
        return ScreenSnapshot(
            packageName = pkg,
            urlHint = urlHint,
            visibleTexts = collected.distinct().take(60),
            isSimulated = false
        )
    }

    fun captureVisualFrame(maxDimPx: Int = 1080, onComplete: (ScreenVisualFrame?) -> Unit) {
        val rootPkg = rootInActiveWindow?.packageName?.toString().orEmpty()
        if (SensitiveAppGuard.isSensitivePackage(rootPkg)) {
            OverlayAgentHub.setSensitiveAppBlocked(true, rootPkg)
            onComplete(
                ScreenVisualFrame(
                    snapshot = ScreenSnapshot(
                        packageName = rootPkg,
                        urlHint = "",
                        visibleTexts = emptyList(),
                        isSimulated = false
                    ),
                    bitmap = null,
                    captureMethod = "BLOCKED_SENSITIVE_APP"
                )
            )
            return
        }

        val snapshot = captureCurrentScreen() ?: ScreenSnapshot(
            packageName = rootPkg,
            visibleTexts = emptyList(),
            isSimulated = false
        )

        if (SensitiveAppGuard.isSensitivePackage(snapshot.packageName)) {
            OverlayAgentHub.setSensitiveAppBlocked(true, snapshot.packageName)
            onComplete(
                ScreenVisualFrame(
                    snapshot = snapshot.copy(visibleTexts = emptyList(), urlHint = ""),
                    bitmap = null,
                    captureMethod = "BLOCKED_SENSITIVE_APP"
                )
            )
            return
        }

        OverlayAgentHub.setSensitiveAppBlocked(false, "")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onComplete(
                ScreenVisualFrame(
                    snapshot = snapshot,
                    bitmap = null,
                    captureMethod = "UI_TREE_ONLY"
                )
            )
            return
        }

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        var softwareBitmap: Bitmap? = null
                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace
                            )
                            if (hwBitmap != null) {
                                val copied = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap.recycle()
                                softwareBitmap = downscaleBitmap(copied, maxDimPx)
                                if (softwareBitmap !== copied) {
                                    copied.recycle()
                                }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed converting Accessibility screenshot buffer", e)
                        } finally {
                            try {
                                screenshot.hardwareBuffer.close()
                            } catch (_: Exception) {
                            }
                        }
                        onComplete(
                            ScreenVisualFrame(
                                snapshot = snapshot,
                                bitmap = softwareBitmap,
                                captureMethod = if (softwareBitmap != null) "ACCESSIBILITY_SCREEN_CAPTURE" else "UI_TREE_ONLY"
                            )
                        )
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "Accessibility takeScreenshot failed with errorCode=$errorCode; falling back to UI tree")
                        onComplete(
                            ScreenVisualFrame(
                                snapshot = snapshot,
                                bitmap = null,
                                captureMethod = "UI_TREE_FALLBACK_$errorCode"
                            )
                        )
                    }
                }
            )
        } catch (e: Exception) {
            Log.w(TAG, "Accessibility takeScreenshot exception; falling back to UI tree", e)
            onComplete(
                ScreenVisualFrame(
                    snapshot = snapshot,
                    bitmap = null,
                    captureMethod = "UI_TREE_ONLY"
                )
            )
        }
    }

    private fun downscaleBitmap(source: Bitmap, maxDimPx: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxDimPx && h <= maxDimPx) return source
        val scale = maxDimPx.toFloat() / maxOf(w, h).toFloat()
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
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
        val rawText = node.text?.toString()?.trim().orEmpty()
        val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
        val text = SecretRedactor.redact(rawText)
        val desc = SecretRedactor.redact(rawDesc)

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
