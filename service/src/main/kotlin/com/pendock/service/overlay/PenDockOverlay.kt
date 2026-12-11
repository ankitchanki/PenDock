package com.pendock.service.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import com.pendock.service.R
import com.pendock.service.action.ActionResult
import com.pendock.core.action.PenAction
import com.pendock.service.input.Deadlines
import com.pendock.core.profile.AppMode
import com.pendock.service.window.TargetWindows
import kotlin.math.roundToInt

internal class PenDockOverlay(
    private val service: AccessibilityService,
    private val windows: TargetWindows,
    private val deadlines: Deadlines,
    private val onEdge: (Boolean, Long) -> Unit,
    private val cancelEdge: () -> Unit,
    private val runAction: (PenAction, TargetWindows.Identity?) -> Unit,
    private val watchWindowBounds: (Boolean) -> Unit,
    private val modeFor: (String) -> AppMode,
    private val runScroll: (Boolean, TargetWindows.Identity, Float, Boolean) -> Unit,
    liveScroll: (Boolean, TargetWindows.Identity, Float) -> Boolean,
    private val touched: (Boolean) -> Unit,
    private val openProfile: (TargetWindows.Identity?) -> Unit,
    private val openDiagnostics: () -> Unit,
    private val showsDock: (String?) -> Boolean,
) {
    private val manager = requireNotNull(service.getSystemService(WindowManager::class.java))
    private val preferences = service.getSharedPreferences("overlay", AccessibilityService.MODE_PRIVATE)
    private val settings = DockSettings(preferences)
    private val idleDeadline = Any()
    private val fadeDeadline = Any()
    private val feedbackDeadline = Any()
    private val hintDeadline = Any()
    private var screen: OverlayScreen? = null
    private var available = false
    private var suspended = false
    private var target: TargetWindows.Identity? = null
    private var mode = AppMode.IDLE
    private var pane: PixelBounds? = null
    private var keyboard: PixelBounds? = null
    private var toolbarBounds: PixelBounds? = null
    private var primaryToolCount = 0
    private var toolbar: OverlayWindow? = null
    private var options: OverlayWindow? = null
    private var settingsWindow: OverlayWindow? = null
    private var ripple: OverlayWindow? = null
    private var hint: OverlayWindow? = null
    private var draggingFrom: DockPosition? = null
    private var position = recallPosition()
    private var dimmed = false
    private var lastInsideDown = Long.MIN_VALUE
    private val scrollPress = DockScrollPress(deadlines, { target }, ::dp, liveScroll, ::finishScroll, ::markInteraction)

    private val edge = EdgePill(
        service,
        recognizerEdge = onEdge,
        cancelPress = cancelEdge,
        beginDrag = {
            draggingFrom = position
            closeToolbar()
            clearTransientFeedback()
        },
        moveDrag = ::dragTo,
        finishDrag = ::endDrag,
        openWithAccessibility = {
            cancelEdge()
            toggleToolbar()
        },
        adjustAlongEdge = {
            markInteraction()
            position = position.moveAlong(it)
            savePosition()
            relayout()
        },
        touched = touched,
        interaction = ::markInteraction,
    ).apply {
        setOnApplyWindowInsetsListener { view, insets ->
            view.post { if (available && view.isAttachedToWindow) refreshScreen() }
            insets
        }
    }
    private val edgeWindow = OverlayWindow(manager, edge, service.getText(R.string.overlay_open))

    fun setAvailable(enabled: Boolean) {
        if (available == enabled) {
            if (enabled && !edge.isAttachedToWindow) refreshScreen()
            return
        }
        available = enabled
        watchWindowBounds(enabled)
        if (enabled) {
            keyboard = windows.inputMethodBounds()
            refreshScreen()
            markInteraction()
        } else {
            deadlines.remove(idleDeadline)
            edge.abandonTouch()
            closeToolbar()
            clearTransientFeedback()
            edgeWindow.remove()
        }
    }

    fun close() {
        setAvailable(false)
        deadlines.remove(fadeDeadline)
        screen = null
    }

    fun toggleToolbar() {
        if (!available || suspended) return
        markInteraction()
        if (toolbar != null) {
            closeToolbar()
            showRipple(R.drawable.ic_overlay_pen)
            return
        }
        refreshScreen()
        val current = windows.snapshot()
        if (!showsDock(current?.identity?.packageName)) return
        target = current?.identity
        pane = current?.bounds
        mode = current?.identity?.packageName?.let(modeFor) ?: AppMode.IDLE
        val opened = buildToolbar()
        if (opened) {
            showRipple(R.drawable.ic_overlay_pen)
        }
    }

    fun closeToolbar() {
        deadlines.remove(fadeDeadline)
        dimmed = false
        scrollPress.cancel()
        settingsWindow?.remove()
        settingsWindow = null
        options?.remove()
        options = null
        toolbar?.remove()
        toolbar = null
        toolbarBounds = null
        target = null
        pane = null
        edge.contentDescription = service.getText(R.string.overlay_open)
    }

    fun onWindowBoundsChanged(windowId: Int) {
        if (!available) return
        val nextKeyboard = windows.inputMethodBounds()
        val keyboardChanged = keyboard != nextKeyboard
        keyboard = nextKeyboard
        val currentPane = pane
        if (target?.windowId == windowId) {
            pane = windows.boundsOf(windowId)
            if (pane == null) closeToolbar()
        }
        if (keyboardChanged || pane != currentPane) relayout()
    }

    fun onConfigurationChanged() {
        // View dimensions and touch slop belong to the density at which the views were constructed.
        edge.abandonTouch()
        closeToolbar()
        clearTransientFeedback()
        screen = null
        edge.invalidate()
        refreshScreen()
        markInteraction()
    }

    fun onActionResult(result: ActionResult, openMapper: (() -> Unit)? = null) {
        if (!available) return
        showRipple(if (result == ActionResult.ACCEPTED) R.drawable.ic_overlay_check else R.drawable.ic_overlay_info)
        when (result) {
            ActionResult.ACCEPTED -> Unit
            ActionResult.UNMAPPED -> showHint(R.string.overlay_not_mapped, openMapper)
            ActionResult.UNAVAILABLE -> showHint(R.string.action_unavailable)
            ActionResult.INTERRUPTED -> showHint(R.string.action_interrupted)
        }
    }

    fun suspendTouch(): () -> Unit {
        suspended = true
        updateTouchability()
        return {
            suspended = false
            updateTouchability()
        }
    }

    private fun updateTouchability() {
        edgeWindow.setTouchable(!suspended)
        toolbar?.setTouchable(!suspended)
        options?.setTouchable(!suspended)
        settingsWindow?.setTouchable(!suspended)
        hint?.setTouchable(!suspended)
    }

    private fun recallPosition(): DockPosition {
        val storedEdge = preferences.getString("edge", null)
        val side = DockEdge.entries.firstOrNull { it.name == storedEdge } ?: DockEdge.RIGHT
        val fraction = preferences.getFloat("fraction", 0.5f)
        return DockPosition(side, if (fraction in 0f..1f) fraction else 0.5f)
    }

    private fun savePosition() {
        preferences.edit().putString("edge", position.edge.name).putFloat("fraction", position.fraction).apply()
    }

    private fun dragTo(point: PixelPoint) {
        val safe = screen?.safe?.avoid(keyboard) ?: return
        position = DockPosition.nearest(point, safe, dp(BUTTON_DP))
        relayout()
    }

    private fun endDrag(save: Boolean) {
        if (save) savePosition() else draggingFrom?.let { position = it }
        draggingFrom = null
        relayout()
    }

    private fun refreshScreen() {
        if (!available) return
        val current = OverlayScreen.read(manager, edge.takeIf(View::isAttachedToWindow)) ?: return
        if (screen == current && edge.isAttachedToWindow) return
        screen = current
        relayout()
    }

    private fun relayout() {
        if (!available) return
        val current = screen ?: return
        edge.edge = position.edge
        edgeWindow.place(pill(current), current.display)
        val bar = toolbar ?: return
        val safe = usablePane(current) ?: return closeToolbar()
        val size = dp(BUTTON_DP)
        if (safe.width < size || safe.height < size) return closeToolbar()
        val bounds = placeToolbar(safe, current)
        if (!bar.place(bounds, current.display)) return closeToolbar()
        toolbarBounds = bounds
        settingsWindow?.let { panel ->
            if (!panel.place(placeSettings(safe, current), current.display)) {
                panel.remove()
                settingsWindow = null
            }
        }
        options?.let {
            val sub = placeOptions(safe, bounds)
            if (sub == null || !it.place(sub, current.display)) {
                it.remove()
                options = null
                bar.view.findViewWithTag<View>(PEN_TAG)?.isSelected = false
            }
        }
    }

    private fun buildToolbar(): Boolean {
        val current = screen ?: return false
        val safe = usablePane(current) ?: return false
        val size = dp(BUTTON_DP)
        if (safe.width < size || safe.height < size) return false
        val tools = tools()
        primaryToolCount = tools.size + 1
        val capsule = capsule(tools, mode == AppMode.BROWSER, primary = true)
        val bounds = placeToolbar(safe, current)
        val bar = OverlayWindow(manager, capsule, service.getText(R.string.overlay_toolbar), watchesOutsideTouch = true)
        if (!bar.place(bounds, current.display)) return false
        toolbar = bar
        toolbarBounds = bounds
        edge.contentDescription = service.getText(R.string.overlay_close)
        return true
    }

    private fun usablePane(current: OverlayScreen): PixelBounds? {
        val app = pane ?: return current.safe.avoid(keyboard)
        val left = maxOf(app.left, current.safe.left)
        val right = minOf(app.right, current.safe.right)
        val top = maxOf(app.top, current.safe.top)
        val bottom = minOf(app.bottom, current.safe.bottom)
        if (right <= left || bottom <= top) return null
        return PixelBounds(left, top, right, bottom).avoid(keyboard)
    }

    private fun pill(current: OverlayScreen) = position.bounds(current.safe.avoid(keyboard) ?: current.safe, dp(BUTTON_DP))

    private fun placeToolbar(safe: PixelBounds, current: OverlayScreen): PixelBounds {
        val vertical = mode == AppMode.BROWSER
        val size = dp(BUTTON_DP)
        val pad = dp(STRIP_PADDING_DP) * 2
        return toolbarBounds(
            safe, pill(current), position.edge,
            if (vertical) size + pad else primaryToolCount * size + pad,
            if (vertical) primaryToolCount * size + pad else size + pad,
            dp(DOCK_GAP_DP), vertical,
        )
    }

    private fun placeOptions(safe: PixelBounds, bar: PixelBounds): PixelBounds? {
        val height = dp(BUTTON_DP + 2 * STRIP_PADDING_DP)
        val width = dp(6 * BUTTON_DP + 2 * STRIP_PADDING_DP).coerceAtMost(safe.width)
        val gap = dp(DOCK_GAP_DP)
        val above = bar.top - height - gap
        val below = bar.bottom + gap
        val y = when {
            above >= safe.top -> above
            below + height <= safe.bottom -> below
            else -> return null
        }
        return safe.place(bar.center().x - width / 2, y, width, height)
    }

    private fun placeSettings(safe: PixelBounds, current: OverlayScreen): PixelBounds = toolbarBounds(
        safe, pill(current), position.edge, dp(330), dp(454), dp(DOCK_GAP_DP), rightDock = false,
    )

    private fun toggleSettings() {
        markInteraction()
        val existing = settingsWindow
        if (existing != null) {
            existing.remove()
            settingsWindow = null
            return
        }
        val current = screen ?: return
        val safe = usablePane(current) ?: return
        options?.remove()
        options = null
        toolbar?.view?.findViewWithTag<View>(PEN_TAG)?.isSelected = false
        val content = Capsule(service, ::fadeFromOutsideTouch, ::insideToolbarTouch, radiusDp = 22)
        content.addView(settings.panel(service, position.edge, ::dp, { edge ->
            position = position.copy(edge = edge)
            savePosition()
            relayout()
            markInteraction()
        }, ::markInteraction, { openProfile(target) }, openDiagnostics, ::toggleSettings))
        val panel = OverlayWindow(manager, content, service.getText(R.string.dock_settings), watchesOutsideTouch = true)
        if (panel.place(placeSettings(safe, current), current.display)) settingsWindow = panel
    }

    private fun togglePenOptions() {
        restoreFade()
        settingsWindow?.remove()
        settingsWindow = null
        val primary = toolbar ?: return
        val current = screen ?: return
        val bounds = toolbarBounds ?: return
        val safe = usablePane(current) ?: return
        val pen = primary.view.findViewWithTag<View>(PEN_TAG)
        val visible = options
        if (visible != null) {
            visible.remove()
            options = null
            pen?.isSelected = false
            return
        }
        val subBounds = placeOptions(safe, bounds)
        if (subBounds == null) {
            // A short freeform pane can show a single scrollable strip.
            val capsule = primary.view as Capsule
            fillCapsule(capsule, penTools(returnToTools = true), vertical = false, primary = true)
            showHint(R.string.overlay_pen_options)
            return
        }
        val view = capsule(penTools(), vertical = false)
        val sub = OverlayWindow(manager, view, service.getText(R.string.overlay_pen_options), watchesOutsideTouch = true)
        if (sub.place(subBounds, current.display)) {
            options = sub
            pen?.isSelected = true
            view.alpha = if (dimmed) FADED_ALPHA else 1f
        }
    }

    private fun action(icon: Int, label: Int, action: PenAction, swatch: Int? = null): OverlayTool =
        OverlayTool(icon, label, swatch) {
            restoreFade()
            runAction(action, target)
        }

    private fun finishScroll(down: Boolean, identity: TargetWindows.Identity, fraction: Float) {
        runScroll(down, identity, fraction, mode != AppMode.NOTES || settings.notesSwipe)
    }

    private fun scrollTool(down: Boolean): OverlayTool = OverlayTool(
        if (down) R.drawable.ic_overlay_scroll else R.drawable.ic_overlay_scroll_up,
        if (down) R.string.overlay_scroll else R.string.overlay_scroll_up,
        scrollDown = down,
    ) {
        markInteraction()
        target?.let { finishScroll(down, it, 0.10f) } ?: showHint(R.string.action_unavailable)
    }

    private fun tools(): List<OverlayTool> = when (mode) {
        AppMode.NOTES -> listOf(
            action(R.drawable.ic_overlay_undo, R.string.overlay_undo, PenAction.UNDO),
            action(R.drawable.ic_overlay_redo, R.string.overlay_redo, PenAction.REDO),
            OverlayTool(R.drawable.ic_overlay_pen, R.string.overlay_pen_options, activate = ::togglePenOptions),
            action(R.drawable.ic_overlay_highlight, R.string.overlay_highlighter, PenAction.HIGHLIGHTER),
            action(R.drawable.ic_overlay_lasso, R.string.overlay_lasso, PenAction.LASSO),
        )
        AppMode.BROWSER -> listOf(
            action(R.drawable.ic_overlay_back, R.string.overlay_back, PenAction.BACK),
            action(R.drawable.ic_overlay_forward, R.string.overlay_forward, PenAction.FORWARD),
            action(R.drawable.ic_overlay_reload, R.string.overlay_reload, PenAction.RELOAD),
            action(R.drawable.ic_overlay_tab, R.string.overlay_tab, PenAction.NEW_TAB),
        )
        AppMode.READING_MEDIA -> listOf(
            action(R.drawable.ic_overlay_highlight, R.string.overlay_highlight, PenAction.HIGHLIGHT),
            action(R.drawable.ic_overlay_screenshot, R.string.overlay_screenshot, PenAction.SCREENSHOT),
            action(R.drawable.ic_overlay_media, R.string.overlay_media, PenAction.PLAY_PAUSE),
            action(R.drawable.ic_overlay_seek, R.string.overlay_seek, PenAction.SEEK_FORWARD),
        )
        AppMode.IDLE -> listOf(
            action(R.drawable.ic_overlay_back, R.string.overlay_back, PenAction.BACK),
            action(R.drawable.ic_overlay_screenshot, R.string.overlay_screenshot, PenAction.SCREENSHOT),
        )
    }.let { tools ->
        val index = if (mode == AppMode.NOTES) 2 else 0
        tools.take(index) + listOf(scrollTool(false), scrollTool(true)) + tools.drop(index)
    }

    private fun penTools(returnToTools: Boolean = false): List<OverlayTool> {
        val choices = listOf(
            action(R.drawable.ic_overlay_pen, R.string.overlay_pen_select, PenAction.PEN),
            action(R.drawable.ic_overlay_swatch, R.string.overlay_black, PenAction.PEN_BLACK, 0xff101113.toInt()),
            action(R.drawable.ic_overlay_swatch, R.string.overlay_blue, PenAction.PEN_BLUE, 0xff63a0ff.toInt()),
            action(R.drawable.ic_overlay_swatch, R.string.overlay_red, PenAction.PEN_RED, 0xffff6c6c.toInt()),
            action(R.drawable.ic_overlay_thin, R.string.overlay_thin, PenAction.PEN_WIDTH_2PT),
            action(R.drawable.ic_overlay_thick, R.string.overlay_thick, PenAction.PEN_WIDTH_5PT),
        )
        if (!returnToTools) return choices
        return listOf(OverlayTool(R.drawable.ic_overlay_back, R.string.overlay_back_to_tools) {
            (toolbar?.view as? Capsule)?.let { fillCapsule(it, tools(), vertical = false, primary = true) }
        }) + choices
    }

    private fun capsule(tools: List<OverlayTool>, vertical: Boolean, primary: Boolean = false) =
        Capsule(service, ::fadeFromOutsideTouch, ::insideToolbarTouch).also { fillCapsule(it, tools, vertical, primary) }

    private fun fillCapsule(capsule: Capsule, tools: List<OverlayTool>, vertical: Boolean, primary: Boolean = false) {
        capsule.removeAllViews()
        val pad = dp(STRIP_PADDING_DP)
        val row = LinearLayout(service).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        }
        val size = dp(BUTTON_DP)
        for (tool in tools) {
            val button = ToolButton(service, tool, scrollPress)
            if (tool.label == R.string.overlay_pen_options) button.tag = PEN_TAG
            row.addView(button, LinearLayout.LayoutParams(size, size))
        }
        val scroll = if (vertical) ScrollView(service).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        } else HorizontalScrollView(service).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        }
        val strip = LinearLayout(service).apply {
            orientation = row.orientation
            setPadding(pad, pad, pad, pad)
            if (primary) {
                val gear = ToolButton(service, OverlayTool(R.drawable.ic_overlay_settings, R.string.dock_settings, activate = ::toggleSettings))
                addView(gear, LinearLayout.LayoutParams(size, size))
            }
            val cross = LinearLayout.LayoutParams.MATCH_PARENT
            addView(scroll, if (vertical) LinearLayout.LayoutParams(cross, 0, 1f) else LinearLayout.LayoutParams(0, cross, 1f))
        }
        capsule.addView(strip, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun insideToolbarTouch(time: Long) {
        lastInsideDown = time
        restoreFade()
        markInteraction()
    }

    private fun fadeFromOutsideTouch(time: Long) {
        if (toolbar == null || suspended || time == lastInsideDown) return
        dimmed = true
        toolbar?.view?.alpha = FADED_ALPHA
        options?.view?.alpha = FADED_ALPHA
        deadlines.set(fadeDeadline, SystemClock.uptimeMillis() + FADE_MS, ::restoreFade)
    }

    private fun restoreFade() {
        deadlines.remove(fadeDeadline)
        dimmed = false
        toolbar?.view?.alpha = 1f
        options?.view?.alpha = 1f
    }

    private fun markInteraction() {
        deadlines.remove(idleDeadline)
        if (!available) return
        edge.alpha = 1f
        edge.compact = false
        if ((settings.fade || settings.dots) && !edge.isPressed && !scrollPress.active) {
            deadlines.set(idleDeadline, SystemClock.uptimeMillis() + settings.delayMs, ::goIdle)
        }
    }

    private fun goIdle() {
        if (!available) return
        if (settings.dots) {
            closeToolbar()
            edge.compact = true
        }
        if (settings.fade) edge.alpha = 0.36f
    }

    private fun showRipple(symbol: Int) {
        val current = screen ?: return
        ripple?.remove()
        ripple = null
        val center = pill(current).center()
        val box = dp(60)
        val bounds = current.safe.place(center.x - box / 2, center.y - box / 2, box, box)
        val point = PixelPoint(center.x - bounds.left, center.y - bounds.top)
        val feedback = OverlayWindow(manager, GestureRipple(service, point, symbol), service.getText(R.string.overlay_toolbar), passive = true)
        if (!feedback.place(bounds, current.display)) return
        ripple = feedback
        deadlines.set(feedbackDeadline, SystemClock.uptimeMillis() + RIPPLE_MS) {
            ripple?.remove()
            ripple = null
        }
    }

    private fun showHint(text: Int, click: (() -> Unit)? = null) {
        val current = screen ?: return
        hint?.remove()
        hint = null
        val label = TextView(service).apply {
            setText(text)
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                setColor(0xed1e1e1e.toInt())
                cornerRadius = dp(18).toFloat()
            }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            if (click != null) {
                minHeight = dp(BUTTON_DP)
                setOnClickListener { click() }
            }
        }
        label.measure(
            View.MeasureSpec.makeMeasureSpec(minOf(current.safe.width, dp(280)), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(current.safe.height, View.MeasureSpec.AT_MOST),
        )
        val anchor = toolbarBounds ?: pill(current)
        val center = anchor.center()
        val gap = dp(DOCK_GAP_DP)
        val below = anchor.bottom + gap
        val y = if (below + label.measuredHeight <= current.safe.bottom) below else anchor.top - gap - label.measuredHeight
        val bounds = current.safe.place(center.x - label.measuredWidth / 2, y, label.measuredWidth, label.measuredHeight)
        val message = OverlayWindow(manager, label, service.getText(R.string.overlay_toolbar), passive = click == null)
        if (!message.place(bounds, current.display)) return
        hint = message
        deadlines.set(hintDeadline, SystemClock.uptimeMillis() + HINT_MS) {
            hint?.remove()
            hint = null
        }
    }

    private fun clearTransientFeedback() {
        deadlines.remove(feedbackDeadline)
        deadlines.remove(hintDeadline)
        ripple?.remove()
        hint?.remove()
        ripple = null
        hint = null
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).roundToInt()

    private companion object {
        const val BUTTON_DP = 48
        const val STRIP_PADDING_DP = 5
        const val DOCK_GAP_DP = 8
        const val FADED_ALPHA = 0.2f
        const val FADE_MS = 1500L
        const val HINT_MS = 1800L
        const val PEN_TAG = "pen-options"
    }
}
