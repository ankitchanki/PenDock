package com.pendock.service.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.FrameLayout
import com.pendock.core.action.PixelPoint
import com.pendock.service.R
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val CAPSULE_COLOR = 0xe61e1e1e.toInt()
private const val OUTLINE_COLOR = 0x42ffffff
internal const val RIPPLE_MS = 300L

internal class EdgePill(
    context: Context,
    private val recognizerEdge: (Boolean, Long) -> Unit,
    private val cancelPress: () -> Unit,
    private val beginDrag: () -> Unit,
    private val moveDrag: (PixelPoint) -> Unit,
    private val finishDrag: (Boolean) -> Unit,
    private val openWithAccessibility: () -> Unit,
    private val adjustAlongEdge: (Float) -> Unit,
    private val touched: (Boolean) -> Unit,
    private val interaction: () -> Unit,
) : View(context) {
    var edge: DockEdge = DockEdge.RIGHT
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = requireNotNull(context.getDrawable(R.drawable.ic_overlay_pen)).mutate()
    var floatingHandle = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    var compact = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val density get() = resources.displayMetrics.density
    private val slop get() = ViewConfiguration.get(context).scaledTouchSlop
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var initialX = 0f
    private var initialY = 0f
    private var touchStarted = 0L
    private var dragging = false
    private var reportingPhysicalClick = false

    init {
        isFocusable = true
        isClickable = true
        contentDescription = context.getString(R.string.overlay_open)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val vertical = edge == DockEdge.LEFT || edge == DockEdge.RIGHT
        val short = (if (compact) 16 else 26) * density
        val long = (if (compact) 30 else 40) * density
        val near = 4 * density
        val w = if (vertical) short else long
        val h = if (vertical) long else short
        val left = when (edge) {
            DockEdge.LEFT -> near
            DockEdge.RIGHT -> width - w - near
            DockEdge.TOP, DockEdge.BOTTOM -> (width - w) / 2
        }
        val top = if (floatingHandle) (height - h) / 2 else when (edge) {
            DockEdge.TOP -> near
            DockEdge.BOTTOM -> height - h - near
            DockEdge.LEFT, DockEdge.RIGHT -> (height - h) / 2
        }
        paint.color = if (isPressed || isFocused || dragging) CAPSULE_COLOR else 0xd91e1e1e.toInt()
        canvas.drawRoundRect(left, top, left + w, top + h, short / 2, short / 2, paint)
        paint.color = if (isFocused) Color.WHITE else OUTLINE_COLOR
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        canvas.drawRoundRect(left, top, left + w, top + h, short / 2, short / 2, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xddffffff.toInt()
        val cx = left + w / 2
        val cy = top + h / 2
        if (!compact) {
            val half = 9 * density
            glyph.setBounds((cx - half).roundToInt(), (cy - half).roundToInt(), (cx + half).roundToInt(), (cy + half).roundToInt())
            glyph.draw(canvas)
        } else for (dot in -1..1) {
            val offset = dot * 5 * density
            canvas.drawCircle(if (vertical) cx else cx + offset, if (vertical) cy + offset else cy, density, paint)
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointer = event.getPointerId(0)
                initialX = event.rawX
                initialY = event.rawY
                touchStarted = event.eventTime
                isPressed = true
                val tool = event.getToolType(0)
                touched(tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER)
                interaction()
                recognizerEdge(true, event.eventTime)
            }

            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index < 0) return true
                val x = event.getRawX(index)
                val y = event.getRawY(index)
                if (!dragging && hypot(x - initialX, y - initialY) > slop) {
                    dragging = true
                    cancelPress()
                    beginDrag()
                }
                if (dragging) moveDrag(PixelPoint(x.roundToInt(), y.roundToInt()))
            }

            MotionEvent.ACTION_UP -> {
                if (pointer == event.getPointerId(event.actionIndex)) {
                    if (dragging) {
                        finishDrag(true)
                    } else {
                        recognizerEdge(false, event.eventTime)
                        if (event.eventTime - touchStarted < ViewConfiguration.getLongPressTimeout()) {
                            reportingPhysicalClick = true
                            try {
                                performClick()
                            } finally {
                                reportingPhysicalClick = false
                            }
                        }
                    }
                }
                clearTouch()
            }

            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> abandonTouch()
        }
        return true
    }

    fun abandonTouch() {
        if (pointer == MotionEvent.INVALID_POINTER_ID) return
        if (dragging) finishDrag(false) else cancelPress()
        clearTouch()
    }

    private fun clearTouch() {
        pointer = MotionEvent.INVALID_POINTER_ID
        dragging = false
        isPressed = false
        invalidate()
        interaction()
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (!reportingPhysicalClick) openWithAccessibility()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Button::class.java.name
        info.isScrollable = true
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean =
        when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> {
                adjustAlongEdge(-0.1f)
                true
            }
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> {
                adjustAlongEdge(0.1f)
                true
            }
            else -> super.performAccessibilityAction(action, arguments)
        }
}

