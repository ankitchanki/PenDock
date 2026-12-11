package com.pendock.service.window

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.pendock.core.action.Orientation
import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import com.pendock.core.profile.ProfileJson
import com.pendock.core.action.WidthBucket

internal class TargetWindows(private val service: AccessibilityService) {
    data class Identity(val windowId: Int, val packageName: String)

    data class Snapshot(
        val identity: Identity,
        val bounds: PixelBounds,
        val safe: PixelBounds,
        val region: Region,
        val density: Double,
        val orientation: Orientation,
    ) {
        val bucket get() = WidthBucket.fromDp(bounds.width / density)
    }

    fun focusedIdentity(): Identity? = withTarget(null) { window, root, _ -> identity(window, root) }

    fun snapshot(expectedPackage: String? = null): Snapshot? =
        withTarget(expectedPackage) { window, root, above ->
            val bounds = Rect().also(window::getBoundsInScreen)
            val safe = Rect(bounds)
            val region = Region(bounds)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // API 30: actual touchable region, including non-rectangular windows.
                window.getRegionInScreen(region)
                val manager = service.getSystemService(WindowManager::class.java)
                val metrics = manager?.maximumWindowMetrics // API 30: bounds for the built-in display.
                if (metrics != null) {
                    val screen = metrics.bounds
                    val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                    ) // API 30: stable system bars, taskbar, and cutout insets.
                    // Rect.inset(left, top, right, bottom) requires API 31.
                    val display = Rect(
                        screen.left + insets.left, screen.top + insets.top,
                        screen.right - insets.right, screen.bottom - insets.bottom,
                    )
                    if (!safe.intersect(display)) return@withTarget null
                }
            }
            for (cover in above) {
                if (cover.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && ownedByPenDock(cover)) continue
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    // API 30: subtract the shape of each window layered over the target.
                    val covered = Region().also(cover::getRegionInScreen)
                    region.op(covered, Region.Op.DIFFERENCE)
                } else {
                    val covered = Rect().also(cover::getBoundsInScreen)
                    region.op(covered, Region.Op.DIFFERENCE)
                }
            }
            if (bounds.isEmpty || safe.isEmpty || region.isEmpty) return@withTarget null
            val orientation = if (service.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                Orientation.LANDSCAPE
            } else {
                Orientation.PORTRAIT
            }
            Snapshot(
                identity(window, root) ?: return@withTarget null,
                bounds.toPixels(),
                safe.toPixels(),
                region,
                service.resources.displayMetrics.density.toDouble(),
                orientation,
            )
        }

    /** A visible toolbar may follow a bounds event without retrieving any accessibility node. */
    fun boundsOf(windowId: Int): PixelBounds? {
        val windows = service.windows
        try {
            val window = windows.firstOrNull {
                it.id == windowId && it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode
            } ?: return null
            val bounds = Rect().also(window::getBoundsInScreen)
            return if (bounds.isEmpty) null else bounds.toPixels()
        } finally {
            windows.forEach { it.release() }
        }
    }

    fun inputMethodBounds(): PixelBounds? {
        val windows = service.windows
        try {
            val ime = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ?: return null
            val bounds = Rect().also(ime::getBoundsInScreen)
            return if (bounds.isEmpty) null else bounds.toPixels()
        } finally {
            windows.forEach { it.release() }
        }
    }

    fun <T> withVerifiedRoot(expected: Identity, block: (AccessibilityNodeInfo) -> T): T? =
        withTarget(expected.packageName) { window, root, _ ->
            if (identity(window, root) == expected) block(root) else null
        }

    fun resourceIdAt(expected: Identity, point: PixelPoint): String? =
        withVerifiedRoot(expected) { root ->
            val nodes = ArrayList<AccessibilityNodeInfo>()
            val bounds = Rect()
            nodes += root
            var lastMatch: String? = null
            try {
                var index = 0
                while (index < nodes.size) {
                    val node = nodes[index++]
                    if (node.packageName?.toString() != expected.packageName || node.windowId != expected.windowId ||
                        !node.isVisibleToUser || node.isPassword || node.isEditable || node.isProtectedAccessibilityData()
                    ) continue
                    node.getBoundsInScreen(bounds)
                    if (!bounds.contains(point.x, point.y)) continue
                    node.viewIdResourceName?.takeIf {
                        it.startsWith(expected.packageName + ":id/") && ProfileJson.isViewId(it)
                    }?.let { lastMatch = it }
                    for (child in 0 until minOf(node.childCount, 600 - nodes.size)) {
                        node.getChild(child)?.let(nodes::add)
                    }
                }
                lastMatch
            } finally {
                for (index in 1 until nodes.size) nodes[index].release()
            }
        }

    private fun <T> withTarget(
        expectedPackage: String?,
        block: (AccessibilityWindowInfo, AccessibilityNodeInfo, List<AccessibilityWindowInfo>) -> T?,
    ): T? {
        // getWindows() describes the default display. This phase targets the built-in display.
        val windows = service.windows
        try {
            val focused = windows.firstOrNull { it.isFocused }
            val selected = focused?.takeUnless { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
                it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
                ?: windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && (it.isFocused || it.isActive) }
                ?: return null
            if (selected.type != AccessibilityWindowInfo.TYPE_APPLICATION || selected.isInPictureInPictureMode) {
                return null
            }
            val root = selected.root ?: return null
            try {
                if (root.isProtectedAccessibilityData()) return null
                val identity = identity(selected, root) ?: return null
                if (identity.packageName in IGNORED || identity.packageName == service.packageName ||
                    (expectedPackage != null && identity.packageName != expectedPackage)
                ) {
                    return null
                }
                return block(selected, root, windows.takeWhile { it !== selected })
            } finally {
                root.release()
            }
        } finally {
            windows.forEach { it.release() }
        }
    }

    private fun ownedByPenDock(window: AccessibilityWindowInfo): Boolean {
        val root = window.root ?: return false
        return try {
            root.packageName?.toString() == service.packageName
        } finally {
            root.release()
        }
    }

    private fun identity(window: AccessibilityWindowInfo, root: AccessibilityNodeInfo): Identity? {
        val packageName = root.packageName?.toString() ?: return null
        return Identity(window.id, packageName)
    }

    private fun Rect.toPixels() = PixelBounds(left, top, right, bottom)

    private companion object {
        val IGNORED = setOf("android", "com.android.systemui")
    }
}

@Suppress("DEPRECATION")
internal fun AccessibilityNodeInfo.release() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recycle() // API 33: node pooling was removed.
}

@Suppress("DEPRECATION")
private fun AccessibilityWindowInfo.release() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recycle() // API 33: window pooling was removed.
}

internal fun AccessibilityNodeInfo.isProtectedAccessibilityData(): Boolean =
    // API 34: a sensitive accessibility node can expose fewer fields and actions to this service.
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && isAccessibilityDataSensitive
