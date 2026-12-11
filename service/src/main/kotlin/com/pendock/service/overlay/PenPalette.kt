package com.pendock.service.overlay

import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.pendock.core.action.PenAction
import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import com.pendock.core.profile.AppProfile
import com.pendock.service.R
import com.pendock.service.input.Deadlines
import com.pendock.service.window.TargetWindows
import kotlin.math.hypot
import kotlin.math.roundToInt

internal class PenPalette(
    private val context: Context,
    private val manager: WindowManager,
    private val preferences: SharedPreferences,
    private val deadlines: Deadlines,
    private val activate: (PenAction, TargetWindows.Identity) -> Unit,
    private val setup: (TargetWindows.Identity) -> Unit,
    private val pin: (TargetWindows.Identity, Boolean) -> Unit,
) {
    private data class PaletteTools(val penMapped: Boolean, val colors: List<PenAction>, val pinned: Boolean)
    private data class Layout(val wheel: Boolean, val vertical: Boolean, val compact: Boolean, val tools: PaletteTools)
    private data class Drag(
        val start: PixelPoint, val handle: PixelBounds?, val wheel: PixelBounds?, var point: PixelPoint? = null,
    )

    private var target: TargetWindows.Identity? = null
    private var safe: PixelBounds? = null
    private var display: PixelBounds? = null
    private var dockHandle: PixelBounds? = null
    private var tools = PaletteTools(false, emptyList(), false)
    private val previousPosition = DockPosition(
        DockEdge.entries.firstOrNull { it.name == preferences.getString("pen_palette_edge", null) } ?: DockEdge.LEFT,
        preferences.getFloat("pen_palette_fraction", 0.42f).takeIf { it in 0f..1f } ?: 0.42f,
    )
    private var position = previousPosition
    private var floatingHandle: FloatingPosition? = null
    private var panel: OverlayWindow? = null
    private var panelLayout: Layout? = null
    private var handle: OverlayWindow? = null
    private var handleAnchor: PixelBounds? = null
    private var handleBadge: GradientDrawable? = null
    private var penBadge: GradientDrawable? = null
    private val colorButtons = mutableMapOf<PenAction, ToolButton>()
    private val recentColors = mutableMapOf<String, PenAction>()
    private val hoverDeadline = Any()
    private val outsideDeadline = Any()
    private var hoverOpened = false
    private var openingOrigin: PixelPoint? = null
    private var floatingCenter: FloatingPosition? = null
    private var lastTouch = Long.MIN_VALUE
    private var touchable = true
    private var drag: Drag? = null
    private val frames = Choreographer.getInstance()
    private var dragFramePending = false
    private val dragFrame = Choreographer.FrameCallback {
        dragFramePending = false
        layout()
    }
    var expanded = false
        private set
    var anchor: PixelBounds? = null
        private set
    val handleEdge get() = position.edge.takeIf { floatingHandle == null }
    var positionLocked = false
        private set

    fun update(
        identity: TargetWindows.Identity?, profile: AppProfile?, available: PixelBounds?, screen: PixelBounds?, dock: PixelBounds?,
    ) {
        val appChanged = target?.packageName != identity?.packageName
        if (identity != target || available == null) dismiss()
        target = identity
        if (appChanged) loadPosition(identity?.packageName)
        safe = available
        display = screen
        dockHandle = dock
        val actions = profile?.actions.orEmpty()
        tools = PaletteTools(PenAction.PEN in actions,
            actions.keys.filter { it.inkColor != null }.sortedBy { it.ordinal }, profile?.penPalettePinned == true)
        layout()
        if (appChanged) updateSelection()
    }

    fun toggle(origin: PixelPoint? = null) {
        if (!touchable || target == null || safe == null) return
        if (expanded && hoverOpened) {
            hoverOpened = false
            deadlines.remove(hoverDeadline)
        } else if (expanded) dismiss() else {
            openingOrigin = origin
            expanded = true
            layout()
        }
    }

    fun dismiss() {
        deadlines.remove(hoverDeadline)
        deadlines.remove(outsideDeadline)
        hoverOpened = false
        expanded = false
        openingOrigin = null
        floatingCenter = null
        endDrag()
        removePanel()
        if (!tools.pinned) removeHandle()
    }

    fun setTouchable(enabled: Boolean) {
        touchable = enabled
        if (!enabled) deadlines.remove(hoverDeadline)
        handle?.setTouchable(enabled)
        panel?.setTouchable(enabled)
    }

    fun onColorAccepted(identity: TargetWindows.Identity, action: PenAction) {
        recentColors[identity.packageName] = action
        if (identity == target) updateSelection()
    }

    fun lockPosition(locked: Boolean) {
        val name = target?.packageName ?: return
        positionLocked = locked
        preferences.edit().putBoolean(positionKey(name, "locked"), locked).apply()
    }

    fun moveToEdge(edge: DockEdge) {
        if (target == null) return
        dockWheel(DockPosition(edge))
        layout()
    }

    private fun layout() {
        val available = safe
        val screen = display
        val size = dp(BUTTON)
        if (available == null || screen == null || target == null ||
            available.width < size || available.height < size || (!expanded && !tools.pinned)
        ) {
            removeHandle()
            removePanel()
            return
        }
        val moving = drag
        val point = moving?.point
        if (moving != null && point != null) {
            moving.handle?.draggedWithin(available, moving.start, point)?.let { bounds ->
                if (handle?.place(bounds, screen) == true) handleAnchor = bounds
            }
            moving.wheel?.draggedWithin(available, moving.start, point)?.let { bounds ->
                if (panel?.place(bounds, screen) == true) anchor = bounds
            }
            return
        }
        val free = floatingHandle
        val handleBounds = if (free == null) penHandleBounds(available, position, size, dockHandle)
            else clearHandleBounds(available, free.bounds(available, size, size), dockHandle)
        val source = openingOrigin.takeUnless { tools.pinned }
        val diameter = dp(PEN_WHEEL_SIZE_DP)
        val wheel = if (expanded && available.width >= diameter && available.height >= diameter) {
            floatingCenter?.bounds(available, diameter, diameter) ?: if (source != null) {
                penWheelBounds(available, position.edge, null, source, diameter)
            } else handleBounds?.let { bounds ->
                if (free == null) penWheelBounds(available, position.edge, bounds, bounds.center(), diameter, dockHandle)
                else panelBeside(available, bounds, diameter, diameter, dp(PADDING), preferVertical = true)
                    ?: penWheelBounds(available, position.edge, null, bounds.center(), diameter)
            }
        } else null
        if (handleBounds != null && (tools.pinned || wheel == null || (source == null && floatingCenter == null))) {
            val handle = handle ?: buildHandle().also { handle = it }
            if (!handle.place(handleBounds, screen)) return dismiss()
            handleAnchor = handleBounds
        } else {
            removeHandle()
        }
        if (!expanded) return removePanel()
        val thickness = size + dp(PADDING * 2)
        val length = size * (4 + tools.colors.size.coerceAtMost(4)) + dp(PADDING * 2)
        val bounds = wheel ?: handleBounds?.let {
            penPaletteBounds(available, it, position.edge, length, thickness, thickness)
                ?: panelBeside(available, it, if (position.edge.isSide) thickness else length,
                    if (position.edge.isSide) length else thickness, dp(PADDING))
        }
            ?: return dismiss()
        val vertical = position.edge.isSide
        val measure = if (vertical) bounds.height else bounds.width
        val minimumLength = size * (if (tools.colors.isEmpty()) 4 else 5) + dp(PADDING * 2)
        val next = Layout(wheel != null, vertical, measure < minimumLength, tools)
        val animate = anchor == null && wheel != null
        if (panelLayout != next) {
            removePanel()
            panel = buildPanel(next)
            panelLayout = next
        }
        val window = panel ?: return dismiss()
        if (!window.place(bounds, screen)) return dismiss()
        anchor = bounds
        if (animate) animateWheel(window.view, bounds.center(), source ?: handleBounds?.center() ?: bounds.center())
    }

    private fun animateWheel(view: View, center: PixelPoint, origin: PixelPoint) {
        val travel = dp(PEN_WHEEL_SIZE_DP / 5).toFloat()
        view.translationX = (origin.x - center.x).toFloat().coerceIn(-travel, travel)
        view.translationY = (origin.y - center.y).toFloat().coerceIn(-travel, travel)
        view.scaleX = 0.48f
        view.scaleY = 0.48f
        view.rotation = -32f
        view.alpha = 0.35f
        view.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).rotation(0f).alpha(1f)
            .setDuration(230L).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun buildHandle(): OverlayWindow {
        val button = ToolButton(context, OverlayTool(R.drawable.ic_overlay_pen, R.string.dock_palette_handle,
            iconSizeDp = 14) { toggle() })
        button.tooltipText = null
        button.setOnTouchListener { view, event -> dragTouch(view, event, moveWheel = false) }
        button.setOnHoverListener { _, event -> onHover(event, openOnEnter = true); false }
        handleBadge = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xe61e1e1e.toInt())
            button.background = InsetDrawable(this, dp(10))
        }
        updateSelection()
        return OverlayWindow(manager, button, context.getText(R.string.dock_pen_palette)).apply { setTouchable(touchable) }
    }

    private fun dragTouch(view: View, event: MotionEvent, moveWheel: Boolean): Boolean {
        if (positionLocked) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouch = event.eventTime
                deadlines.remove(hoverDeadline)
                drag = Drag(event.point(), handleAnchor.takeUnless { moveWheel }, anchor)
                view.isPressed = true
            }
            MotionEvent.ACTION_MOVE -> {
                val current = drag ?: return true
                val point = event.point()
                if (current.point != null || hypot((point.x - current.start.x).toDouble(), (point.y - current.start.y).toDouble()) >
                    ViewConfiguration.get(context).scaledTouchSlop
                ) {
                    hoverOpened = false
                    moveDrag(current, point)
                }
            }
            MotionEvent.ACTION_UP -> {
                val current = drag ?: return true
                view.isPressed = false
                endDrag()
                if (current.point != null) {
                    finishDrag(current, event.point())
                    layout()
                } else {
                    view.performClick()
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                endDrag()
                view.isPressed = false
                layout()
            }
        }
        return true
    }

    private fun moveDrag(current: Drag, point: PixelPoint) {
        current.point = point
        if (dragFramePending) return
        dragFramePending = true
        frames.postFrameCallback(dragFrame)
    }

    private fun endDrag() {
        if (dragFramePending) frames.removeFrameCallback(dragFrame)
        dragFramePending = false
        drag = null
    }

    private fun finishDrag(start: Drag, point: PixelPoint) {
        val available = safe ?: return
        val mini = start.handle
        if (mini == null) {
            val bounds = start.wheel?.draggedWithin(available, start.start, point) ?: return
            val dock = penWheelDrop(bounds, available, dp(BUTTON), dp(SNAP_GAP))
            if (dock == null) floatWheel(bounds, available) else dockWheel(dock)
        } else {
            val bounds = mini.draggedWithin(available, start.start, point)
            val dock = penHandleDrop(bounds, available, dp(SNAP_GAP))
            if (dock != null) dockWheel(dock) else {
                openingOrigin = null
                floatingCenter = null
                floatingHandle = FloatingPosition.at(bounds.center(), available)
                savePosition()
                target?.takeUnless { tools.pinned }?.let { pin(it, true) }
            }
        }
    }

    private fun dockWheel(dock: DockPosition) {
        position = dock
        openingOrigin = null
        floatingCenter = null
        floatingHandle = null
        savePosition()
        target?.takeUnless { tools.pinned }?.let { pin(it, true) }
    }

    private fun floatWheel(bounds: PixelBounds, available: PixelBounds) {
        floatingCenter = FloatingPosition.at(bounds.center(), available)
        target?.takeIf { tools.pinned }?.let { pin(it, false) }
    }

    private fun savePosition() {
        val name = target?.packageName ?: return
        val free = floatingHandle
        preferences.edit().putString(positionKey(name, "edge"), position.edge.name)
            .putFloat(positionKey(name, "fraction"), position.fraction).apply {
                val x = positionKey(name, "x")
                val y = positionKey(name, "y")
                if (free == null) remove(x).remove(y) else putFloat(x, free.x).putFloat(y, free.y)
            }.apply()
    }

    private fun loadPosition(name: String?) {
        position = previousPosition
        floatingHandle = null
        positionLocked = false
        if (name == null) return
        val edge = preferences.getString(positionKey(name, "edge"), null)
        val fraction = preferences.getFloat(positionKey(name, "fraction"), previousPosition.fraction)
        position = DockPosition(DockEdge.entries.firstOrNull { it.name == edge } ?: previousPosition.edge,
            fraction.takeIf { it in 0f..1f } ?: previousPosition.fraction)
        val x = preferences.getFloat(positionKey(name, "x"), -1f)
        val y = preferences.getFloat(positionKey(name, "y"), -1f)
        if (x in 0f..1f && y in 0f..1f) floatingHandle = FloatingPosition(x, y)
        positionLocked = preferences.getBoolean(positionKey(name, "locked"), false)
    }

    private fun positionKey(name: String, option: String) = "pen_palette.$name.$option"

    private fun buildPanel(layout: Layout): OverlayWindow {
        val pen = button(R.drawable.ic_overlay_pen, if (tools.penMapped) R.string.overlay_pen_select else R.string.dock_map_pen,
            iconSize = if (layout.wheel) 28 else 20) { identity ->
            if (tools.penMapped) activate(PenAction.PEN, identity) else setup(identity)
        }
        if (layout.wheel) {
            pen.tooltipText = context.getText(R.string.dock_drag_pen_hint)
            pen.setOnTouchListener { view, event -> dragTouch(view, event, moveWheel = true) }
        }
        penBadge = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xff343b3e.toInt())
            pen.background = InsetDrawable(this, dp(if (layout.wheel) 2 else 4))
        }
        val pinButton = button(R.drawable.ic_overlay_pin,
            if (tools.pinned) R.string.dock_unpin_palette else R.string.dock_pin_palette) { togglePin() }
        pinButton.isSelected = tools.pinned
        val settings = button(R.drawable.ic_overlay_settings, R.string.dock_palette_setup, click = setup)
        val collapse = button(R.drawable.ic_overlay_minimize, R.string.dock_collapse_palette) { dismiss() }
        val content = if (layout.wheel) {
            val undo = button(R.drawable.ic_overlay_undo, R.string.overlay_undo) { activate(PenAction.UNDO, it) }
            val redo = button(R.drawable.ic_overlay_redo, R.string.overlay_redo) { activate(PenAction.REDO, it) }
            PenWheel(context, pen, listOf(undo, redo, collapse, pinButton, settings), colorButtons(tools.colors))
        } else buildStrip(layout, pen, pinButton, settings, collapse)
        updateSelection()
        val shell = Capsule(context, ::outside, { time ->
            lastTouch = time
            hoverOpened = false
            deadlines.remove(hoverDeadline)
        }, hover = { event -> onHover(event, openOnEnter = false) }).apply {
            val pad = if (layout.wheel) 0 else dp(PADDING)
            setPadding(pad, pad, pad, pad)
            addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        return OverlayWindow(manager, shell, context.getText(R.string.dock_pen_palette), watchesOutsideTouch = true)
            .apply { setTouchable(touchable) }
    }

    private fun togglePin() {
        val available = safe ?: return
        val bounds = anchor ?: return
        if (tools.pinned) floatWheel(bounds, available)
        else dockWheel(DockPosition.nearest(bounds.center(), available, dp(BUTTON)))
        layout()
    }

    private fun colorButtons(actions: List<PenAction>): List<ToolButton> {
        colorButtons.clear()
        val buttons = actions.map { action ->
            ToolButton(context, OverlayTool(action.icon(), action.labelId(), action.inkColor) {
                target?.let { activate(action, it) }
            }).also { colorButtons[action] = it }
        }
        updateSelection()
        return buttons
    }

    private fun buildStrip(layout: Layout, pen: ToolButton, pin: ToolButton, settings: ToolButton, collapse: ToolButton): View {
        val vertical = layout.vertical
        val colors = colorButtons(tools.colors)
        val strip = line(vertical).apply {
            addView(pen, buttonSize())
            if (layout.compact) {
                colors.forEach { addView(it, buttonSize()) }
            } else if (colors.isNotEmpty()) {
                val swatches = line(vertical).apply { colors.forEach { addView(it, buttonSize()) } }
                val match = LinearLayout.LayoutParams.MATCH_PARENT
                addView(scroller(vertical, swatches), if (vertical) LinearLayout.LayoutParams(match, 0, 1f)
                    else LinearLayout.LayoutParams(0, match, 1f))
            }
            addView(pin, buttonSize())
            addView(settings, buttonSize())
            addView(collapse, buttonSize())
        }
        return if (layout.compact) scroller(vertical, strip) else strip
    }

    private fun outside(time: Long) {
        if (!hoverOpened) return
        deadlines.set(outsideDeadline, SystemClock.uptimeMillis() + 32L) {
            if (hoverOpened && lastTouch != time && drag == null) dismiss()
        }
    }

    private fun onHover(event: MotionEvent, openOnEnter: Boolean) {
        if (!touchable || drag != null || event.pointerCount == 0 || event.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) return
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER -> {
                deadlines.remove(hoverDeadline)
                if (openOnEnter && !expanded) deadlines.set(hoverDeadline, SystemClock.uptimeMillis() + HOVER_OPEN_MS) {
                    hoverOpened = true
                    expanded = true
                    layout()
                }
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                deadlines.remove(hoverDeadline)
                if (hoverOpened) deadlines.set(hoverDeadline, SystemClock.uptimeMillis() + HOVER_CLOSE_MS, ::dismiss)
            }
        }
    }

    private fun updateSelection() {
        val selected = target?.packageName?.let(recentColors::get)?.takeIf { it in tools.colors }
        colorButtons.forEach { (action, button) -> button.isSelected = action == selected }
        handleBadge?.setStroke(dp(1), selected?.inkColor ?: 0xff697773.toInt())
        penBadge?.setStroke(dp(1), selected?.inkColor ?: 0xff80918e.toInt())
    }

    private fun removePanel() {
        panel?.view?.animate()?.cancel()
        panel?.remove()
        panel = null
        panelLayout = null
        anchor = null
        colorButtons.clear()
        penBadge = null
    }

    private fun removeHandle() {
        handle?.remove()
        handle = null
        handleAnchor = null
        handleBadge = null
    }

    private fun button(icon: Int, label: Int, iconSize: Int = 22, click: (TargetWindows.Identity) -> Unit) =
        ToolButton(context, OverlayTool(icon, label, iconSizeDp = iconSize) { target?.let(click) })

    private fun line(vertical: Boolean) = LinearLayout(context).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun scroller(vertical: Boolean, content: LinearLayout): View = if (vertical) ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(content)
    } else HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isHorizontalFadingEdgeEnabled = true
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(content)
    }

    private fun MotionEvent.point() = PixelPoint(rawX.roundToInt(), rawY.roundToInt())
    private fun buttonSize() = LinearLayout.LayoutParams(dp(BUTTON), dp(BUTTON))
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private companion object {
        const val BUTTON = 48
        const val PADDING = 3
        const val SNAP_GAP = 24
        const val HOVER_OPEN_MS = 160L
        const val HOVER_CLOSE_MS = 350L
    }
}