internal data class OverlayTool(
    val icon: Int,
    val label: Int,
    val swatch: Int? = null,
    val scrollDown: Boolean? = null,
    val hold: ((View) -> Unit)? = null,
    val iconSizeDp: Int = 22,
    val clickedView: ((View) -> Unit)? = null,
    val activate: () -> Unit,
)

internal interface ScrollTouch {
    fun start(down: Boolean, y: Float)
    fun move(y: Float)
    fun release(y: Float, held: Boolean)
    fun cancel()
}

internal class ToolButton(context: Context, tool: OverlayTool, private val scroll: ScrollTouch? = null) : View(context) {
    private val icon = requireNotNull(context.getDrawable(tool.icon)).mutate()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private val iconHalf = tool.iconSizeDp * density / 2
    private val swatch = tool.swatch
    private val scrollDown = tool.scrollDown
    private var trackingScroll = false
    private var pressTime = 0L
    private var pressY = 0f

    init {
        isFocusable = true
        isClickable = true
        contentDescription = context.getString(tool.label)
        tooltipText = contentDescription
        setOnClickListener { view -> tool.clickedView?.invoke(view) ?: tool.activate() }
        tool.hold?.let { hold ->
            setOnLongClickListener { view ->
                hold(view)
                true
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        if (isPressed || isFocused || isSelected) {
            paint.color = if (isPressed) 0x50ffffff else 0x24ffffff
            canvas.drawCircle(cx, cy, 20 * density, paint)
        }
        if (isFocused) {
            paint.color = Color.WHITE
            paint.strokeWidth = density
            paint.style = Paint.Style.STROKE
            canvas.drawCircle(cx, cy, 19 * density, paint)
            paint.style = Paint.Style.FILL
        }
        swatch?.let {
            paint.color = it
            canvas.drawCircle(cx, cy, 7 * density, paint)
        }
        val half = iconHalf
        icon.setBounds((cx - half).roundToInt(), (cy - half).roundToInt(),
            (cx + half).roundToInt(), (cy + half).roundToInt())
        icon.draw(canvas)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val down = scrollDown ?: return super.onTouchEvent(event)
        val listener = scroll ?: return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                trackingScroll = true
                isPressed = true
                pressTime = event.eventTime
                pressY = event.rawY
                parent.requestDisallowInterceptTouchEvent(true)
                listener.start(down, pressY)
            }
            MotionEvent.ACTION_MOVE -> if (trackingScroll) listener.move(event.rawY)
            MotionEvent.ACTION_UP -> if (trackingScroll) {
                finishScrollTouch()
                if (event.eventTime - pressTime < SCROLL_HOLD_MS &&
                    kotlin.math.abs(event.rawY - pressY) <= ViewConfiguration.get(context).scaledTouchSlop
                ) {
                    listener.cancel()
                    performClick()
                } else {
                    listener.release(event.rawY, event.eventTime - pressTime >= SCROLL_HOLD_MS)
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> if (trackingScroll) {
                finishScrollTouch()
                listener.cancel()
            }
        }
        return true
    }

    private fun finishScrollTouch() {
        trackingScroll = false
        isPressed = false
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun onDetachedFromWindow() {
        if (trackingScroll) {
            finishScrollTouch()
            scroll?.cancel()
        }
        super.onDetachedFromWindow()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Button::class.java.name
    }
}

internal const val SCROLL_HOLD_MS = 320L

internal interface ToolbarDrag {
    fun start(point: PixelPoint)
    fun move(point: PixelPoint)
    fun finish(point: PixelPoint?)
}

internal const val GRIP_TAG = "toolbar-grip"

internal class Capsule(
    context: Context,
    private val outsideTouch: (Long) -> Unit,
    private val insideTouch: (Long) -> Unit,
    private val radiusDp: Int? = null,
    private val gripDrag: ToolbarDrag? = null,
    private val hover: ((MotionEvent) -> Unit)? = null,
) : FrameLayout(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private var press: PixelPoint? = null
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var draggingGrip = false

    init {
        setWillNotDraw(false)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = radiusDp?.let { it * density }?.coerceAtMost(minOf(width, height) / 2f) ?: (minOf(width, height) / 2f)
        paint.color = CAPSULE_COLOR
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
        paint.color = OUTLINE_COLOR
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        val inset = density / 2
        canvas.drawRoundRect(inset, inset, width - inset, height - inset, radius, radius, paint)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> {
                outsideTouch(event.eventTime)
                return false
            }
            MotionEvent.ACTION_DOWN -> insideTouch(event.eventTime)
        }
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        hover?.invoke(event)
        return super.dispatchHoverEvent(event)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (gripDrag != null && event.actionMasked == MotionEvent.ACTION_DOWN && onGrip(event)) return true
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val listener = gripDrag ?: return super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (!onGrip(event)) return super.onTouchEvent(event)
            pointer = event.getPointerId(0)
            press = PixelPoint(event.rawX.roundToInt(), event.rawY.roundToInt())
            return true
        }
        val initial = press ?: return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index < 0) return true
                val point = PixelPoint(event.getRawX(index).roundToInt(), event.getRawY(index).roundToInt())
                val slop = ViewConfiguration.get(context).scaledTouchSlop
                if (!draggingGrip && hypot((point.x - initial.x).toFloat(), (point.y - initial.y).toFloat()) > slop) {
                    draggingGrip = true
                    listener.start(initial)
                }
                if (draggingGrip) listener.move(point)
            }
            MotionEvent.ACTION_UP -> {
                val moved = draggingGrip
                clearGrip()
                if (moved) listener.finish(PixelPoint(event.rawX.roundToInt(), event.rawY.roundToInt()))
                else findViewWithTag<View>(GRIP_TAG)?.performClick()
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                val moved = draggingGrip
                clearGrip()
                if (moved) listener.finish(null)
            }
        }
        return true
    }

    private fun clearGrip() {
        press = null
        pointer = MotionEvent.INVALID_POINTER_ID
        draggingGrip = false
    }

    private fun onGrip(event: MotionEvent): Boolean {
        val grip = findViewWithTag<View>(GRIP_TAG) ?: return false
        val hit = Rect(0, 0, grip.width, grip.height)
        offsetDescendantRectToMyCoords(grip, hit)
        return hit.contains(event.x.toInt(), event.y.toInt())
    }
}

internal class GestureRipple(context: Context, private val point: PixelPoint, symbol: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private val icon = requireNotNull(context.getDrawable(symbol)).mutate()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private var started: Long? = null

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val start = started ?: now.also { started = it }
        val fraction = ((now - start).toFloat() / RIPPLE_MS).coerceIn(0f, 1f)
        paint.color = Color.WHITE
        paint.alpha = (165 * (1 - fraction)).roundToInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * density
        canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), (9 + 16 * fraction) * density, paint)
        val half = (9 * density).roundToInt()
        icon.alpha = (235 * (1 - fraction)).roundToInt()
        icon.setBounds(point.x - half, point.y - half, point.x + half, point.y + half)
        icon.draw(canvas)
        if (fraction < 1f) postInvalidateOnAnimation()
    }
}
