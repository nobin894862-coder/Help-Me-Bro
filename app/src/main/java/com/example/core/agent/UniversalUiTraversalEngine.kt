package com.example.core.agent

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import java.util.Locale

enum class SemanticRole {
    BUTTON,
    TEXT_INPUT,
    LIST_CONTAINER,
    SCROLLABLE,
    MODAL_DIALOG,
    LINK_OR_TAB,
    TEXT_LABEL
}

data class NormalizedBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
    val isVisibleOnScreen: Boolean get() = width > 2 && height > 2 && right > 0 && bottom > 0
}

data class SemanticUiElement(
    val semanticId: String,
    val label: String,
    val role: SemanticRole,
    val bounds: NormalizedBounds,
    val isClickable: Boolean,
    val isScrollable: Boolean,
    val isEditable: Boolean,
    val isEnabled: Boolean,
    val depth: Int
)

data class SemanticScreenModel(
    val packageName: String,
    val windowSignature: String,
    val hasModalPrompt: Boolean,
    val scrollableCount: Int,
    val elements: List<SemanticUiElement>,
    val navigationChangedFromPrevious: Boolean,
    val capturedAtMs: Long = System.currentTimeMillis()
)

/**
 * Universe-Agnostic Dynamic UI Traversal Engine:
 * Identifies interactive screen elements via visual bounds, semantic roles, clickability,
 * scrollability, and modal dialog structure rather than relying on static view resource IDs.
 */
object UniversalUiTraversalEngine {

    private val MODAL_KEYWORDS = listOf(
        "alertdialog", "dialog", "bottomsheet", "allow", "confirm", "cancel",
        "ok", "permission", "অনুমতি", "নিশ্চিত", "বাতিল", "সতর্কতা"
    )

    fun traverse(
        root: AccessibilityNodeInfo?,
        packageHint: String = "",
        previousSignature: String = ""
    ): SemanticScreenModel {
        if (root == null) {
            return SemanticScreenModel(
                packageName = packageHint,
                windowSignature = "",
                hasModalPrompt = false,
                scrollableCount = 0,
                elements = emptyList(),
                navigationChangedFromPrevious = false
            )
        }

        val pkg = root.packageName?.toString().orEmpty().ifBlank { packageHint }
        if (SensitiveAppGuard.isSensitivePackage(pkg)) {
            return SemanticScreenModel(
                packageName = pkg,
                windowSignature = "BLOCKED_SENSITIVE_APP",
                hasModalPrompt = false,
                scrollableCount = 0,
                elements = emptyList(),
                navigationChangedFromPrevious = false
            )
        }

        val elements = mutableListOf<SemanticUiElement>()
        var hasModal = false
        var scrollableCount = 0

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 16 || elements.size >= 120) return
            if (node.isPassword) return

            val className = node.className?.toString().orEmpty().lowercase(Locale.ROOT)
            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
            val safeLabel = SecretRedactor.redact(rawText.ifBlank { rawDesc })

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val bounds = NormalizedBounds(rect.left, rect.top, rect.right, rect.bottom)

            val role = classifyRole(className, node, safeLabel)
            if (role == SemanticRole.MODAL_DIALOG || MODAL_KEYWORDS.any { className.contains(it) }) {
                hasModal = true
            }
            if (node.isScrollable || role == SemanticRole.SCROLLABLE || role == SemanticRole.LIST_CONTAINER) {
                scrollableCount++
            }

            if (safeLabel.isNotBlank() || node.isClickable || node.isScrollable || node.isEditable) {
                val semanticKey = "${role.name}_${bounds.left}_${bounds.top}_${safeLabel.take(24)}"
                elements.add(
                    SemanticUiElement(
                        semanticId = semanticKey,
                        label = safeLabel,
                        role = role,
                        bounds = bounds,
                        isClickable = node.isClickable,
                        isScrollable = node.isScrollable,
                        isEditable = node.isEditable,
                        isEnabled = node.isEnabled,
                        depth = depth
                    )
                )
            }

