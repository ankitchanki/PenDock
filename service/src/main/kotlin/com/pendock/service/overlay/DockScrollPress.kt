package com.pendock.service.overlay

import android.os.SystemClock
import com.pendock.service.input.Deadlines
import com.pendock.service.window.TargetWindows
import kotlin.math.abs

internal class DockScrollPress(
    private val deadlines: Deadlines,
    private val target: () -> TargetWindows.Identity?,
    private val dp: (Int) -> Int,
    private val liveStep: (Boolean, TargetWindows.Identity, Float) -> Boolean,
    private val finalStep: (Boolean, TargetWindows.Identity, Float) -> Unit,
    private val onInteraction: () -> Unit,
) : ScrollTouch {
    private data class Press(
        val target: TargetWindows.Identity,
        val initialDown: Boolean,
        val initialY: Float,
        var y: Float = initialY,
        var lastStep: Boolean? = null,
        var blockedDirection: Boolean? = null,
    )

    private var press: Press? = null
    val active: Boolean get() = press != null

    override fun start(down: Boolean, y: Float) {
        cancel()
        val window = target() ?: return
        press = Press(window, down, y)
        onInteraction()
        deadlines.set(this, SystemClock.uptimeMillis() + SCROLL_HOLD_MS, ::repeat)
    }

    override fun move(y: Float) {
        val current = press ?: return
        current.y = y
        if (current.blockedDirection != null && current.blockedDirection != current.down()) {
            current.blockedDirection = null
            deadlines.set(this, SystemClock.uptimeMillis(), ::repeat)
        }
    }

    override fun release(y: Float, held: Boolean) {
        val current = press ?: return
        current.y = y
        val down = current.down()
        cancel()
        if (current.target == target() && current.lastStep != down) {
            val dragFraction = abs(y - current.initialY) / dp(300).coerceAtLeast(1)
            finalStep(down, current.target, dragFraction.coerceIn(if (held) 0.14f else 0.10f, 0.36f))
        }
    }

    override fun cancel() {
        deadlines.remove(this)
        if (press == null) return
        press = null
        onInteraction()
    }

    private fun repeat() {
        val current = press ?: return
        if (current.target != target()) return cancel()
        val down = current.down()
        if (liveStep(down, current.target, 0.10f)) {
            current.lastStep = down
            deadlines.set(this, SystemClock.uptimeMillis() + 220L, ::repeat)
        } else {
            current.blockedDirection = down
        }
    }

    private fun Press.down(): Boolean = when {
        y - initialY > dp(12) -> true
        initialY - y > dp(12) -> false
        else -> initialDown
    }
}
