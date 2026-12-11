package com.pendock.service.action

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Region
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import com.pendock.core.action.PixelPoint
import com.pendock.core.action.ActionPlan
import com.pendock.core.action.CoordinateMapping
import com.pendock.core.action.NodeSelector
import com.pendock.core.action.PenAction
import com.pendock.core.action.TargetMapping
import com.pendock.core.action.MacroStep
import com.pendock.service.input.Deadlines
import com.pendock.service.window.TargetWindows

internal class ActionResolver(
    private val service: AccessibilityService,
    private val windows: TargetWindows,
    private val deadlines: Deadlines,
    private val visibility: GestureVisibility,
    private val canInteract: () -> Boolean,
    private val pendingChanged: () -> Unit,
) {
    private class Request(val done: (ActionResult) -> Unit) {
        var restore: (() -> Unit)? = null
        var injectionTarget: TargetWindows.Snapshot? = null
    }

    private var active: Request? = null
    val hasPendingAction: Boolean get() = active != null

    fun execute(
        action: PenAction,
        expectedPackage: String?,
        expectedWindowId: Int?,
        plan: ActionPlan,
        done: (ActionResult) -> Unit,
    ) {
        if (active != null || !canInteract()) {
            done(ActionResult.INTERRUPTED)
            return
        }
        val request = Request(done)
        active = request
        pendingChanged()
        fun finish(result: ActionResult) = finish(request, result)

        fun pinnedTarget() = windows.snapshot(expectedPackage)?.takeIf {
            expectedWindowId == null || expectedWindowId == it.identity.windowId
        }

        val globalAction = when (action) {
            PenAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            PenAction.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            PenAction.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            PenAction.SCREENSHOT -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
            else -> null
        }
        if (globalAction != null || action == PenAction.PLAY_PAUSE) {
            if (expectedPackage != null && pinnedTarget() == null) {
                finish(ActionResult.UNAVAILABLE)
                return
            }
            val result = if (globalAction != null) {
                // API 30: Android reports which global actions are currently available.
                val available = Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                    service.systemActions.any { it.id == globalAction }
                if (available) timed { service.performGlobalAction(globalAction) } else ActionResult.UNAVAILABLE
            } else {
                playPause()
            }
            if (result != ActionResult.UNAVAILABLE) {
                finish(result)
                return
            }
        }
        val target = pinnedTarget()
        if (target == null) {
            finish(ActionResult.UNAVAILABLE)
            return
        }

        if (action == PenAction.SCROLL_DOWN) {
            val result = timed {
                windows.withVerifiedRoot(target.identity) { NodeActions.scroll(it, target) } == true
            }
            if (result != ActionResult.UNAVAILABLE) {
                finish(result)
                return
            }
        }
        val seek = action == PenAction.SEEK_FORWARD || action == PenAction.SEEK_BACKWARD
        mapped(request, target, plan.direct, doubleTap = seek) { result ->
            when {
                result == ActionResult.ACCEPTED || result == ActionResult.INTERRUPTED -> finish(result)
                plan.macro.isNotEmpty() -> {
                    if (currentTarget(target) == null) finish(ActionResult.UNAVAILABLE)
                    else macro(request, target.identity.packageName, plan.macro, 0)
                }
                action == PenAction.SCROLL_DOWN -> swipe(request, target, ::finish)
                result == ActionResult.UNMAPPED && (globalAction != null || action == PenAction.PLAY_PAUSE) ->
                    finish(ActionResult.UNAVAILABLE)
                else -> finish(result)
            }
        }
    }

    fun testTap(
        target: TargetWindows.Snapshot,
        mapping: CoordinateMapping,
        done: (ActionResult) -> Unit,
    ) {
        if (active != null || !canInteract() || currentTarget(target) == null) {
            done(ActionResult.UNAVAILABLE)
            return
        }
        val request = Request(done)
        active = request
        pendingChanged()
        val coordinateOnly = TargetMapping(coordinates = listOf(mapping.copy(viewId = null)))
        mapped(request, target, coordinateOnly) { finish(request, it) }
    }

    private fun playPause(): ActionResult {
        val audio = service.getSystemService(AudioManager::class.java) ?: return ActionResult.UNAVAILABLE
        val now = SystemClock.uptimeMillis()
        return timed {
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0))
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0))
            true
        }
    }

    fun cancel() {
        val request = active ?: return
        finish(request, ActionResult.INTERRUPTED, notify = false)
    }

    fun invalidateWindow(windowId: Int) {
        val request = active ?: return
        val target = request.injectionTarget ?: return
        if (target.identity.windowId == windowId && currentTarget(target) == null) {
            finish(request, ActionResult.INTERRUPTED)
        }
    }

    private fun mapped(
        request: Request,
        target: TargetWindows.Snapshot,
        mapping: TargetMapping,
        doubleTap: Boolean = false,
        done: (ActionResult) -> Unit,
    ) {
        val variant = mapping.variantFor(target.orientation, target.bucket)
        val manual = mapping.node
        val selector = if (manual?.viewId == null && variant?.viewId != null) {
            (manual ?: NodeSelector()).copy(viewId = variant.viewId)
        } else {
            manual
        }
        if (selector != null) {
            val locale = service.resources.configuration.locales[0]
            val result = timed {
                windows.withVerifiedRoot(target.identity) { NodeActions.click(it, selector, locale) } == true
            }
            if (result != ActionResult.UNAVAILABLE) {
                done(result)
                return
            }
        }
        val coordinate = variant?.target
        if (coordinate == null) {
            done(if (selector == null) ActionResult.UNMAPPED else ActionResult.UNAVAILABLE)
            return
        }
        val current = currentTarget(target)
        if (current == null) {
            done(ActionResult.UNAVAILABLE)
            return
        }
        val point = coordinate.resolve(current.bounds, current.safe, current.density)
        if (!current.region.contains(point.x, point.y)) {
            done(ActionResult.UNAVAILABLE)
            return
        }
        val path = Path().apply { moveTo(point.x.toFloat(), point.y.toFloat()) }
        val builder = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
        if (doubleTap) builder.addStroke(GestureDescription.StrokeDescription(path, 130, 50))
        dispatch(request, target, builder.build(), done)
    }

    private fun swipe(request: Request, target: TargetWindows.Snapshot, done: (ActionResult) -> Unit) {
        val safe = target.safe
        val x = safe.left + safe.width / 2
        val start = PixelPoint(x, safe.top + safe.height * 3 / 4)
        val end = PixelPoint(x, safe.top + safe.height / 4)
        val pathArea = Region(Rect(x, end.y, x + 1, start.y + 1))
        pathArea.op(target.region, Region.Op.DIFFERENCE)
        if (!pathArea.isEmpty || start == end) {
            done(ActionResult.UNAVAILABLE)
            return
        }
        val path = Path().apply {
            moveTo(start.x.toFloat(), start.y.toFloat())
            lineTo(end.x.toFloat(), end.y.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()
        dispatch(request, target, gesture, done)
    }

    private fun macro(
        request: Request,
        expectedPackage: String,
        steps: List<MacroStep>,
        index: Int,
    ) {
        if (active !== request) return
        val target = if (canInteract()) windows.snapshot(expectedPackage) else null
        if (target == null) {
            finish(request, ActionResult.UNAVAILABLE)
            return
        }
        val step = steps[index]
        mapped(request, target, step.target) { result ->
            if (result != ActionResult.ACCEPTED || index == steps.lastIndex) {
                finish(request, result)
            } else {
                deadlines.set(request, SystemClock.uptimeMillis() + step.delayAfterMs) {
                    macro(request, expectedPackage, steps, index + 1)
                }
            }
        }
    }

    private fun currentTarget(target: TargetWindows.Snapshot): TargetWindows.Snapshot? =
        (if (canInteract()) windows.snapshot(target.identity.packageName) else null)?.takeIf { current ->
            current.identity == target.identity && current.bounds == target.bounds && current.safe == target.safe &&
                current.orientation == target.orientation && current.density == target.density &&
                current.region == target.region
        }

    private fun dispatch(
        request: Request,
        target: TargetWindows.Snapshot,
        gesture: GestureDescription,
        done: (ActionResult) -> Unit,
    ) {
        val marker = Any()
        fun complete(result: ActionResult) {
            if (active !== request || gestureMarker !== marker) return
            gestureMarker = null
            request.injectionTarget = null
            deadlines.remove(request)
            restoreTouch(request)
            done(result)
        }

        request.restore = visibility.suspendTouch()
        if (currentTarget(target) == null) {
            restoreTouch(request)
            done(ActionResult.UNAVAILABLE)
            return
        }
        gestureMarker = marker
        request.injectionTarget = target
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) = complete(ActionResult.ACCEPTED)
            override fun onCancelled(gestureDescription: GestureDescription) = complete(ActionResult.INTERRUPTED)
        }
        val accepted = try {
            service.dispatchGesture(gesture, callback, null)
        } catch (_: SecurityException) {
            complete(ActionResult.INTERRUPTED)
            return
        }
        if (accepted) {
            deadlines.set(request, SystemClock.uptimeMillis() + STEP_TIMEOUT_MS) {
                complete(ActionResult.INTERRUPTED)
            }
        } else {
            complete(ActionResult.UNAVAILABLE)
        }
    }

    private var gestureMarker: Any? = null

    private fun restoreTouch(request: Request) {
        val restore = request.restore
        request.restore = null
        restore?.invoke()
    }

    private fun finish(request: Request, result: ActionResult, notify: Boolean = true) {
        if (active !== request) return
        active = null
        gestureMarker = null
        deadlines.remove(request)
        restoreTouch(request)
        pendingChanged()
        if (notify) request.done(result)
    }

    private inline fun timed(perform: () -> Boolean): ActionResult {
        if (!canInteract()) return ActionResult.INTERRUPTED
        val start = SystemClock.uptimeMillis()
        val accepted = try {
            perform()
        } catch (_: SecurityException) {
            return ActionResult.INTERRUPTED
        }
        return when {
            SystemClock.uptimeMillis() - start >= STEP_TIMEOUT_MS -> ActionResult.INTERRUPTED
            accepted -> ActionResult.ACCEPTED
            else -> ActionResult.UNAVAILABLE
        }
    }

    private companion object {
        const val STEP_TIMEOUT_MS = 1500L
    }
}
