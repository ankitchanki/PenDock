package com.pendock.service.mapper

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.pendock.core.action.ActionPlan
import com.pendock.core.action.Anchor
import com.pendock.core.action.CoordinateMapping
import com.pendock.core.action.CoordinateTarget
import com.pendock.core.action.PixelPoint
import com.pendock.core.profile.MappingRequest
import com.pendock.service.R
import com.pendock.service.action.ActionResult
import com.pendock.service.overlay.OverlayScreen
import com.pendock.service.overlay.OverlayWindow
import com.pendock.service.overlay.center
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
    private val dispatch: (TargetWindows.Snapshot, CoordinateMapping, (ActionResult) -> Unit) -> Unit,
    private val stateChanged: () -> Unit,
) {
    private data class Session(val token: String, val request: MappingRequest, val baseline: ActionPlan) {
        var target: TargetWindows.Snapshot? = null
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
        if (target.identity.windowId != windowId || current.lostWindow) return
        val updated = windows.snapshot(current.request.packageName)?.takeIf { it.identity == target.identity }
        if (updated != null && updated.bounds == target.bounds && updated.safe == target.safe &&
            updated.density == target.density
        ) return
        if (current.captured != null) {
            // Preserve the point the user actually tested when the app reflows or opens a dialog.
            current.lostWindow = true
            pointer?.remove()
            controls?.anchor?.isEnabled = false
            controls?.test?.isEnabled = false
            controls?.status?.setText(R.string.mapper_window_changed)
        } else if (updated == null) {
            close()
        } else {
            current.target = updated
            current.point = fit(current.point, updated)
            if (!current.manuallyAnchored) current.anchor = nearestAnchor(current.point, updated)
            layout(current)
        }
    }

    fun suspendTouch(): () -> Unit {
        val current = session ?: return {}
        current.suspended = true
        pointer?.setTouchable(false)
        panel?.setTouchable(false)
        return {
            if (session === current) {
                current.suspended = false
                if (!current.lostWindow) pointer?.setTouchable(true)
                panel?.setTouchable(true)
            }
        }
    }

    private fun activate(current: Session) {
        val target = windows.snapshot(current.request.packageName) ?: return
        current.target = target
        current.point = target.safe.center()
        current.anchor = nearestAnchor(current.point, target)
        val label = service.getText(R.string.mapper_title)
        pointer = OverlayWindow(manager, Crosshair(service) { x, y -> move(current, x, y) }, label)
        val buttons = Controls()
        controls = buttons
        panel = OverlayWindow(manager, buttons.container, label)
        buttons.anchor.setOnClickListener {
            if (!current.testing && !current.saving && !current.lostWindow) {
                current.anchor = Anchor.entries[(current.anchor.ordinal + 1) % Anchor.entries.size]
                current.manuallyAnchored = true
                current.captured = null
                renderAnchor(current)
            }
        }
        buttons.test.setOnClickListener { test(current) }
        buttons.save.setOnClickListener { save(current) }
        buttons.cancel.setOnClickListener { close() }
        buttons.status.setText(R.string.mapper_place)
        layout(current)
    }

    private fun move(current: Session, dx: Int, dy: Int) {
        if (session !== current || current.testing || current.saving || current.lostWindow) return
        val target = current.target ?: return
        current.point = fit(PixelPoint(current.point.x + dx, current.point.y + dy), target)
        current.captured = null
        if (!current.manuallyAnchored) current.anchor = nearestAnchor(current.point, target)
        controls?.status?.setText(R.string.mapper_place)
        layout(current)
    }

    private fun layout(current: Session) {
        val target = current.target ?: return
        val display = OverlayScreen.read(manager, panel?.view)?.display ?: return close()
        val safe = target.safe
        val touchSize = dp(56)
        if (safe.width < dp(48) || safe.height < dp(48)) return close()
        val x = current.point.x
        val y = current.point.y
        val frame = safe.place(x - touchSize / 2, y - touchSize / 2, touchSize, touchSize)
        val cursor = pointer ?: return
        val crosshair = cursor.view as Crosshair
        crosshair.center = PixelPoint(x - frame.left, y - frame.top)
        if (!cursor.place(frame, display)) return close()

        val box = controls ?: return
        val width = minOf(dp(440), safe.width)
        box.container.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(safe.height, View.MeasureSpec.AT_MOST),
        )
        val height = box.container.measuredHeight
        // Keep the controls on the opposite vertical edge from the selected point.
        val top = if (y >= safe.center().y) safe.top else safe.bottom - height
        val panelWindow = panel ?: return close()
        if (height <= 0 || !panelWindow.place(safe.place(safe.center().x - width / 2, top, width, height), display)) close()
        renderAnchor(current)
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
        controls?.anchor?.text = service.getString(R.string.mapper_anchor, service.getString(label))
    }

    private fun capture(current: Session): CoordinateMapping? {
        val last = current.target ?: return null
        val target = windows.snapshot(current.request.packageName)?.takeIf {
            it.identity == last.identity && it.bounds == last.bounds && it.safe == last.safe && it.density == last.density
        } ?: return null
        val point = current.point
        if (!target.region.contains(point.x, point.y)) return null
        return CoordinateMapping(
            current.request.scope.match(target.orientation, target.bucket),
            CoordinateTarget.capture(current.anchor, target.bounds, point, target.density),
            if (current.request.action.isHistory) null else windows.resourceIdAt(target.identity, point),
        )
    }

    private fun test(current: Session) {
        if (current.testing || current.saving || current.lostWindow) return
        val target = current.target ?: return
        val mapping = capture(current) ?: return showBlocked()
        current.captured = mapping
        current.testing = true
        controls?.status?.setText(R.string.mapper_testing)
        controls?.test?.isEnabled = false
        controls?.save?.isEnabled = false
        // Obtain a fresh snapshot after the manual hit test. The resolver checks it again before injection.
        val fresh = windows.snapshot(current.request.packageName)
        if (fresh == null || fresh.identity != target.identity || fresh.bounds != target.bounds || fresh.safe != target.safe ||
            fresh.density != target.density
        ) {
            finishTest(current, ActionResult.UNAVAILABLE)
        } else {
            dispatch(fresh, mapping) { finishTest(current, it) }
        }
    }

    private fun finishTest(current: Session, result: ActionResult) {
        if (session !== current) return
        current.testing = false
        controls?.test?.isEnabled = !current.lostWindow
        controls?.save?.isEnabled = true
        controls?.status?.setText(when {
            current.lostWindow -> R.string.mapper_window_changed
            result == ActionResult.ACCEPTED -> R.string.mapper_tested
            else -> R.string.mapper_test_unavailable
        })
    }

    private fun save(current: Session) {
        if (current.testing || current.saving) return
        val mapping = current.captured ?: capture(current)
        if (mapping == null) return showBlocked()
        current.saving = true
        val box = controls ?: return
        box.save.isEnabled = false
        box.test.isEnabled = false
        box.anchor.isEnabled = false
        scope.launch {
            try {
                store.update { it.capture(current.request, current.baseline, mapping) }
                if (session === current) {
                    close()
                    Toast.makeText(service, R.string.mapper_saved, Toast.LENGTH_SHORT).show()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (session === current) {
                    current.saving = false
                    box.save.isEnabled = true
                    box.test.isEnabled = !current.lostWindow
                    box.anchor.isEnabled = !current.lostWindow
                    box.status.setText(R.string.mapper_save_failed)
                }
            }
        }
    }

    private fun showBlocked() {
        controls?.status?.setText(R.string.mapper_blocked)
    }

    private fun fit(point: PixelPoint, target: TargetWindows.Snapshot) = PixelPoint(
        point.x.coerceIn(target.safe.left, target.safe.right - 1),
        point.y.coerceIn(target.safe.top, target.safe.bottom - 1),
    )

    private fun nearestAnchor(point: PixelPoint, target: TargetWindows.Snapshot): Anchor =
        Anchor.entries.minBy { anchor ->
            val bounds = target.bounds
            val dx = point.x - bounds.left - anchor.x * bounds.width
            val dy = point.y - bounds.top - anchor.y * bounds.height
            dx * dx + dy * dy
        }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).roundToInt()

    private inner class Controls {
        val status = TextView(service).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(4))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val anchor = button()
        val test = button(R.string.mapper_test)
        val save = button(R.string.mapper_save)
        val cancel = button(R.string.mapper_cancel)
        val container = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                setColor(0xed1e1e1e.toInt())
                cornerRadius = dp(20).toFloat()
            }
            addView(status)
            addView(HorizontalScrollView(service).apply {
                isHorizontalScrollBarEnabled = false
                addView(LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(anchor)
                    addView(test)
                    addView(save)
                    addView(cancel)
                })
            })
        }

        private fun button(label: Int? = null) = Button(service).apply {
            isAllCaps = false
            minWidth = dp(48)
            minHeight = dp(48)
            label?.let(::setText)
        }
    }
}
