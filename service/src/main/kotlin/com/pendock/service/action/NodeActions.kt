package com.pendock.service.action

import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.pendock.core.action.NodeSelector
import com.pendock.service.window.TargetWindows
import com.pendock.service.window.release
import com.pendock.service.window.isProtectedAccessibilityData
import java.text.Collator
import java.util.Locale

internal object NodeActions {
    fun click(root: AccessibilityNodeInfo, selector: NodeSelector, locale: Locale): Boolean {
        val textCompare = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        val matches = Array(3) { mutableListOf<AccessibilityNodeInfo>() }
        return withNodes(root) { nodes ->
            for (node in nodes) {
                if (node.windowId != root.windowId || node.packageName != root.packageName ||
                    !node.isVisibleToUser || !node.isEnabled || node.isPassword || node.isEditable || node.isProtectedAccessibilityData()
                ) continue
                when {
                    selector.viewId != null && node.viewIdResourceName == selector.viewId -> matches[0] += node
                    selector.descriptions.isNotEmpty() && matchesLabel(selector.descriptions, node.contentDescription, textCompare) -> matches[1] += node
                    selector.labels.isNotEmpty() && matchesLabel(selector.labels, node.text, textCompare) -> matches[2] += node
                }
            }
            matches.any { group -> group.any { node -> clickNearest(node, root.windowId, root.packageName) } }
        }
    }

    fun scroll(
        root: AccessibilityNodeInfo,
        target: TargetWindows.Snapshot,
        down: Boolean,
        fraction: Float? = null,
    ): Boolean = withNodes(root) { nodes ->
        if (fraction != null && Build.VERSION.SDK_INT < 35) return@withNodes false
        val directional = if (down) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
            else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
        val relative = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        val arguments = if (fraction != null && Build.VERSION.SDK_INT >= 35) Bundle().apply {
            putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_SCROLL_AMOUNT_FLOAT, fraction) // API 35.
        } else null
        val safe = target.safe
        nodes.asSequence()
            .filter { it.windowId == root.windowId && it.packageName == root.packageName }
            .filter { it.isVisibleToUser && it.isEnabled && it.isScrollable && !it.isPassword &&
                !it.isEditable && !it.isProtectedAccessibilityData() }
            .filter { fraction == null || (Build.VERSION.SDK_INT >= 35 && it.isGranularScrollingSupported) } // API 35.
            .mapNotNull { node ->
                val actions = node.actionList.map { it.id }
                val action = when {
                    directional in actions -> directional
                    relative in actions -> relative
                    else -> return@mapNotNull null
                }
                val bounds = Rect().also(node::getBoundsInScreen)
                if (!bounds.intersect(safe.left, safe.top, safe.right, safe.bottom) || target.region.quickReject(bounds)) {
                    return@mapNotNull null
                }
                Triple(node, action, bounds.width().toLong() * bounds.height())
            }
            .maxByOrNull { it.third }
            ?.let { (node, action) -> node.performAction(action, arguments) } == true
    }

    private fun matchesLabel(candidates: List<String>, value: CharSequence?, compare: Collator): Boolean =
        value != null && candidates.any { candidate -> compare.compare(candidate, value.toString()) == 0 }

    private fun clickNearest(node: AccessibilityNodeInfo, windowId: Int, packageName: CharSequence?): Boolean {
        var candidate: AccessibilityNodeInfo? = node
        try {
            repeat(MAX_ANCESTORS) {
                val current = candidate ?: return false
                if (current.windowId != windowId || current.packageName != packageName ||
                    !current.isVisibleToUser || !current.isEnabled || current.isPassword || current.isEditable ||
                    current.isProtectedAccessibilityData()
                ) return false
                if (current.isClickable) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                val parent = current.parent
                if (current !== node) current.release()
                candidate = parent
            }
            return false
        } finally {
            candidate?.takeUnless { it === node }?.release()
        }
    }

    private fun <T> withNodes(
        root: AccessibilityNodeInfo,
        evaluate: (List<AccessibilityNodeInfo>) -> T,
    ): T {
        val nodes = mutableListOf(root)
        try {
            var index = 0
            while (index < nodes.size && nodes.size < MAX_NODES) {
                val node = nodes[index++]
                if (node.isProtectedAccessibilityData()) continue
                for (childIndex in 0 until node.childCount) {
                    if (nodes.size >= MAX_NODES) break
                    node.getChild(childIndex)?.let(nodes::add)
                }
            }
            return evaluate(nodes)
        } finally {
            for (index in 1 until nodes.size) nodes[index].release()
        }
    }

    private const val MAX_NODES = 600
    private const val MAX_ANCESTORS = 20
}
