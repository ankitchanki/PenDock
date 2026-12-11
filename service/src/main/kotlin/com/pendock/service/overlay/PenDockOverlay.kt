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
import android.widget.ImageView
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
import com.pendock.core.profile.AppProfile
import com.pendock.core.profile.ProfileFile
import com.pendock.core.profile.ScrollMode
import com.pendock.core.profile.TapBinding
import com.pendock.core.profile.TapGesture
import com.pendock.core.profile.TapKind
import com.pendock.core.profile.dockTools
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
    private val runScroll: (Boolean, TargetWindows.Identity, Float) -> Unit,
    liveScroll: (Boolean, TargetWindows.Identity, Float) -> Boolean,
    private val touched: (Boolean) -> Unit,
    private val profileFile: () -> ProfileFile?,
    private val editProfile: (String, (AppProfile) -> AppProfile) -> Unit,
    private val selectedAppsOnly: (String, Boolean) -> Unit,
    private val installedApps: () -> List<Pair<String, String>>,
    private val profileFiles: (Boolean) -> Unit,
    private val showsDock: (String?) -> Boolean,
    private val mapControl: (PenAction, TargetWindows.Identity, PixelBounds?) -> Boolean,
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
    private enum class Menu { SCROLL, PEN, COLORS, SETTINGS, TOOLS, PLACEMENT, APP, APPS, FILES }

    private var menu: Menu? = null
    private var menuWindow: OverlayWindow? = null
    private data class MappingMenu(val button: View, val height: Int)
    private var mappingMenu: MappingMenu? = null
    private var unlockWindow: OverlayWindow? = null
    private var locked = preferences.getBoolean("toolbar_locked", false)
    private var floating = recallFloating()
    private data class Drag(val previous: FloatingPosition?, val offsetX: Int, val offsetY: Int)
    private var toolbarDrag: Drag? = null
    private var ripple: OverlayWindow? = null
    private var hint: OverlayWindow? = null
    private var draggingFrom: DockPosition? = null
    private var floatingDragOrigin: FloatingPosition? = null
    private var floatingDragPoint: PixelPoint? = null
    private var position = recallPosition()
    private var dimmed = false
    private var minimized = false
    private var lastInsideDown = Long.MIN_VALUE
    private val scrollPress = DockScrollPress(deadlines, { target }, ::dp, liveScroll, ::finishScroll, ::markInteraction)
    private var penTarget: TargetWindows.Identity? = null
    private var penPane: PixelBounds? = null
    private val penPalette = PenPalette(service, manager, preferences, deadlines, runAction,
        ::openPenSetup, { identity, pinned -> editProfile(identity.packageName) { it.copy(penPalettePinned = pinned) } })

    private val gripDrag = object : ToolbarDrag {
        override fun start(point: PixelPoint) {
            val bar = toolbarBounds ?: return
            toolbarDrag = Drag(floating, point.x - bar.left, point.y - bar.top)
            closeMenu()
            clearTransientFeedback()
            markInteraction()
        }

        override fun move(point: PixelPoint) {
            val drag = toolbarDrag ?: return
            val safe = screen?.let(::usablePane) ?: return
            val becomingFloating = floating == null
            val width = toolExtent().coerceAtMost(safe.width)
            val center = PixelPoint(point.x - drag.offsetX + width / 2, point.y - drag.offsetY + stripWidth() / 2)
            floating = FloatingPosition.at(center, safe)
            if (becomingFloating) rebuildToolbar()
            relayout()
        }

        override fun finish(point: PixelPoint?) {
            val drag = toolbarDrag ?: return
            if (point != null) move(point)
            toolbarDrag = null
            val wasVertical = vertical
            if (point == null) {
                floating = drag.previous
            } else {
                val safe = screen?.let(::usablePane)
                val atEdge = safe?.let { DockPosition.nearEdge(point, it, dp(BUTTON_DP), dp(SNAP_DP)) }
                if (atEdge != null) {
                    position = atEdge
                    floating = null
                    savePosition()
                } else if (safe != null) {
                    toolbarBounds?.center()?.let { floating = FloatingPosition.at(it, safe) }
                }
                saveFloating()
            }
            if (wasVertical != vertical) rebuildToolbar()
            relayout()
            markInteraction()
        }
    }

    private val vertical: Boolean get() = floating == null

    private val edge = EdgePill(
        service,
        recognizerEdge = onEdge,
        cancelPress = cancelEdge,
        beginDrag = {
            closeToolbar()
            draggingFrom = position
            floatingDragOrigin = floating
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
            if (enabled && !edge.isAttachedToWindow && toolbar?.view?.isAttachedToWindow != true) refreshScreen()
            if (enabled) refreshPenTarget()
            return
        }
        available = enabled
        watchWindowBounds(enabled)
        if (enabled) {
            keyboard = windows.inputMethodBounds()
            refreshScreen()
            refreshPenTarget()
            markInteraction()
        } else {
            deadlines.remove(idleDeadline)
            penTarget = null
            penPane = null
            layoutPenPalette()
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
            closeToolbar(minimize = true)
            showRipple(R.drawable.ic_overlay_pen)
            return
        }
        if (openToolbar()) showRipple(R.drawable.ic_overlay_pen)
    }

    fun restoreAfterMapping(expected: TargetWindows.Identity, action: PenAction, saved: Boolean) {
        if (!available || suspended || toolbar != null || !openToolbar(expected)) return
        markInteraction()
        if (action == PenAction.PEN || action.inkColor != null) showMenu(Menu.PEN)
        if (saved) showHint(service.getString(R.string.mapper_action_saved, action.label(service)))
    }

    private fun openToolbar(expected: TargetWindows.Identity? = null): Boolean {
        refreshScreen()
        val current = windows.snapshot()
        if ((expected != null && current?.identity != expected) || !showsDock(current?.identity?.packageName)) return false
        target = current?.identity
        pane = current?.bounds
        mode = current?.identity?.packageName?.let(modeFor) ?: AppMode.IDLE
        return buildToolbar()
    }

    fun closeToolbar(minimize: Boolean = false) {
        deadlines.remove(fadeDeadline)
        dimmed = false
        scrollPress.cancel()
        toolbarDrag?.let { floating = it.previous }
        toolbarDrag = null
        closeMenu()
        minimized = minimize
        unlockWindow?.remove()
        unlockWindow = null
        val previous = toolbar
        toolbar = null
        previous?.remove()
        toolbarBounds = null
        target = null
        pane = if (floating != null && available) windows.focusedIdentity()?.let { windows.boundsOf(it.windowId) } else null
        edge.contentDescription = service.getText(R.string.overlay_open)
        screen?.takeIf { available }?.let(::placeHandle)
        layoutPenPalette()
    }

    fun closePenPalette() = penPalette.dismiss()

    val penPaletteOpen get() = penPalette.expanded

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
        val previousPenPane = penPane
        if (penTarget?.windowId == windowId) {
            penPane = windows.boundsOf(windowId)
            if (penPane == null) {
                penTarget = null
                closePenPalette()
            }
        }
        if (keyboardChanged || pane != currentPane || penPane != previousPenPane) relayout()
    }

    fun onConfigurationChanged() {
        // View dimensions and touch slop belong to the density at which the views were constructed.
        edge.abandonTouch()
        penPalette.dismiss()
        closeToolbar()
        clearTransientFeedback()
        screen = null
        edge.invalidate()
        refreshScreen()
        markInteraction()
    }

    fun onActionResult(result: ActionResult, identity: TargetWindows.Identity?, action: PenAction?, openMapper: (() -> Unit)?) {
        if (!available) return
        if (result == ActionResult.ACCEPTED && identity != null && action?.inkColor != null) {
            penPalette.onColorAccepted(identity, action)
        }
        if ((toolbar == null && !penPalette.expanded) || result != ActionResult.ACCEPTED) {
            showRipple(if (result == ActionResult.ACCEPTED) R.drawable.ic_overlay_check else R.drawable.ic_overlay_info)
        }
        when (result) {
            ActionResult.ACCEPTED -> Unit
            ActionResult.UNMAPPED -> showHint(R.string.overlay_not_mapped, openMapper.takeUnless { locked })
            ActionResult.UNAVAILABLE -> showHint(
                if (openMapper != null && !locked) R.string.overlay_unavailable_mapping else R.string.action_unavailable,
                openMapper.takeUnless { locked },
            )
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
        toolbar?.setTouchable(!suspended && !locked)
        unlockWindow?.setTouchable(!suspended)
        menuWindow?.setTouchable(!suspended && !locked)
        penPalette.setTouchable(!suspended && !locked)
        hint?.setTouchable(!suspended)
    }

    private fun recallPosition(): DockPosition {
        val storedEdge = preferences.getString("edge", null)
        val side = DockEdge.entries.firstOrNull { it.name == storedEdge } ?: DockEdge.RIGHT
        val fraction = preferences.getFloat("fraction", 0.5f)
        return DockPosition(side, if (fraction in 0f..1f) fraction else 0.5f)
    }

    private fun recallFloating(): FloatingPosition? {
        val x = preferences.getFloat("toolbar_x", -1f)
        val y = preferences.getFloat("toolbar_y", -1f)
        return if (x in 0f..1f && y in 0f..1f) FloatingPosition(x, y) else null
    }

    private fun saveFloating() {
        preferences.edit().apply {
            val point = floating
            if (point == null) remove("toolbar_x").remove("toolbar_y")
            else putFloat("toolbar_x", point.x).putFloat("toolbar_y", point.y)
        }.apply()
    }

    private fun savePosition() {
        preferences.edit().putString("edge", position.edge.name).putFloat("fraction", position.fraction).apply()
    }

    private fun dragTo(point: PixelPoint) {
        val safe = screen?.let { if (floating != null) usablePane(it) else it.safe.avoid(keyboard) } ?: return
        if (floatingDragOrigin != null) {
            floatingDragPoint = point
            floating = FloatingPosition.at(point, safe)
        } else {
            position = DockPosition.nearest(point, safe, dp(BUTTON_DP))
        }
        relayout()
    }

    private fun endDrag(save: Boolean) {
        if (save) {
            val safe = screen?.let(::usablePane)
            val point = floatingDragPoint
            if (safe != null && point != null) {
                DockPosition.nearEdge(point, safe, dp(BUTTON_DP), dp(SNAP_DP))?.let {
                    position = it
                    floating = null
                }
            }
            savePosition()
            saveFloating()
        } else {
            draggingFrom?.let { position = it }
            floating = floatingDragOrigin
        }
        draggingFrom = null
        floatingDragOrigin = null
        floatingDragPoint = null
        relayout()
    }

    private fun refreshScreen() {
        if (!available) return
        val current = OverlayScreen.read(manager, edge.takeIf(View::isAttachedToWindow)) ?: return
        if (screen == current && (edge.isAttachedToWindow || toolbar?.view?.isAttachedToWindow == true)) return
        screen = current
        relayout()
    }

    private fun relayout() {
        if (!available) return
        val current = screen ?: return
        placeHandle(current)
        val bar = toolbar ?: return layoutPenPalette()
        val safe = usablePane(current) ?: return closeToolbar()
        val size = dp(BUTTON_DP)
        if (safe.width < size || safe.height < size) return closeToolbar()
        val bounds = placeToolbar(safe, current)
        if (!bar.place(bounds, current.display)) return closeToolbar()
        toolbarBounds = bounds
        val panel = menuWindow
        if (panel != null) {
            val panelBounds = mappingMenu?.let { placeMappingMenu(safe, bounds, it) }
                ?: menu?.let { placeMenu(it, safe, bounds) }
            if (panelBounds == null || !panel.place(panelBounds, current.display)) closeMenu()
        }
        placeUnlock(bounds, current)
        layoutPenPalette()
    }

    private fun buildToolbar(): Boolean {
        val current = screen ?: return false
        val safe = usablePane(current) ?: return false
        val size = dp(BUTTON_DP)
        if (safe.width < size || safe.height < size) return false
        val tools = tools()
        primaryToolCount = tools.size + 3
        val capsule = capsule(tools, vertical, primary = true)
        val bounds = placeToolbar(safe, current)
        val bar = OverlayWindow(manager, capsule, service.getText(R.string.overlay_toolbar), watchesOutsideTouch = true)
        bar.setTouchable(!suspended && !locked)
        if (!bar.place(bounds, current.display)) return false
        toolbar = bar
        toolbarBounds = bounds
        minimized = false
        placeUnlock(bounds, current)
        edge.contentDescription = service.getText(R.string.overlay_close)
        placeHandle(current)
        layoutPenPalette()
        return true
    }

    private fun rebuildToolbar() {
        val capsule = toolbar?.view as? Capsule ?: return
        val tools = tools()
        primaryToolCount = tools.size + 3
        fillCapsule(capsule, tools, vertical, primary = true)
    }

    fun onProfilesChanged(previous: ProfileFile?, current: ProfileFile) {
        val name = target?.packageName ?: return
        val before = previous?.profileFor(name) ?: AppProfile(name)
        val after = current.profileFor(name) ?: AppProfile(name)
        if (before.dockTools() != after.dockTools() || mode != after.mode) {
            mode = after.mode
            rebuildToolbar()
            relayout()
        }
        layoutPenPalette()
    }

    private fun toggleFloating() {
        if (floating != null) return showHint(R.string.dock_move_or_place)
        val bar = toolbarBounds ?: return
        val safe = screen?.let(::usablePane) ?: return
        closeMenu()
        floating = FloatingPosition.at(bar.center(), safe)
        saveFloating()
        rebuildToolbar()
        relayout()
        markInteraction()
    }

    private fun setLocked(enabled: Boolean) {
        if (locked == enabled) return
        locked = enabled
        preferences.edit().putBoolean("toolbar_locked", locked).apply()
        scrollPress.cancel()
        closeMenu()
        clearTransientFeedback()
        rebuildToolbar()
        relayout()
        updateTouchability()
        markInteraction()
    }

    fun refreshPenTarget() {
        val follow = available && (penPalette.expanded || profileFile()?.profiles.orEmpty().any { it.penPalettePinned == true })
        val identity = if (follow) windows.focusedIdentity() else null
        penPane = identity?.let { windows.boundsOf(it.windowId) }
        penTarget = identity
        if (target != null && follow && target != identity) closeToolbar() else layoutPenPalette()
    }

    private fun layoutPenPalette() {
        val current = screen
        val identity = if (available && !locked) target ?: penTarget else null
        val bounds = if (identity != null && current != null) {
            paneWithinScreen(current, if (identity == target) pane else penPane)
        } else null
        val profile = identity?.let { profileFile()?.profileFor(it.packageName) }
        penPalette.update(identity, profile, bounds.takeIf { showsDock(identity?.packageName) }, current?.display,
            current?.takeIf { identity != null }?.let(::pill))
    }

    private fun openPenSetup(identity: TargetWindows.Identity) {
        penPalette.dismiss()
        if (toolbar != null && target != identity) closeToolbar()
        if (toolbar != null || openToolbar(identity)) showMenu(Menu.PEN)
    }

    private fun togglePenPalette(source: View? = null) {
        val point = source?.let { view ->
            val location = IntArray(2).also(view::getLocationOnScreen)
            PixelPoint(location[0] + view.width / 2, location[1] + view.height / 2)
        } ?: toolbarBounds?.center()
        if (target != null) {
            penTarget = target
            penPane = pane
        }
        closeMenu()
        layoutPenPalette()
        penPalette.toggle(point)
    }

    private fun placeUnlock(bar: PixelBounds, current: OverlayScreen) {
        if (!locked) {
            unlockWindow?.remove()
            unlockWindow = null
            return
        }
        val size = dp(BUTTON_DP)
        val pad = dp(STRIP_PADDING_DP)
        val x = bar.left + pad + if (vertical) 0 else size
        val y = bar.top + pad + if (vertical) size else 0
        val bounds = bar.place(x, y, size, size)
        val button = unlockWindow ?: OverlayWindow(manager, ToolButton(service, OverlayTool(
            R.drawable.ic_overlay_lock, R.string.overlay_unlock_hold,
        ) { showHint(R.string.overlay_unlock_hold) }).apply {
            setOnLongClickListener {
                setLocked(false)
                true
            }
        }, service.getText(R.string.overlay_unlock_hold)).also { unlockWindow = it }
        button.setTouchable(!suspended)
        if (!button.place(bounds, current.display)) {
            unlockWindow = null
            locked = false
            preferences.edit().putBoolean("toolbar_locked", false).apply()
            rebuildToolbar()
            updateTouchability()
        }
    }

    private fun usablePane(current: OverlayScreen) = paneWithinScreen(current, pane)

    private fun paneWithinScreen(current: OverlayScreen, app: PixelBounds?): PixelBounds? {
        if (app == null) return current.safe.avoid(keyboard)
        val left = maxOf(app.left, current.safe.left)
        val right = minOf(app.right, current.safe.right)
        val top = maxOf(app.top, current.safe.top)
        val bottom = minOf(app.bottom, current.safe.bottom)
        if (right <= left || bottom <= top) return null
        return PixelBounds(left, top, right, bottom).avoid(keyboard)
    }

    private fun placeHandle(current: OverlayScreen) {
        if (floating != null && toolbar != null) {
            edgeWindow.remove()
            return
        }
        edge.edge = if (floating != null) DockEdge.TOP else position.edge
        edge.floatingHandle = floating != null
        edge.compact = minimized || floating != null
        edgeWindow.place(pill(current), current.display)
    }

    private fun pill(current: OverlayScreen): PixelBounds {
        val safe = (if (floating != null) usablePane(current) else current.safe.avoid(keyboard)) ?: current.safe
        val size = dp(BUTTON_DP)
        return floating?.bounds(safe, size, size) ?: position.bounds(safe, size)
    }

    private fun stripWidth() = dp(BUTTON_DP) + dp(STRIP_PADDING_DP) * 2

    private fun toolExtent() = primaryToolCount * dp(BUTTON_DP) + dp(STRIP_PADDING_DP) * 2

    private fun placeToolbar(safe: PixelBounds, current: OverlayScreen): PixelBounds {
        val free = floating
        if (free != null) return free.bounds(safe, toolExtent(), stripWidth())
        return toolbarBounds(safe, pill(current), position.edge,
            stripWidth(), toolExtent(), dp(DOCK_GAP_DP), rightDock = false)
    }

    private fun placeMenu(menu: Menu, safe: PixelBounds, bar: PixelBounds): PixelBounds {
        val width = dp(when (menu) {
            Menu.SCROLL, Menu.SETTINGS, Menu.FILES -> 252
            Menu.PEN, Menu.COLORS -> 310
            else -> 340
        })
        val height = menuHeight.takeIf { it > 0 } ?: dp(230)
        val gap = dp(DOCK_GAP_DP)
        return panelBeside(safe, bar, width, height, gap)
            ?: safe.place(bar.center().x - width / 2, bar.bottom + gap, width, height)
    }

    private fun closeMenu() {
        menu = null
        menuHeight = 0
        mappingMenu?.button?.isSelected = false
        mappingMenu = null
        val previous = menuWindow
        menuWindow = null
        previous?.remove()
        toolbar?.view?.findViewWithTag<View>(MENU_BUTTON_TAG)?.isSelected = false
    }

    private fun toggleMenu(next: Menu) {
        if (menu == next) closeMenu() else showMenu(next)
    }

    private fun showMenu(next: Menu) {
        closeMenu()
        if (locked || suspended) return
        markInteraction()
        val current = screen ?: return
        val bar = toolbarBounds ?: return
        val safe = usablePane(current) ?: return
        val name = when (next) {
            Menu.SCROLL -> R.string.overlay_scrolling
            Menu.PEN -> R.string.overlay_pen_options
            Menu.COLORS -> R.string.dock_map_colors
            Menu.SETTINGS -> R.string.dock_settings
            Menu.TOOLS -> R.string.dock_toolbar_tools
            Menu.PLACEMENT -> R.string.dock_position
            Menu.APP -> R.string.dock_this_app
            Menu.APPS -> R.string.dock_visibility
            Menu.FILES -> R.string.dock_profile_files
        }
        val back: (() -> Unit)? = when (next) {
            Menu.SCROLL, Menu.PEN, Menu.SETTINGS -> null
            Menu.COLORS -> ({ showMenu(Menu.PEN) })
            else -> ({ showMenu(Menu.SETTINGS) })
        }
        val panel = DockPanel(service, name, back)
        fillPanel(next, panel)
        val view = Capsule(service, ::fadeFromOutsideTouch, ::insideToolbarTouch, radiusDp = 18).apply {
            addView(panel.view)
        }
        val width = placeMenu(next, safe, bar).width
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(minOf(safe.height, dp(430)), View.MeasureSpec.AT_MOST))
        menuHeight = view.measuredHeight.coerceAtLeast(dp(48))
        val bounds = placeMenu(next, safe, bar)
        val window = OverlayWindow(manager, view, service.getText(name), watchesOutsideTouch = true)
        if (window.place(bounds, current.display)) {
            menu = next
            menuWindow = window
            toolbar?.view?.findViewWithTag<View>(MENU_BUTTON_TAG)?.isSelected = next == Menu.SCROLL
        }
    }

    private var menuHeight = 0

    private fun currentProfile(): AppProfile? = target?.packageName?.let { name ->
        profileFile()?.profileFor(name) ?: AppProfile(name, mode)
    }

    private fun updateCurrent(edit: (AppProfile) -> AppProfile) {
        val name = target?.packageName ?: return
        editProfile(name, edit)
    }

    private fun startMapping(action: PenAction) {
        val identity = target ?: return showHint(R.string.action_unavailable)
        val bar = toolbarBounds
        closeMenu()
        if (!mapControl(action, identity, bar)) showHint(R.string.action_unavailable)
    }

    private fun fillPanel(next: Menu, panel: DockPanel) {
        val profile = currentProfile()
        when (next) {
            Menu.SETTINGS -> {
                val pages = listOf(
                    R.string.dock_toolbar_tools to Menu.TOOLS, R.string.overlay_pen_options to Menu.PEN,
                    R.string.overlay_scrolling to Menu.SCROLL, R.string.dock_position to Menu.PLACEMENT,
                    R.string.dock_this_app to Menu.APP, R.string.dock_visibility to Menu.APPS,
                )
                for (group in pages.chunked(2)) panel.row {
                    group.forEach { (label, page) ->
                        addView(panel.button(panel.text(label)) { showMenu(page) }, LinearLayout.LayoutParams(0, dp(48), 1f))
                    }
                }
            }
            Menu.PLACEMENT -> settings.placement(panel, position.edge.takeIf { floating == null }, { edge ->
                position = position.copy(edge = edge)
                savePosition()
                if (floating != null) {
                    floating = null
                    saveFloating()
                    rebuildToolbar()
                }
                relayout()
                markInteraction()
            }, ::markInteraction)
            Menu.SCROLL -> {
                val scrollMode = profile?.scrollMode ?: ScrollMode.AUTO
                panel.choices(
                    listOf(R.string.dock_scroll_auto, R.string.dock_scroll_one, R.string.dock_scroll_two).map(panel::text),
                    scrollMode.ordinal,
                ) { index -> updateCurrent { it.copy(scrollMode = ScrollMode.entries[index]) } }
                for (down in listOf(false, true)) panel.row {
                    addView(ToolButton(service, scrollTool(down), scrollPress),
                        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(BUTTON_DP)))
                }
                panel.caption(panel.text(R.string.dock_two_finger_hint))
            }
            Menu.PEN -> {
                panel.option(panel.text(R.string.dock_map_pen)) { startMapping(PenAction.PEN) }
                panel.option(panel.text(R.string.dock_map_colors)) { showMenu(Menu.COLORS) }
                panel.option(panel.text(R.string.dock_open_palette)) { togglePenPalette() }
                panel.caption(panel.text(R.string.dock_pen_handle_position))
                panel.choices(listOf(R.string.dock_left, R.string.dock_top, R.string.dock_right, R.string.dock_bottom)
                    .map(panel::text), penPalette.handleEdge?.ordinal) { penPalette.moveToEdge(DockEdge.entries[it]) }
                panel.toggle(panel.text(R.string.dock_lock_pen_position), penPalette.positionLocked, penPalette::lockPosition)
            }
            Menu.COLORS -> {
                for (color in PenAction.entries.filter { it.inkColor != null }) panel.option(
                    service.getString(R.string.mapper_map_action, color.label(service)),
                ) { startMapping(color) }
            }
            Menu.TOOLS -> {
                if (profile == null) panel.caption(panel.text(R.string.action_unavailable))
                else editTools(panel, profile)
            }
            Menu.APP -> {
                if (profile == null) panel.caption(panel.text(R.string.action_unavailable))
                else editApp(panel, profile)
            }
            Menu.APPS -> {
                val file = profileFile()
                if (file != null && profile != null) {
                    panel.toggle(panel.text(R.string.dock_selected_apps), file.selectedAppsOnly) {
                        selectedAppsOnly(profile.packageName, it)
                    }
                    for ((name, label) in installedApps()) {
                        panel.toggle(label, file.profileFor(name)?.showDock == true) { enabled ->
                            editProfile(name) { it.copy(showDock = enabled) }
                        }
                    }
                }
            }
            Menu.FILES -> {
                panel.option(panel.text(R.string.dock_import_profiles)) { profileFiles(false) }
                panel.option(panel.text(R.string.dock_export_profiles)) { profileFiles(true) }
            }
        }
    }

    private fun editTools(panel: DockPanel, profile: AppProfile) {
        var tools = profile.dockTools()
        val header = panel.content.childCount
        fun render() {
            val count = panel.content.childCount - header
            if (count > 0) panel.content.removeViews(header, count)
            fun save(next: List<PenAction>) {
                tools = next
                updateCurrent { it.copy(toolbar = next) }
                render()
            }
            for ((index, action) in tools.withIndex()) panel.row {
                addView(panel.label(action.label(service)), LinearLayout.LayoutParams(0, -2, 1f))
                listOf("↑", "↓", "×").forEachIndexed { button, glyph ->
                    addView(panel.button(glyph) {
                        val next = tools.toMutableList()
                        val removed = next.removeAt(index)
                        if (button != 2) next.add(index + if (button == 0) -1 else 1, removed)
                        save(next)
                    }.apply {
                        isEnabled = when (button) {
                            0 -> index > 0
                            1 -> index < tools.lastIndex
                            else -> true
                        }
                        val description = when (button) {
                            0 -> R.string.dock_move_up
                            1 -> R.string.dock_move_down
                            else -> R.string.dock_remove_tool
                        }
                        contentDescription = service.getString(description, action.label(service))
                    }, LinearLayout.LayoutParams(dp(48), dp(48)))
                }
            }
            panel.picker(panel.text(R.string.dock_add_tools), PenAction.entries.filterNot(tools::contains),
                { it.label(service) }) { save(tools + it) }
            panel.option(panel.text(R.string.dock_reset_tools)) {
                tools = profile.mode.dockTools()
                updateCurrent { it.copy(toolbar = null) }
                render()
            }
        }
        render()
    }

    private fun editApp(panel: DockPanel, profile: AppProfile) {
        panel.caption(installedApps().firstOrNull { it.first == profile.packageName }?.second ?: profile.packageName)
        panel.toggle(panel.text(R.string.dock_own_button), profile.ownsButton) { enabled ->
            updateCurrent { it.copy(ownsButton = enabled) }
        }
        panel.picker(panel.text(R.string.dock_app_mode), AppMode.entries, { it.name.lowercase().replace('_', ' ') }) { mode ->
            updateCurrent { it.copy(mode = mode) }
        }
        val directions = listOf(R.string.dock_single_tap, R.string.dock_double_tap, R.string.dock_triple_tap)
        for (gesture in TapGesture.entries) {
            val options = listOf(TapBinding(TapKind.TOOLBAR), TapBinding(TapKind.DISABLED)) +
                PenAction.entries.map { TapBinding(TapKind.ACTION, it) }
            fun label(binding: TapBinding) = binding.action?.label(service) ?: panel.text(
                if (binding.kind == TapKind.TOOLBAR) R.string.overlay_open else R.string.dock_no_action,
            )
            val title = panel.text(directions[gesture.ordinal])
            panel.picker("$title · ${label(profile.binding(gesture))}", options, ::label,
                selectedLabel = { "$title · ${label(it)}" }) { binding ->
                updateCurrent { it.copy(taps = it.taps + (gesture to binding)) }
            }
        }
        val hold = profile.holdAction?.label(service) ?: panel.text(R.string.dock_no_action)
        val title = panel.text(R.string.dock_hold)
        fun holdLabel(action: PenAction?) = action?.label(service) ?: panel.text(R.string.dock_no_action)
        panel.picker("$title · $hold", listOf(null) + PenAction.entries, ::holdLabel,
            selectedLabel = { "$title · ${holdLabel(it)}" }) { action ->
            updateCurrent { it.copy(holdAction = action) }
        }
        panel.option(panel.text(R.string.dock_profile_files)) { showMenu(Menu.FILES) }
    }

    private fun placeMappingMenu(safe: PixelBounds, bar: PixelBounds, mapping: MappingMenu): PixelBounds? {
        val button = mapping.button
        if (!button.isAttachedToWindow || button.width == 0 || button.height == 0) return null
        val location = IntArray(2).also(button::getLocationOnScreen)
        val anchor = PixelPoint(location[0] + button.width / 2, location[1] + button.height / 2)
        if (anchor.x !in bar.left until bar.right || anchor.y !in bar.top until bar.bottom) return null
        return panelBeside(safe, bar, dp(250), mapping.height, dp(DOCK_GAP_DP), anchor, preferVertical = !vertical)
    }

    private fun openMappingMenu(action: PenAction, icon: Int, button: View) {
        if (locked || suspended) return
        if (target == null) return showHint(R.string.action_unavailable)
        if (mappingMenu?.button === button) return closeMenu()
        closeMenu()
        clearTransientFeedback()
        restoreFade()
        markInteraction()
        val current = screen ?: return
        val bar = toolbarBounds ?: return
        val safe = usablePane(current) ?: return
        val label = service.getString(R.string.mapper_map_action, action.label(service))
        val view = Capsule(service, ::fadeFromOutsideTouch, ::insideToolbarTouch, radiusDp = 16).apply {
            addView(LinearLayout(service).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                addView(ImageView(service).apply {
                    setImageResource(icon)
                    setColorFilter(0xffb7dbca.toInt())
                }, LinearLayout.LayoutParams(dp(22), dp(22)))
                addView(LinearLayout(service).apply {
                    orientation = LinearLayout.VERTICAL
                    setPaddingRelative(dp(12), 0, 0, 0)
                    addView(TextView(service).apply {
                        text = label
                        setTextColor(Color.WHITE)
                        textSize = 15f
                    })
                    addView(TextView(service).apply {
                        setText(R.string.mapper_choose_app_control)
                        setTextColor(0xffc4cdc6.toInt())
                        textSize = 12f
                    })
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            })
            isFocusable = true
            contentDescription = label
            setOnClickListener { startMapping(action) }
        }
        view.measure(View.MeasureSpec.makeMeasureSpec(minOf(dp(250), safe.width), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(safe.height, View.MeasureSpec.AT_MOST))
        val mapping = MappingMenu(button, view.measuredHeight)
        val bounds = placeMappingMenu(safe, bar, mapping) ?: return showHint(R.string.action_unavailable)
        val window = OverlayWindow(manager, view, label, watchesOutsideTouch = true)
        if (window.place(bounds, current.display)) {
            menuWindow = window
            mappingMenu = mapping
            button.isSelected = true
        }
    }

    private fun actionTool(action: PenAction) = OverlayTool(
        action.icon(), action.labelId(), action.inkColor,
        hold = if (action.canMapFromDock && !action.isScroll) {
            { button -> openMappingMenu(action, action.icon(), button) }
        } else null,
    ) {
        if (mappingMenu != null) closeMenu()
        restoreFade()
        runAction(action, target)
    }

    private fun finishScroll(down: Boolean, identity: TargetWindows.Identity, fraction: Float) {
        runScroll(down, identity, fraction)
    }

    private fun scrollTool(down: Boolean): OverlayTool = OverlayTool(
        if (down) R.drawable.ic_overlay_scroll else R.drawable.ic_overlay_scroll_up,
        if (down) R.string.overlay_scroll else R.string.overlay_scroll_up,
        scrollDown = down,
    ) {
        markInteraction()
        target?.let { finishScroll(down, it, 0.10f) } ?: showHint(R.string.action_unavailable)
    }

    private fun tools(): List<OverlayTool> {
        val configured = currentProfile()?.dockTools() ?: mode.dockTools()
        return configured.map { action ->
            when (action) {
                PenAction.SCROLL_DOWN -> OverlayTool(R.drawable.ic_overlay_scroll_menu, R.string.overlay_scrolling) {
                    toggleMenu(Menu.SCROLL)
                }
                PenAction.SCROLL_UP -> scrollTool(false)
                PenAction.PEN -> OverlayTool(R.drawable.ic_overlay_pen, R.string.overlay_pen_options,
                    hold = { button -> openMappingMenu(action, action.icon(), button) },
                    clickedView = ::togglePenPalette) {}
                else -> actionTool(action)
            }
        } + OverlayTool(R.drawable.ic_overlay_settings, R.string.dock_settings) { toggleMenu(Menu.SETTINGS) }
    }

    private fun capsule(tools: List<OverlayTool>, vertical: Boolean, primary: Boolean = false) =
        Capsule(service, ::fadeFromOutsideTouch, ::insideToolbarTouch,
            gripDrag = gripDrag.takeIf { primary }).also { fillCapsule(it, tools, vertical, primary) }

    private fun fillCapsule(capsule: Capsule, tools: List<OverlayTool>, vertical: Boolean, primary: Boolean) {
        capsule.removeAllViews()
        val pad = dp(STRIP_PADDING_DP)
        val row = LinearLayout(service).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            if (primary && locked) {
                alpha = 0.4f
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        }
        val size = dp(BUTTON_DP)
        for (tool in tools) {
            val button = ToolButton(service, tool, scrollPress)
            if (tool.label == R.string.overlay_scrolling) button.tag = MENU_BUTTON_TAG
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
                val grip = ToolButton(service, OverlayTool(R.drawable.ic_overlay_grip, R.string.overlay_move,
                    activate = ::toggleFloating)).apply {
                    tag = GRIP_TAG
                    if (locked) {
                        alpha = 0.4f
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                }
                val lock = ToolButton(service, OverlayTool(R.drawable.ic_overlay_lock_open, R.string.overlay_lock) {
                    setLocked(true)
                }).apply { if (locked) visibility = View.INVISIBLE }
                addView(grip, LinearLayout.LayoutParams(size, size))
                addView(lock, LinearLayout.LayoutParams(size, size))
            }
            val cross = LinearLayout.LayoutParams.MATCH_PARENT
            addView(scroll, if (vertical) LinearLayout.LayoutParams(cross, 0, 1f) else LinearLayout.LayoutParams(0, cross, 1f))
            if (primary) {
                val minimize = ToolButton(service, OverlayTool(R.drawable.ic_overlay_minimize, R.string.dock_minimize_toolbar) {
                    closeToolbar(minimize = true)
                })
                addView(minimize, LinearLayout.LayoutParams(size, size))
            }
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
        menuWindow?.view?.alpha = FADED_ALPHA
        deadlines.set(fadeDeadline, SystemClock.uptimeMillis() + FADE_MS, ::restoreFade)
    }

    private fun restoreFade() {
        deadlines.remove(fadeDeadline)
        dimmed = false
        toolbar?.view?.alpha = 1f
        menuWindow?.view?.alpha = 1f
    }

    private fun markInteraction() {
        deadlines.remove(idleDeadline)
        if (!available) return
        edge.alpha = 1f
        edge.compact = minimized || floating != null
        if (!dimmed) toolbar?.view?.alpha = 1f
        if ((settings.fade || settings.dots) && !edge.isPressed && !scrollPress.active && toolbarDrag == null) {
            deadlines.set(idleDeadline, SystemClock.uptimeMillis() + settings.delayMs, ::goIdle)
        }
    }

    private fun goIdle() {
        if (!available || toolbarDrag != null) return
        if (settings.dots) {
            closeToolbar(minimize = true)
        }
        if (settings.fade) {
            edge.alpha = 0.36f
            toolbar?.view?.alpha = 0.42f
        }
    }

    private fun showRipple(symbol: Int) {
        val current = screen ?: return
        ripple?.remove()
        ripple = null
        val center = (toolbarBounds ?: pill(current)).center()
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

    private fun showHint(text: Int, click: (() -> Unit)? = null) = showHint(service.getText(text), click)

    private fun showHint(text: CharSequence, click: (() -> Unit)? = null) {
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
        val anchor = penPalette.anchor ?: toolbarBounds ?: pill(current)
        val safe = usablePane(current) ?: current.safe
        val gap = dp(DOCK_GAP_DP)
        val bounds = panelBeside(safe, anchor, label.measuredWidth, label.measuredHeight, gap,
            preferVertical = floating != null) ?: safe.place(anchor.left, anchor.bottom + gap,
            label.measuredWidth, label.measuredHeight)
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
        const val STRIP_PADDING_DP = 3
        const val DOCK_GAP_DP = 8
        const val FADED_ALPHA = 0.2f
        const val FADE_MS = 1500L
        const val HINT_MS = 1800L
        const val SNAP_DP = 28
        const val MENU_BUTTON_TAG = "toolbar-scroll"
    }
}
