package com.pendock.service.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val PEN_WHEEL_SIZE_DP = 236
internal const val PEN_WHEEL_COLOR_SLOTS = 5

internal fun wheelAngleDelta(from: Double, to: Double): Double = (to - from + 540.0) % 360.0 - 180.0

internal class PenWheel(
    context: Context,
    private val pen: View,
    private val commands: List<View>,
    private val colorCount: Int,
    private val swatches: (Int) -> List<View>,
) : FrameLayout(context) {
    private data class Press(val x: Float, val y: Float, val angle: Double)

    private var colors = emptyList<View>()
    private var firstColor = 0
    private var press: Press? = null
    private var remainingDegrees = 0.0
    private val scrollable get() = colorCount > PEN_WHEEL_COLOR_SLOTS
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x305ac4b2
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setWillNotDraw(false)
        addView(pen, square(68))
        displayColors()
        commands.forEach { addView(it, square(48)) }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (colorCount == 0) return
        val center = width / 2f
        val radius = width * 0.37f
        canvas.drawArc(center - radius, center - radius, center + radius, center + radius, 193f, 154f, false, track)
    }

    private fun displayColors() {
        colors.forEach(::removeView)
        colors = swatches(firstColor)
        colors.forEachIndexed { index, view -> addView(view, index + 1, square(48)) }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val center = width / 2.0
        val radius = width * 0.37
        place(pen, center, center)
        colors.forEachIndexed { index, view ->
            val degrees = -90.0 + (index - (colors.size - 1) / 2.0) * 36.0
            placeOnRing(view, center, radius, degrees)
        }
        commands.forEachIndexed { index, view -> placeOnRing(view, center, radius, 154.0 - index * 42.5) }
    }

    private fun placeOnRing(view: View, center: Double, radius: Double, degrees: Double) {
        val angle = Math.toRadians(degrees)
        place(view, center + radius * cos(angle), center + radius * sin(angle))
    }

    private fun place(view: View, x: Double, y: Double) {
        val left = (x - view.measuredWidth / 2.0).roundToInt()
        val top = (y - view.measuredHeight / 2.0).roundToInt()
        view.layout(left, top, left + view.measuredWidth, top + view.measuredHeight)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val start = sample(event)
                press = start.takeIf { scrollable && it.y < height / 2f &&
                    hypot(it.x - width / 2f, it.y - height / 2f) > width * 0.24 }
                remainingDegrees = 0.0
            }
            MotionEvent.ACTION_MOVE -> {
                val start = press ?: return false
                if (hypot(event.x - start.x, event.y - start.y) > ViewConfiguration.get(context).scaledTouchSlop) return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_DOWN -> press = null
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val previous = press ?: return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val next = sample(event)
                remainingDegrees += wheelAngleDelta(previous.angle, next.angle)
                val steps = (remainingDegrees / DEGREES_PER_STEP).toInt()
                if (steps != 0) {
                    remainingDegrees -= steps * DEGREES_PER_STEP
                    scrollBySwatches(-steps)
                }
                press = next.takeUnless { event.actionMasked == MotionEvent.ACTION_UP }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> press = null
        }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isScrollable = scrollable
        if (scrollable) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> scrollBySwatches(1)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> scrollBySwatches(-1)
        else -> super.performAccessibilityAction(action, arguments)
    }

    private fun scrollBySwatches(steps: Int): Boolean {
        if (!scrollable) return false
        firstColor = Math.floorMod(firstColor + steps, colorCount)
        displayColors()
        return true
    }

    private fun sample(event: MotionEvent): Press = Press(event.x, event.y,
        Math.toDegrees(atan2((event.y - height / 2.0), (event.x - width / 2.0))))

    private fun square(dp: Int): LayoutParams {
        val size = (dp * resources.displayMetrics.density).roundToInt()
        return LayoutParams(size, size)
    }

    private companion object {
        const val DEGREES_PER_STEP = 32.0
    }
}