            for (i in 0 until node.childCount) {
                visit(node.getChild(i), depth + 1)
            }
        }

        visit(root, 0)

        if (!hasModal) {
            val topLabels = elements.map { it.label.lowercase(Locale.ROOT) }
            val hasPositive = topLabels.any { l -> l == "ok" || l == "allow" || l == "confirm" || l.contains("নিশ্চিত") }
            val hasNegative = topLabels.any { l -> l == "cancel" || l == "deny" || l.contains("বাতিল") }
            if (hasPositive && hasNegative && elements.size <= 35) {
                hasModal = true
            }
        }

        val signature = buildSignature(pkg, elements)
        val navChanged = previousSignature.isNotBlank() && signature.isNotBlank() && previousSignature != signature

        return SemanticScreenModel(
            packageName = pkg,
            windowSignature = signature,
            hasModalPrompt = hasModal,
            scrollableCount = scrollableCount,
            elements = elements,
            navigationChangedFromPrevious = navChanged
        )
    }

    fun buildModelFromElements(
        packageName: String,
        elements: List<SemanticUiElement>,
        previousSignature: String = "",
        hasModalPrompt: Boolean = false
    ): SemanticScreenModel {
        if (SensitiveAppGuard.isSensitivePackage(packageName)) {
            return SemanticScreenModel(
                packageName = packageName,
                windowSignature = "BLOCKED_SENSITIVE_APP",
                hasModalPrompt = false,
                scrollableCount = 0,
                elements = emptyList(),
                navigationChangedFromPrevious = false
            )
        }
        val redacted = elements.map { it.copy(label = SecretRedactor.redact(it.label)) }
        val signature = buildSignature(packageName, redacted)
        val scrollableCount = redacted.count { it.isScrollable || it.role == SemanticRole.LIST_CONTAINER || it.role == SemanticRole.SCROLLABLE }
        return SemanticScreenModel(
            packageName = packageName,
            windowSignature = signature,
            hasModalPrompt = hasModalPrompt,
            scrollableCount = scrollableCount,
            elements = redacted,
            navigationChangedFromPrevious = previousSignature.isNotBlank() && signature != previousSignature
        )
    }

    fun findBestMatchingElement(
        model: SemanticScreenModel,
        query: String,
        preferredRole: SemanticRole? = null
    ): SemanticUiElement? {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isBlank()) return null
        val tokens = needle.split(Regex("\\s+")).filter { it.length >= 2 }

        return model.elements
            .asSequence()
            .filter { it.isEnabled && it.bounds.isVisibleOnScreen && it.label.isNotBlank() }
            .map { el ->
                val hay = el.label.lowercase(Locale.ROOT)
                var score = 0
                if (hay == needle) score += 100
                else if (hay.contains(needle)) score += 65
                else {
                    val matchedTokens = tokens.count { hay.contains(it) }
                    score += matchedTokens * 22
                }
                if (el.isClickable) score += 18
                if (preferredRole != null && el.role == preferredRole) score += 15
                if (el.role == SemanticRole.BUTTON) score += 10
                el to score
            }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
    }

    fun findPrimaryScrollable(model: SemanticScreenModel): SemanticUiElement? {
        return model.elements.firstOrNull {
            (it.isScrollable || it.role == SemanticRole.LIST_CONTAINER || it.role == SemanticRole.SCROLLABLE) &&
                it.bounds.isVisibleOnScreen
        }
    }

    fun buildAiSummaryLines(model: SemanticScreenModel, maxItems: Int = 24): List<String> {
        if (model.elements.isEmpty()) return emptyList()
        val header = buildList {
            if (model.hasModalPrompt) add("[MODAL_PROMPT_ACTIVE]")
            if (model.navigationChangedFromPrevious) add("[NAVIGATION_CHANGED]")
            if (model.scrollableCount > 0) add("[SCROLLABLE_CONTAINERS:${model.scrollableCount}]")
        }
        val items = model.elements
            .filter { it.label.isNotBlank() && it.bounds.isVisibleOnScreen }
            .distinctBy { "${it.role.name}:${it.label}" }
            .take(maxItems)
            .map { el ->
                "[${el.role.name} @ ${el.bounds.centerX.toInt()},${el.bounds.centerY.toInt()}] ${el.label}"
            }
        return header + items
    }

    private fun classifyRole(
        className: String,
        node: AccessibilityNodeInfo,
        label: String
    ): SemanticRole {
        return when {
            className.contains("dialog") || className.contains("sheet") -> SemanticRole.MODAL_DIALOG
            node.isEditable || className.contains("edittext") -> SemanticRole.TEXT_INPUT
            className.contains("recyclerview") || className.contains("listview") -> SemanticRole.LIST_CONTAINER
            node.isScrollable || className.contains("scrollview") || className.contains("viewpager") -> SemanticRole.SCROLLABLE
            className.contains("button") || (node.isClickable && label.length <= 42) -> SemanticRole.BUTTON
            className.contains("tab") || (node.isClickable && label.isNotBlank()) -> SemanticRole.LINK_OR_TAB
            else -> SemanticRole.TEXT_LABEL
        }
    }

    private fun buildSignature(pkg: String, elements: List<SemanticUiElement>): String {
        val digest = elements
            .filter { it.label.isNotBlank() }
            .take(10)
            .joinToString("|") { "${it.role.ordinal}:${it.label.take(20)}" }
        return "$pkg::$digest"
    }
}
