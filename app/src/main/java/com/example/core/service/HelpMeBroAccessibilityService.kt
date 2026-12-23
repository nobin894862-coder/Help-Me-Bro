package com.example.core.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.core.agent.ScreenSnapshot
import com.example.core.agent.SemanticScreenModel
import com.example.core.agent.SemanticUiElement
import com.example.core.agent.UniversalUiTraversalEngine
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
    val capturedAtMs: Long = System.currentTimeMillis(),
    val semanticScreen: SemanticScreenModel? = null
)

object AccessibilityBridge {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _latestSnapshot = MutableStateFlow<ScreenSnapshot?>(null)
    val latestSnapshot: StateFlow<ScreenSnapshot?> = _latestSnapshot.asStateFlow()

    private val _latestSemanticScreen = MutableStateFlow<SemanticScreenModel?>(null)
    val latestSemanticScreen: StateFlow<SemanticScreenModel?> = _latestSemanticScreen.asStateFlow()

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

    fun publishSemanticScreen(model: SemanticScreenModel) {
        _latestSemanticScreen.value = model
    }

    fun publishVisualFrame(frame: ScreenVisualFrame) {
        _latestSnapshot.value = frame.snapshot
        frame.semanticScreen?.let { _latestSemanticScreen.value = it }
        _latestVisualFrame.value = frame
    }

    fun requestImmediateScreenRead(): ScreenSnapshot? {
        return serviceRef?.captureCurrentScreen()
    }

    fun captureSemanticScreen(): SemanticScreenModel? {
        return serviceRef?.captureSemanticScreenModel() ?: _latestSemanticScreen.value
    }

    fun clearSensitiveCache() {
        _latestSnapshot.value = null
        _latestSemanticScreen.value = null
        _latestVisualFrame.value = null
    }

    fun performDynamicClick(element: SemanticUiElement): Boolean {
        val service = serviceRef ?: return false
        if (!element.bounds.isVisibleOnScreen) return false
        return service.dispatchTap(element.bounds.centerX, element.bounds.centerY)
    }

    fun performDynamicScroll(forward: Boolean = true): Boolean {
        val service = serviceRef ?: return false
        return service.dispatchDynamicScroll(forward)
    }

    fun performSetTextInEditable(text: String, hintKeywords: List<String> = emptyList()): Boolean {
        val service = serviceRef ?: return false
        return service.safeSetTextInEditable(text, hintKeywords)
    }

    fun performTapByLabelOrHint(keywords: List<String>): Boolean {
        val service = serviceRef ?: return false
        return service.safeTapByLabelOrHint(keywords)
    }

