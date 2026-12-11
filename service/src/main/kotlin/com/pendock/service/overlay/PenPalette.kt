package com.pendock.service.overlay

import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.pendock.core.action.PenAction
import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import com.pendock.core.profile.AppProfile
import com.pendock.core.profile.ScrollMode
import com.pendock.service.R
import com.pendock.service.input.Deadlines
import com.pendock.service.input.PenInputAdapter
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
    private val map: (PenAction, TargetWindows.Identity, PixelBounds?) -> Unit,
    private val runScroll: (Boolean, TargetWindows.Identity, Float) -> Unit,
    liveScroll: (Boolean, TargetWindows.Identity, Float) -> Boolean,
    private val changeScrollMode: (TargetWindows.Identity, ScrollMode) -> Unit,
) {
    private enum class Page { WHEEL, TOOLS, SCROLL }
    private data class PaletteTools(
        val penMapped: Boolean, val colors: List<PenAction>, val pinned: Boolean,
        val configured: List<PenAction> = emptyList(), val scrollMode: ScrollMode = ScrollMode.AUTO,
    )
    private data class Layout(val wheel: Boolean, val vertical: Boolean, val compact: Boolean, val tools: PaletteTools, val page: Page)
    private data class Drag(
        val grip: View, val start: PixelPoint, val handle: PixelBounds?, val wheel: PixelBounds?,
        var point: PixelPoint? = null,
    )

    private var target: TargetWindows.Identity? = null
    private var safe: PixelBounds? = null
    private var display: PixelBounds? = null
    private var dockHandle: PixelBounds? = null
    private var tools = PaletteTools(false, emptyList(), false)
    private var page = Page.WHEEL
    private val scrollPress = DockScrollPress(deadlines, { target }, ::dp, liveScroll, runScroll) {}
    private val previousPosition = DockPosition(
        DockEdge.entries.firstOrNull { it.name == preferences.getString("pen_palette_edge", null) } ?: DockEdge.LEFT,
        preferences.getFloat("pen_palette_fraction", 0.42f).takeIf { it in 0f..1f } ?: 0.42f,
    )
    private var position = previousPosition
    private var floatingHandle: FloatingPosition? = null
    private var panel: OverlayWindow? = null
    private var closingWheel: OverlayWindow? = null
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
        val current = profile ?: identity?.packageName?.let { AppProfile(it) }
        val actions = current?.actions.orEmpty()
        tools = PaletteTools(PenAction.PEN in actions,
            actions.keys.filter { it.inkColor != null }.sortedBy { it.ordinal }, current?.penPalettePinned == true,
            current?.dockTools().orEmpty(), current?.scrollMode ?: ScrollMode.AUTO)
        layout()
        if (appChanged) updateSelection()
    }

    fun toggle(origin: PixelPoint? = null) {
        if (!touchable || target == null || safe == null) return
        if (expanded && hoverOpened) {
            hoverOpened = false
            deadlines.remove(hoverDeadline)
        } else if (expanded) collapseWheel() else {
            openingOrigin = origin
            expanded = true
            layout()
        }
    }

    fun dismiss() {
        removeClosingWheel()
        deadlines.remove(hoverDeadline)
        deadlines.remove(outsideDeadline)
        hoverOpened = false
        expanded = false
        page = Page.WHEEL
        openingOrigin = null
        floatingCenter = null
        endDrag()
        removePanel()
        if (!tools.pinned) removeHandle()
    }

    fun openToolList(origin: PixelPoint?) {
        if (target == null || safe == null || !touchable) return
        openingOrigin = origin
        expanded = true
        showPage(Page.TOOLS)
    }

    private fun showPage(next: Page) {
        page = next
        hoverOpened = false
        deadlines.remove(hoverDeadline)
        layout()
    }

    fun setTouchable(enabled: Boolean) {
        touchable = enabled
        if (!enabled) {
            endDrag()
            deadlines.remove(hoverDeadline)
            removeClosingWheel()
        }
        handle?.setTouchable(enabled)
        panel?.setTouchable(enabled)
    }

    fun onColorAccepted(identity: TargetWindows.Identity, action: PenAction) {
        recentColors[identity.packageName] = action
        if (identity == target) updateSelection()
    }

    fun lockPosition(locked: Boolean) {
        val name = target?.packageName ?: return
        if (locked) endDrag()
        positionLocked = locked
        preferences.edit().putBoolean(positionKey(name, "locked"), locked).apply()
    }

    fun moveToEdge(edge: DockEdge) {
        if (target == null) return
        dockWheel(DockPosition(edge))
        layout()
    }

    private fun layout() {
        if (expanded) removeClosingWheel()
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
        val showingWheel = wheel != null && page == Page.WHEEL
        val next = Layout(showingWheel, vertical, measure < minimumLength, tools, page)
        val animate = anchor == null && showingWheel
        if (panelLayout != next) {
            removePanel()
            panel = buildPanel(next)
            panelLayout = next
        }
        val window = panel ?: return dismiss()
        val panelBounds = if (page == Page.WHEEL) bounds else {
            val center = bounds.center()
            val width = dp(292)
            val height = dp(if (page == Page.TOOLS) 340 else 240)
            val nextToHandle = handleBounds?.takeIf { source == null && floatingCenter == null }?.let {
                if (free == null) {
                    penPaletteBounds(available, it, position.edge, if (vertical) height else width,
                        if (vertical) width else height, size)
                } else panelBeside(available, it, width, height, dp(PADDING), preferVertical = true)
            }
            nextToHandle ?: available.place(center.x - width / 2, center.y - height / 2, width, height)
        }
        if (!window.place(panelBounds, screen)) return dismiss()
        anchor = panelBounds
        if (animate) PaletteMotion.reveal(window.view, motionOffset(panelBounds))
    }

    private fun motionOffset(bounds: PixelBounds): PixelPoint {
        val origin = openingOrigin.takeUnless { tools.pinned } ?: handleAnchor?.center() ?: bounds.center()
        return wheelOffset(bounds.center(), origin, dp(20))
    }

    // Animate a deliberate collapse only. App changes, locking, and mapping still
    // remove overlays immediately. The outgoing wheel never owns a second touch.
    private fun collapseWheel() {
        val outgoing = panel ?: return dismiss()
        val bounds = anchor ?: return dismiss()
        if (panelLayout?.wheel != true) return dismiss()
        val offset = motionOffset(bounds)
        outgoing.setTouchable(false)
        panel = null
        dismiss()
        closingWheel = outgoing
        PaletteMotion.conceal(outgoing.view, offset) {
            if (closingWheel === outgoing) {
                closingWheel = null
                outgoing.remove()
            }
        }
    }

    private fun removeClosingWheel() {
        val outgoing = closingWheel ?: return
        closingWheel = null
        outgoing.view.animate().cancel()
        outgoing.remove()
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
                drag = Drag(view, event.point(), handleAnchor.takeUnless { moveWheel }, anchor)
                view.isPressed = true
                PaletteMotion.press(view, true)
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
                endDrag(animateRelease = true)
                if (current.point != null) {
                    finishDrag(current, event.point())
                    layout()
                } else {
                    view.performClick()
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                endDrag(animateRelease = true)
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

    private fun endDrag(animateRelease: Boolean = false) {
        if (dragFramePending) frames.removeFrameCallback(dragFrame)
        dragFramePending = false
        val grip = drag?.grip ?: return
        drag = null
        grip.isPressed = false
        // A pinned grip can outlive its drag during rotation, locking or app changes.
        if (animateRelease) PaletteMotion.press(grip, false) else {
            grip.animate().cancel()
            grip.scaleX = 1f
            grip.scaleY = 1f
        }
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
        val content = when (layout.page) {
            Page.TOOLS -> buildToolList()
            Page.SCROLL -> DockPanel(context, R.string.overlay_scrolling) { showPage(Page.TOOLS) }.apply {
                scrollControls(tools.scrollMode, { mode -> target?.let { changeScrollMode(it, mode) } }) { down ->
                    ToolButton(context, OverlayTool(if (down) R.drawable.ic_overlay_scroll else R.drawable.ic_overlay_scroll_up,
                        if (down) R.string.overlay_scroll else R.string.overlay_scroll_up, scrollDown = down) {
                        target?.let { runScroll(down, it, 0.10f) }
                    }, scrollPress)
                }
            }.view
            Page.WHEEL -> buildWheel(layout)
        }
        updateSelection()
        val shell = Capsule(context, ::outside, { time ->
            lastTouch = time
            hoverOpened = false
            deadlines.remove(hoverDeadline)
        }, radiusDp = 18.takeUnless { layout.wheel }, hover = { event -> onHover(event, openOnEnter = false) }).apply {
            val pad = if (layout.wheel) 0 else dp(PADDING)
            setPadding(pad, pad, pad, pad)
            addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        return OverlayWindow(manager, shell, context.getText(R.string.dock_pen_palette), watchesOutsideTouch = true)
            .apply { setTouchable(touchable) }
    }

    private fun buildWheel(layout: Layout): View {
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
        val list = button(R.drawable.ic_overlay_tools, R.string.dock_toolbar_tools) { showPage(Page.TOOLS) }
        val collapse = button(R.drawable.ic_overlay_minimize, R.string.dock_collapse_palette) { collapseWheel() }
        if (!layout.wheel) return buildStrip(layout, pen, pinButton, list, collapse)
        val quick = tools.configured.wheelQuickTools()
        val commands = List(2) { quick.getOrNull(it)?.let(::actionButton) } + listOf(collapse, pinButton, list)
        return PenWheel(context, pen, commands, colorButtons(tools.colors))
    }

    private fun buildToolList(): View = line(vertical = true).apply {
        addView(line(vertical = false).apply {
            addView(button(R.drawable.ic_overlay_back, R.string.dock_wheel_back) { showPage(Page.WHEEL) }, buttonSize())
            addView(TextView(context).apply {
                setText(R.string.dock_toolbar_tools)
                setTextColor(0xfff4f4f3.toInt())
                textSize = 15f
                isAccessibilityHeading = true
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(button(R.drawable.ic_overlay_settings, R.string.dock_palette_setup, click = setup), buttonSize())
        }, LinearLayout.LayoutParams(-1, dp(48)))
        val items = line(vertical = true).apply {
            tools.configured.forEach { action ->
                addView(line(vertical = false).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(actionButton(action).apply {
                        // A tooltip still consumes taps on a non-clickable View. Let the row
                        // own both taps and long presses, including its leading icon.
                        tooltipText = null
                        isClickable = false
                        isLongClickable = false
                        isFocusable = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, buttonSize())
                    addView(TextView(context).apply {
                        text = action.label(context)
                        textSize = 13f
                        setTextColor(0xfff4f4f3.toInt())
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    contentDescription = action.label(context)
                    isFocusable = true
                    setOnClickListener { runTool(action) }
                    if (action.canMapFromDock && !action.isScroll) setOnLongClickListener {
                        target?.let { map(action, it, anchor) }
                        true
                    }
                }, LinearLayout.LayoutParams(-1, dp(48)))
            }
            if (tools.configured.isEmpty()) addView(TextView(context).apply {
                setText(R.string.dock_no_wheel_tools)
                setTextColor(0xffc4cdc6.toInt())
                setPadding(dp(12), dp(8), dp(12), dp(8))
            })
        }
        addView(scroller(true, items), LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun actionButton(action: PenAction) = ToolButton(context, OverlayTool(action.icon(), action.labelId(), action.inkColor,
        hold = if (action.canMapFromDock && !action.isScroll) { _ -> target?.let { map(action, it, anchor) } } else null,
    ) { runTool(action) })

    private fun runTool(action: PenAction) {
        val identity = target ?: return
        when (action) {
            PenAction.PEN -> if (tools.penMapped) activate(action, identity) else setup(identity)
            PenAction.SCROLL_DOWN -> showPage(Page.SCROLL)
            PenAction.SCROLL_UP -> runScroll(false, identity, 0.10f)
            else -> activate(action, identity)
        }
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
            actionButton(action).also { colorButtons[action] = it }
        }
        updateSelection()
        return buttons
    }

    private fun buildStrip(layout: Layout, pen: ToolButton, pin: ToolButton, list: ToolButton, collapse: ToolButton): View {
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
            addView(list, buttonSize())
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
        if (!touchable || drag != null || !PenInputAdapter.isPenHover(event)) return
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
        scrollPress.cancel()
        panel?.view?.animate()?.cancel()
        panel?.remove()
        panel = null
        panelLayout = null
        anchor = null
        colorButtons.clear()
        penBadge = null
    }

    private fun removeHandle() {
        if (handle != null && !expanded) deadlines.remove(hoverDeadline)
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

internal fun List<PenAction>.wheelQuickTools(): List<PenAction> =
    filter { it != PenAction.PEN && !it.isScroll && it.inkColor == null }.take(2)
