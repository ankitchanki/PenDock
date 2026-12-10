package com.pendock.service.overlay

import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.pendock.core.action.PixelBounds

internal class OverlayWindow(
    private val manager: WindowManager,
    val view: View,
    title: CharSequence,
    private val watchesOutsideTouch: Boolean = false,
    private val passive: Boolean = false,
) {
    private var attached = false
    private var touchable = !passive
    private val params = WindowManager.LayoutParams(
        1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags(), PixelFormat.TRANSLUCENT,
    ).apply {
        @Suppress("RtlHardcoded")
        gravity = Gravity.TOP or Gravity.LEFT // Placement is calculated in physical display coordinates.
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setFitInsetsTypes(0) // API 30: safe insets are applied by OverlayScreen.
        }
        setTitle(title)
    }

    fun place(bounds: PixelBounds, display: PixelBounds): Boolean {
        val x = bounds.left - display.left
        val y = bounds.top - display.top
        if (attached && params.x == x && params.y == y && params.width == bounds.width &&
            params.height == bounds.height
        ) return true
        params.x = x
        params.y = y
        params.width = bounds.width
        params.height = bounds.height
        return try {
            if (attached) manager.updateViewLayout(view, params) else manager.addView(view, params)
            attached = true
            true
        } catch (_: WindowManager.BadTokenException) {
            remove()
            false
        } catch (_: WindowManager.InvalidDisplayException) {
            remove()
            false
        } catch (_: SecurityException) {
            remove()
            false
        } catch (_: IllegalArgumentException) {
            remove()
            false
        }
    }

    fun setTouchable(enabled: Boolean) {
        if (passive || touchable == enabled) return
        touchable = enabled
        params.flags = flags()
        if (attached) {
            try {
                manager.updateViewLayout(view, params)
            } catch (_: IllegalArgumentException) {
                remove()
            } catch (_: SecurityException) {
                remove()
            }
        }
    }

    fun remove() {
        if (!attached) return
        attached = false
        try {
            manager.removeViewImmediate(view)
        } catch (_: IllegalArgumentException) {
            // Android may have already removed this window while disconnecting the service.
        }
    }

    private fun flags(): Int {
        val base = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!touchable) return base or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return if (watchesOutsideTouch) base or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else base
    }
}