    fun findMatchingLabels(keyword: String): List<String> {
        val service = serviceRef ?: return emptyList()
        return service.safeFindMatchingLabels(keyword)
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
            AccessibilityBridge.clearSensitiveCache()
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
        val semantic = captureSemanticScreenModel(pkg)
        if (semantic != null) {
            AccessibilityBridge.publishSemanticScreen(semantic)
        }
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
            AccessibilityBridge.clearSensitiveCache()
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

    fun captureSemanticScreenModel(packageHint: String = ""): SemanticScreenModel? {
        val root = rootInActiveWindow ?: return null
        val prevSig = AccessibilityBridge.latestSemanticScreen.value?.windowSignature.orEmpty()
        return UniversalUiTraversalEngine.traverse(
            root = root,
            packageHint = packageHint,
            previousSignature = prevSig
        )
    }

    fun captureVisualFrame(maxDimPx: Int = 1080, onComplete: (ScreenVisualFrame?) -> Unit) {
        val rootPkg = rootInActiveWindow?.packageName?.toString().orEmpty()
        if (SensitiveAppGuard.isSensitivePackage(rootPkg)) {
            AccessibilityBridge.clearSensitiveCache()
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
            AccessibilityBridge.clearSensitiveCache()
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

        val semanticModel = captureSemanticScreenModel(snapshot.packageName)

        OverlayAgentHub.setSensitiveAppBlocked(false, "")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onComplete(
                ScreenVisualFrame(
                    snapshot = snapshot,
                    bitmap = null,
                    captureMethod = "UI_TREE_ONLY",
                    semanticScreen = semanticModel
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
                                captureMethod = if (softwareBitmap != null) "ACCESSIBILITY_SCREEN_CAPTURE" else "UI_TREE_ONLY",
                                semanticScreen = semanticModel
                            )
                        )
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "Accessibility takeScreenshot failed with errorCode=$errorCode; falling back to UI tree")
                        onComplete(
                            ScreenVisualFrame(
                                snapshot = snapshot,
                                bitmap = null,
                                captureMethod = "UI_TREE_FALLBACK_$errorCode",
                                semanticScreen = semanticModel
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
                    captureMethod = "UI_TREE_ONLY",
                    semanticScreen = semanticModel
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
        val activePkg = rootInActiveWindow?.packageName?.toString().orEmpty()
        if (SensitiveAppGuard.isSensitivePackage(activePkg)) {
            AccessibilityBridge.clearSensitiveCache()
            OverlayAgentHub.setSensitiveAppBlocked(true, activePkg)
            return false
        }
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 90L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    /**
     * Safely fills a visible non-password editable node (e.g. search or message composer)
     * strictly blocking banking/payment apps and password fields.
     */
    fun safeSetTextInEditable(text: String, hintKeywords: List<String> = emptyList()): Boolean {
        val root = rootInActiveWindow ?: return false
        val activePkg = root.packageName?.toString().orEmpty()
        if (SensitiveAppGuard.isSensitivePackage(activePkg)) {
            AccessibilityBridge.clearSensitiveCache()
            OverlayAgentHub.setSensitiveAppBlocked(true, activePkg)
            return false
        }
        val target = findSafeEditableNode(root, hintKeywords.map { it.lowercase() }) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun safeTapByLabelOrHint(keywords: List<String>): Boolean {
        val root = rootInActiveWindow ?: return false
        val activePkg = root.packageName?.toString().orEmpty()
        if (SensitiveAppGuard.isSensitivePackage(activePkg)) {
            AccessibilityBridge.clearSensitiveCache()
            OverlayAgentHub.setSensitiveAppBlocked(true, activePkg)
            return false
        }
        val lowered = keywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (lowered.isEmpty()) return false
        val match = findNodeMatchingKeywords(root, lowered) ?: return false
        val clickable = ascendToClickable(match) ?: match
        if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val rect = android.graphics.Rect()
        clickable.getBoundsInScreen(rect)
        if (rect.width() <= 0 || rect.height() <= 0) return false
        return dispatchTap(rect.exactCenterX(), rect.exactCenterY())
    }

    /**
     * Returns distinct non-password labels matching a query (for duplicate-contact disambiguation).
     * Strictly returns empty list on sensitive banking/payment apps.
     */
    fun safeFindMatchingLabels(keyword: String): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val activePkg = root.packageName?.toString().orEmpty()
        if (SensitiveAppGuard.isSensitivePackage(activePkg)) {
            AccessibilityBridge.clearSensitiveCache()
            OverlayAgentHub.setSensitiveAppBlocked(true, activePkg)
            return emptyList()
        }
        val cleanKw = keyword.trim().lowercase()
        if (cleanKw.length < 2) return emptyList()
        val matches = LinkedHashSet<String>()
        collectMatchingLabels(root, cleanKw, matches, depth = 0)
        return matches.take(6)
    }

    private fun collectMatchingLabels(
        node: AccessibilityNodeInfo?,
        cleanKw: String,
        out: MutableSet<String>,
        depth: Int
    ) {
        if (node == null || depth > 14 || node.isPassword || out.size >= 8) return
        val raw = node.text?.toString()?.trim().orEmpty()
        if (raw.length in 2..48 && raw.lowercase().contains(cleanKw) && !node.isEditable) {
            out.add(SecretRedactor.redact(raw))
        }
        for (i in 0 until node.childCount) {
            collectMatchingLabels(node.getChild(i), cleanKw, out, depth + 1)
        }
    }

    private fun findSafeEditableNode(
        node: AccessibilityNodeInfo?,
        hintKeywords: List<String>,
        depth: Int = 0
    ): AccessibilityNodeInfo? {
        if (node == null || depth > 14) return null
        if (node.isEditable && !node.isPassword) {
            if (hintKeywords.isEmpty()) return node
            val meta = buildString {
                append(node.text?.toString().orEmpty())
                append(' ')
                append(node.contentDescription?.toString().orEmpty())
                append(' ')
                append(node.hintText?.toString().orEmpty())
                append(' ')
                append(node.viewIdResourceName.orEmpty())
            }.lowercase()
            if (hintKeywords.any { meta.contains(it) }) return node
        }
        for (i in 0 until node.childCount) {
            val found = findSafeEditableNode(node.getChild(i), hintKeywords, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun findNodeMatchingKeywords(
        node: AccessibilityNodeInfo?,
        keywords: List<String>,
        depth: Int = 0
    ): AccessibilityNodeInfo? {
        if (node == null || depth > 14 || node.isPassword) return null
        val text = node.text?.toString().orEmpty().lowercase()
        val desc = node.contentDescription?.toString().orEmpty().lowercase()
        val hint = node.hintText?.toString().orEmpty().lowercase()
        if (keywords.any { kw -> text.contains(kw) || desc.contains(kw) || hint.contains(kw) }) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findNodeMatchingKeywords(node.getChild(i), keywords, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun ascendToClickable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur = node
        var steps = 0
        while (cur != null && steps < 5) {
            if (cur.isClickable) return cur
            cur = cur.parent
            steps++
        }
        return null
    }

    fun dispatchDynamicScroll(forward: Boolean = true): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (SensitiveAppGuard.isSensitivePackage(pkg)) return false

        val scrollable = findScrollableNode(root)
        if (scrollable != null) {
            val action = if (forward) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            if (scrollable.performAction(action)) {
                return true
            }
        }
        val metrics = resources.displayMetrics
        val centerX = metrics.widthPixels * 0.5f
        val startY = if (forward) metrics.heightPixels * 0.72f else metrics.heightPixels * 0.30f
        val endY = if (forward) metrics.heightPixels * 0.28f else metrics.heightPixels * 0.72f
        val swipe = Path().apply {
            moveTo(centerX, startY)
            lineTo(centerX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(swipe, 0L, 260L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 14) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val hit = findScrollableNode(node.getChild(i), depth + 1)
            if (hit != null) return hit
        }
        return null
    }

    companion object {
        private const val TAG = "HmbAccessibility"
    }
}
