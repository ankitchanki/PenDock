package com.pendock.service.overlay

import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import com.pendock.core.action.PixelBounds

/** Screen coordinates and stable usable bounds on the built-in display. */
internal data class OverlayScreen(val display: PixelBounds, val safe: PixelBounds) {
    companion object {
        @Suppress("DEPRECATION")
        fun read(manager: WindowManager, attachedView: View?): OverlayScreen? {
            val bounds: Rect
            val insetLeft: Int
            val insetTop: Int
            val insetRight: Int
            val insetBottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // API 30: use display metrics and visible system bars, including the tablet taskbar.
                val metrics = manager.maximumWindowMetrics
                bounds = Rect(metrics.bounds)
                val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout())
                val bars = (attachedView?.rootWindowInsets ?: metrics.windowInsets)
                    .getInsets(WindowInsets.Type.systemBars())
                insetLeft = maxOf(insets.left, bars.left)
                insetTop = maxOf(insets.top, bars.top)
                insetRight = maxOf(insets.right, bars.right)
                insetBottom = maxOf(insets.bottom, bars.bottom)
            } else {
                val size = android.graphics.Point()
                manager.defaultDisplay.getRealSize(size)
                bounds = Rect(0, 0, size.x, size.y)
                val insets = attachedView?.rootWindowInsets
                val cutout = insets?.displayCutout
                insetLeft = maxOf(insets?.systemWindowInsetLeft ?: 0, cutout?.safeInsetLeft ?: 0)
                insetTop = maxOf(insets?.systemWindowInsetTop ?: 0, cutout?.safeInsetTop ?: 0)
                insetRight = maxOf(insets?.systemWindowInsetRight ?: 0, cutout?.safeInsetRight ?: 0)
                insetBottom = maxOf(insets?.systemWindowInsetBottom ?: 0, cutout?.safeInsetBottom ?: 0)
            }
            if (bounds.isEmpty) return null
            // The four-argument Rect.inset overload is not public until API 31.
            val safe = Rect(
                bounds.left + insetLeft, bounds.top + insetTop,
                bounds.right - insetRight, bounds.bottom - insetBottom,
            )
            if (safe.isEmpty) return null
            return OverlayScreen(bounds.pixelBounds(), safe.pixelBounds())
        }

        private fun Rect.pixelBounds() = PixelBounds(left, top, right, bottom)
    }
}
