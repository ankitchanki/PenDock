package com.pendock.service.overlay

import android.animation.ValueAnimator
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
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val PEN_WHEEL_SIZE_DP = 236
internal const val PEN_WHEEL_COLOR_SLOTS = 5
private const val SWATCH_SPACING = 36f

internal fun wheelAngleDelta(from: Double, to: Double): Double = (to - from + 540.0) % 360.0 - 180.0

internal fun wheelColorSlot(index: Int, first: Int, count: Int, offset: Float): Float {
    val slot = Math.floorMod(index - first, count)
    return (if (offset > 0 && slot == count - 1) -1 else slot) + offset / SWATCH_SPACING
}

internal class PenWheel(
    context: Context,
    private val pen: View,
    private val commands: List<View?>,
    private val colors: List<View>,
) : FrameLayout(context) {
    private data class Press(val x: Float, val y: Float, val angle: Double)

    private var firstColor = 0
    private var press: Press? = null
    private var offset = 0f
    private var settling: ValueAnimator? = null
    private val visibleSlots = minOf(colors.size, PEN_WHEEL_COLOR_SLOTS)
    private val scrollable get() = colors.size > PEN_WHEEL_COLOR_SLOTS
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x305ac4b2
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setWillNotDraw(false)
        addView(pen, square(68))
        colors.forEach { addView(it, square(48)) }
        commands.forEach { it?.let { command -> addView(command, square(48)) } }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (colors.isEmpty()) return
        val center = width / 2f
        val radius = width * 0.37f
        canvas.drawArc(center - radius, center - radius, center + radius, center + radius, 193f, 154f, false, track)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val center = width / 2.0
        val radius = width * 0.37
        place(pen, center, center)
        colors.forEach { place(it, center, center) }
        positionColors()
        commands.forEachIndexed { index, view -> view?.let { placeOnRing(it, center, radius, 156.0 - index * 33.0) } }
    }

    private fun positionColors() {
        val radius = width * 0.37
        colors.forEachIndexed { index, view ->
            val slot = wheelColorSlot(index, firstColor, colors.size, offset)
            val opacity = (2 * min(slot + 0.5f, visibleSlots - 0.5f - slot)).coerceIn(0f, 1f)
            view.visibility = if (opacity > 0f) View.VISIBLE else View.INVISIBLE
            if (opacity > 0f) {
                val angle = Math.toRadians(-90.0 + (slot - (visibleSlots - 1) / 2.0) * SWATCH_SPACING)
                view.translationX = (radius * cos(angle)).toFloat()
                view.translationY = (radius * sin(angle)).toFloat()
                view.alpha = opacity
            }
        }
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
                if (press != null) settling?.cancel()
            }
            MotionEvent.ACTION_MOVE -> {
                val start = press ?: return false
                if (hypot(event.x - start.x, event.y - start.y) > ViewConfiguration.get(context).scaledTouchSlop) return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_DOWN -> if (press != null) finishSwipe()
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val previous = press ?: return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val next = sample(event)
                setOffset(firstColor, offset + wheelAngleDelta(previous.angle, next.angle).toFloat())
                if (event.actionMasked == MotionEvent.ACTION_UP) finishSwipe() else press = next
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> finishSwipe()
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
        animateOffset(-steps * SWATCH_SPACING)
        return true
    }

    private fun finishSwipe() {
        press = null
        animateOffset((offset / SWATCH_SPACING).roundToInt() * SWATCH_SPACING)
    }

    private fun setOffset(first: Int, degrees: Float) {
        val steps = (degrees / SWATCH_SPACING).toInt()
        firstColor = Math.floorMod(first - steps, colors.size)
        offset = degrees - steps * SWATCH_SPACING
        positionColors()
    }

    private fun animateOffset(destination: Float) {
        settling?.cancel()
        if (destination == offset) return
        val first = firstColor
        if (!ValueAnimator.areAnimatorsEnabled()) return setOffset(first, destination)
        settling = ValueAnimator.ofFloat(offset, destination).apply {
            duration = 170L
            interpolator = PaletteMotion.settle
            addUpdateListener { setOffset(first, it.animatedValue as Float) }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        settling?.cancel()
        super.onDetachedFromWindow()
    }

    private fun sample(event: MotionEvent): Press = Press(event.x, event.y,
        Math.toDegrees(atan2((event.y - height / 2.0), (event.x - width / 2.0))))

    private fun square(dp: Int): LayoutParams {
        val size = (dp * resources.displayMetrics.density).roundToInt()
        return LayoutParams(size, size)
    }

}
