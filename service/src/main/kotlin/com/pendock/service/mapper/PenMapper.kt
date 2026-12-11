package com.pendock.service.mapper

import android.accessibilityservice.AccessibilityService
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.pendock.core.action.ActionPlan
import com.pendock.core.action.Anchor
import com.pendock.core.action.CoordinateMapping
import com.pendock.core.action.CoordinateTarget
import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import com.pendock.core.profile.MappingRequest
import com.pendock.service.R
import com.pendock.service.action.MappingTestResult
import com.pendock.service.overlay.OverlayScreen
import com.pendock.service.overlay.OverlayWindow
import com.pendock.service.overlay.avoid
import com.pendock.service.overlay.center
import com.pendock.service.overlay.label
import com.pendock.service.overlay.place
import com.pendock.service.window.TargetWindows
import com.pendock.storage.ProfilesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class PenMapper(
    private val service: AccessibilityService,
    private val windows: TargetWindows,
    private val store: ProfilesStore,
    private val scope: CoroutineScope,
    private val dispatch: (TargetWindows.Snapshot, CoordinateMapping, (MappingTestResult) -> Unit) -> Unit,
    private val stateChanged: () -> Unit,
) {
    private data class DockEntry(val finished: (Boolean) -> Unit)

    private data class Session(
        val token: String?,
        val request: MappingRequest,
        val baseline: ActionPlan,
        val dock: DockEntry? = null,
    ) {
        var target: TargetWindows.Snapshot? = null
        var keyboard: PixelBounds? = null
        var point = PixelPoint(0, 0)
        var anchor = Anchor.CENTER
        var manuallyAnchored = false
        var captured: CoordinateMapping? = null
        var testing = false
        var saving = false
        var lostWindow = false
        var suspended = false
    }

    private val manager = requireNotNull(service.getSystemService(WindowManager::class.java))
    private var session: Session? = null
    private var pointer: OverlayWindow? = null
    private var panel: OverlayWindow? = null
    private var controls: Controls? = null
    val active get() = session != null

    fun arm(token: String, request: MappingRequest, baseline: ActionPlan): Boolean {
        if (session != null || request.macroIndex?.let { it > baseline.macro.size } == true) return false
        session = Session(token, request, baseline)
        stateChanged()
        return true
    }

    fun startFromDock(
        request: MappingRequest,
        baseline: ActionPlan,
        target: TargetWindows.Snapshot,
        finished: (Boolean) -> Unit,
    ): Boolean {
        if (session != null || target.identity.packageName != request.packageName) return false
        val current = Session(null, request, baseline, DockEntry(finished))
        current.keyboard = windows.inputMethodBounds()
        if (target.safe.avoid(current.keyboard) == null) return false
        session = current
        stateChanged()
        activate(current, target)
        return session === current
    }

    fun close(token: String? = null) {
        val current = session ?: return
        if (token != null && token != current.token) return
        session = null
        pointer?.remove()
        panel?.remove()
        pointer = null
        panel = null
        controls = null
        stateChanged()
    }

    fun onForeground(packageName: String, windowId: Int) {
        val current = session ?: return
        if (packageName != current.request.packageName) {
            if (current.target != null || packageName != service.packageName) close()
            return
        }
        val target = current.target
        if (target == null) {
            activate(current)
        } else if (windowId >= 0 && target.identity.windowId != windowId) {
            onBoundsChanged(target.identity.windowId)
        }
    }

    fun onBoundsChanged(windowId: Int) {
        val current = session ?: return
        val target = current.target ?: return activate(current)
        if (current.lostWindow) return
        var keyboardChanged = false
        if (current.dock != null && !current.testing && !current.saving) {
            val keyboard = windows.inputMethodBounds()
            if (keyboard != current.keyboard) {
                current.keyboard = keyboard
                keyboardChanged = true
                if (target.identity.windowId != windowId) {
                    return reflow(current, target)
                }
            }
        }
        if (target.identity.windowId != windowId) return
        val updated = windows.snapshot(current.request.packageName)?.takeIf { it.identity == target.identity }
        if (updated != null && updated.bounds == target.bounds && updated.safe == target.safe &&
            updated.density == target.density
        ) {
            if (keyboardChanged) reflow(current, updated)
            return
        }
        if (current.captured != null) {
            // Preserve the point the user actually tested when the app reflows or opens a dialog.
            current.lostWindow = true
            pointer?.remove()
            controls?.anchor?.isEnabled = false
            controls?.test?.isEnabled = false
            updateStatus(current, R.string.mapper_window_changed)
        } else if (updated == null) {
            close()
        } else {
            reflow(current, updated)
        }
    }

    fun suspendTouch(): () -> Unit {
        val current = session ?: return {}
        current.suspended = true
        pointer?.remove()
        panel?.remove()
        return {
            if (session === current) {
                current.suspended = false
                layout(current)
            }
        }
    }

    private fun activate(current: Session) {
        val target = windows.snapshot(current.request.packageName) ?: return
        activate(current, target)
    }

    private fun activate(current: Session, target: TargetWindows.Snapshot) {
        current.target = target
        current.point = (target.safe.avoid(current.keyboard) ?: return close()).center()
        current.anchor = nearestAnchor(current.point, target)
        val dockLabel = current.dock?.let { service.getString(R.string.mapper_map_action, current.request.action.label(service)) }
        val label = dockLabel ?: service.getText(R.string.mapper_title)
        pointer = OverlayWindow(manager, Crosshair(service) { x, y -> move(current, x, y) }, label)
        val buttons = Controls(dockLabel)
        controls = buttons
        panel = OverlayWindow(manager, buttons.container, label)
        buttons.anchor.setOnClickListener {
            if (!current.testing && !current.saving && !current.lostWindow) {
                current.anchor = Anchor.entries[(current.anchor.ordinal + 1) % Anchor.entries.size]
                current.manuallyAnchored = true
                current.captured = null
                layout(current)
            }
        }
        buttons.test.setOnClickListener { test(current) }
        buttons.save.setOnClickListener { save(current) }
        buttons.cancel.setOnClickListener { finish(current, saved = false) }
        placementMessage(current)
        layout(current)
    }

    private fun finish(current: Session, saved: Boolean) {
        if (session !== current) return
        close()
        if (current.dock != null) current.dock.finished(saved)
        else if (saved) Toast.makeText(service, R.string.mapper_saved, Toast.LENGTH_SHORT).show()
    }

    private fun reflow(current: Session, target: TargetWindows.Snapshot) {
        val safe = target.safe.avoid(current.keyboard) ?: return close()
        current.target = target
        val point = fit(current.point, safe)
        if (current.point != point) current.captured = null
        current.point = point
        if (!current.manuallyAnchored) current.anchor = nearestAnchor(point, target)
        layout(current)
    }

    private fun placementMessage(current: Session) {
        val text = if (current.dock == null) service.getString(R.string.mapper_place)
            else service.getString(R.string.mapper_place_history, current.request.action.label(service))
        controls?.status?.let { if (it.text != text) it.text = text }
    }

    private fun move(current: Session, dx: Int, dy: Int) {
        if (session !== current || current.testing || current.saving || current.lostWindow) return
        val target = current.target ?: return
        val safe = target.safe.avoid(current.keyboard) ?: return close()
        current.point = fit(PixelPoint(current.point.x + dx, current.point.y + dy), safe)
        current.captured = null
        if (!current.manuallyAnchored) current.anchor = nearestAnchor(current.point, target)
        placementMessage(current)
        layout(current)
    }

    private fun layout(current: Session) {
        if (current.suspended) return
        val target = current.target ?: return
        val display = OverlayScreen.read(manager, panel?.view)?.display ?: return close()
        val safe = target.safe.avoid(current.keyboard) ?: return close()
        val touchSize = dp(56)
        if (safe.width < dp(48) || safe.height < dp(48)) return close()
        val x = current.point.x
        val y = current.point.y
        val frame = safe.place(x - touchSize / 2, y - touchSize / 2, touchSize, touchSize)
        if (!current.lostWindow) {
            val cursor = pointer ?: return
            val crosshair = cursor.view as Crosshair
            crosshair.center = PixelPoint(x - frame.left, y - frame.top)
            if (!cursor.place(frame, display)) return close()
        }

        val box = controls ?: return
        val width = minOf(dp(if (current.dock == null) 380 else 312), safe.width)
        renderAnchor(current)
        val height = box.measure(width, safe.height)
        val bounds = mapperPanelBounds(safe, frame, width, height, dp(8), dp(48))
        if (bounds.width != width || bounds.height != height) box.measure(bounds.width, bounds.height)
        val panelWindow = panel ?: return close()
        if (!panelWindow.place(bounds, display)) close()
    }

    private fun renderAnchor(current: Session) {
        val label = when (current.anchor) {
            Anchor.TOP_LEFT -> R.string.mapper_left_top
            Anchor.TOP_RIGHT -> R.string.mapper_right_top
            Anchor.BOTTOM_LEFT -> R.string.mapper_left_bottom
            Anchor.BOTTOM_RIGHT -> R.string.mapper_right_bottom
            Anchor.TOP_CENTER -> R.string.mapper_center_top
            Anchor.BOTTOM_CENTER -> R.string.mapper_center_bottom
            Anchor.CENTER -> R.string.mapper_center
        }
        val text = service.getString(R.string.mapper_anchor, service.getString(label))
        controls?.anchor?.let { if (it.text != text) it.text = text }
    }

    private fun capture(current: Session): CoordinateMapping? {
        val last = current.target ?: return null
        val target = windows.snapshot(current.request.packageName)?.takeIf {
            it.identity == last.identity && it.bounds == last.bounds && it.safe == last.safe && it.density == last.density
        } ?: return null
        val point = current.point
        // The crosshair itself can cover this point in Android's window geometry.
        // The resolver checks visibility after hiding PenDock, before it sends input.
        val available = target.safe.avoid(current.keyboard) ?: return null
        if (point.x !in available.left until available.right || point.y !in available.top until available.bottom) return null
        return CoordinateMapping(
            current.request.scope.match(target.orientation, target.bucket),
            CoordinateTarget.capture(current.anchor, target.bounds, point, target.density),
            if (current.dock != null || current.request.action.isHistory) null else windows.resourceIdAt(target.identity, point),
            replayPoint = current.dock != null || current.request.action.isHistory,
        )
    }

    private fun test(current: Session) {
        if (current.testing || current.saving || current.lostWindow) return
        val target = current.target ?: return
        val mapping = capture(current) ?: return updateStatus(current, R.string.mapper_blocked)
        current.captured = mapping
        current.testing = true
        controls?.test?.isEnabled = false
        controls?.save?.isEnabled = false
        updateStatus(current, R.string.mapper_testing)
        dispatch(target, mapping) { finishTest(current, it) }
    }

    private fun finishTest(current: Session, result: MappingTestResult) {
        if (session !== current) return
        current.testing = false
        if (current.dock != null) current.keyboard = windows.inputMethodBounds()
        controls?.test?.isEnabled = !current.lostWindow
        controls?.save?.isEnabled = true
        updateStatus(current, when {
            current.lostWindow -> R.string.mapper_window_changed
            result == MappingTestResult.CONTROL_CLICK -> R.string.mapper_control_clicked
            result == MappingTestResult.TOUCH_DELIVERED -> R.string.mapper_tested
            result == MappingTestResult.INTERRUPTED -> R.string.mapper_test_interrupted
            else -> R.string.mapper_test_unavailable
        })
    }

    private fun save(current: Session) {
        if (current.testing || current.saving) return
        val mapping = current.captured ?: capture(current)
        if (mapping == null) return updateStatus(current, R.string.mapper_blocked)
        current.saving = true
        val box = controls ?: return
        box.save.isEnabled = false
        box.test.isEnabled = false
        box.anchor.isEnabled = false
        box.cancel.isEnabled = false
        scope.launch {
            try {
                store.update { it.capture(current.request, current.baseline, mapping) }
                finish(current, saved = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (session === current) {
                    current.saving = false
                    box.save.isEnabled = true
                    box.test.isEnabled = !current.lostWindow
                    box.anchor.isEnabled = !current.lostWindow
                    box.cancel.isEnabled = true
                    updateStatus(current, R.string.mapper_save_failed)
                }
            }
        }
    }

    private fun updateStatus(current: Session, text: Int) {
        val box = controls ?: return
        box.showStatus(text)
        layout(current)
    }

    private fun fit(point: PixelPoint, safe: PixelBounds) = PixelPoint(
        point.x.coerceIn(safe.left, safe.right - 1),
        point.y.coerceIn(safe.top, safe.bottom - 1),
    )

    private fun nearestAnchor(point: PixelPoint, target: TargetWindows.Snapshot): Anchor =
        Anchor.entries.minBy { anchor ->
            val bounds = target.bounds
            val dx = point.x - bounds.left - anchor.x * bounds.width
            val dy = point.y - bounds.top - anchor.y * bounds.height
            dx * dx + dy * dy
        }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).roundToInt()

    private inner class Controls(dockLabel: CharSequence?) {
        val status = TextView(service).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(4))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val anchor = button()
        val test = button(R.string.mapper_test)
        val save = button(R.string.mapper_save)
        val cancel = button(R.string.mapper_cancel)
        val footer = LinearLayout(service).apply {
            for (button in listOf(cancel, test, save)) {
                addView(button, LinearLayout.LayoutParams(0, dp(48), 1f))
            }
        }
        private var revealStatus = false
        private val details = object : ScrollView(service) {
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                super.onLayout(changed, l, t, r, b)
                if (revealStatus) {
                    // Show the result, not just the heading, in a short split-screen pane.
                    scrollTo(0, status.top)
                    revealStatus = false
                }
            }
        }.apply {
            addView(LinearLayout(service).apply {
                orientation = LinearLayout.VERTICAL
                if (dockLabel != null) addView(TextView(service).apply {
                    text = dockLabel
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    isAccessibilityHeading = true
                    setPadding(dp(8), dp(5), dp(8), 0)
                })
                if (dockLabel == null) addView(anchor)
                addView(status)
            })
        }
        val container = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                setColor(0xed1e1e1e.toInt())
                cornerRadius = dp(20).toFloat()
            }
            if (dockLabel != null) {
                status.gravity = Gravity.START
                save.backgroundTintList = ColorStateList.valueOf(0xffb7dbca.toInt())
                save.setTextColor(0xff204836.toInt())
            }
            addView(details, LinearLayout.LayoutParams(-1, -2))
            addView(footer, LinearLayout.LayoutParams(-1, dp(48)))
        }

        fun showStatus(text: Int) {
            status.setText(text)
            revealStatus = true
            details.requestLayout()
        }

        fun measure(width: Int, availableHeight: Int): Int {
            val padding = dp(6).coerceAtMost((availableHeight - dp(48) - dp(24)).coerceAtLeast(0) / 2)
            container.setPadding(padding, padding, padding, padding)
            val contentWidth = View.MeasureSpec.makeMeasureSpec(width - 2 * padding, View.MeasureSpec.EXACTLY)
            val statusSpace = (availableHeight - 2 * padding - dp(48)).coerceAtLeast(0)
            details.measure(contentWidth, View.MeasureSpec.makeMeasureSpec(statusSpace, View.MeasureSpec.AT_MOST))
            details.layoutParams.height = details.measuredHeight
            val height = 2 * padding + details.measuredHeight + dp(48)
            container.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            return height
        }

        private fun button(label: Int? = null) = Button(service).apply {
            isAllCaps = false
            setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP)
            maxLines = 2
            gravity = Gravity.CENTER
            minWidth = 0
            minHeight = dp(48)
            setPadding(dp(2), 0, dp(2), 0)
            label?.let(::setText)
        }
    }
}
