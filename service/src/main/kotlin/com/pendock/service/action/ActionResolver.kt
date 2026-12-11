package com.pendock.service.action

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Region
import android.graphics.RegionIterator
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import android.view.KeyEvent
import com.pendock.core.action.PixelPoint
import com.pendock.core.action.PixelBounds
import com.pendock.core.profile.ScrollMode
import com.pendock.core.action.ActionPlan
import com.pendock.core.action.CoordinateMapping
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
    data class ScrollStep(val fraction: Float?, val mode: ScrollMode, val automaticSwipe: Boolean = false) {
        val fingers: Int? get() = when (mode) {
            ScrollMode.AUTO -> if (automaticSwipe) 1 else null
            ScrollMode.ONE_FINGER -> 1
            ScrollMode.TWO_FINGERS -> 2
        }
    }
    private class Request(val done: (ActionResult) -> Unit) {
        var restore: (() -> Unit)? = null
        var injectionTarget: TargetWindows.Snapshot? = null
        var injectionArea: Rect? = null
    }

    private var active: Request? = null
    val hasPendingAction: Boolean get() = active != null

    fun execute(
        action: PenAction,
        expectedPackage: String?,
        expectedWindowId: Int?,
        plan: ActionPlan,
        scrollStep: ScrollStep? = null,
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

        val scrollDown = action == PenAction.SCROLL_DOWN
        if (action.isScroll && (scrollStep == null || scrollStep.mode == ScrollMode.AUTO)) {
            val result = nativeScroll(target, scrollDown, scrollStep?.fraction).let {
                if (it == ActionResult.UNAVAILABLE && scrollStep?.fraction != null) nativeScroll(target, scrollDown, null) else it
            }
            if (result != ActionResult.UNAVAILABLE) {
                finish(result)
                return
            }
        }
        val seek = action == PenAction.SEEK_FORWARD || action == PenAction.SEEK_BACKWARD
        mapped(request, target, plan.direct, doubleTap = seek, useCapturedId = !action.isHistory) { result ->
            when {
                result == ActionResult.ACCEPTED || result == ActionResult.INTERRUPTED -> finish(result)
                plan.macro.isNotEmpty() -> {
                    if (currentTarget(target) == null) finish(ActionResult.UNAVAILABLE)
                    else macro(request, target.identity.packageName, plan.macro, 0, useCapturedId = !action.isHistory)
                }
                action.isScroll -> {
                    val fingers = if (scrollStep == null) 1 else scrollStep.fingers
                    if (fingers == null) finish(ActionResult.UNAVAILABLE)
                    else swipe(request, target, scrollDown, scrollStep?.fraction, fingers, ::finish)
                }
                result == ActionResult.UNMAPPED && (globalAction != null || action == PenAction.PLAY_PAUSE) ->
                    finish(ActionResult.UNAVAILABLE)
                else -> finish(result)
            }
        }
    }

    fun scrollDuringPress(down: Boolean, identity: TargetWindows.Identity, fraction: Float): Boolean {
        if (active != null || !canInteract() || Build.VERSION.SDK_INT < 35) return false // API 35 granular scroll.
        val target = windows.snapshot(identity.packageName)?.takeIf { it.identity == identity } ?: return false
        return nativeScroll(target, down, fraction) == ActionResult.ACCEPTED
    }

    private fun nativeScroll(target: TargetWindows.Snapshot, down: Boolean, fraction: Float?) = timed {
        windows.withVerifiedRoot(target.identity) { NodeActions.scroll(it, target, down, fraction) } == true
    }

    fun testTap(
        target: TargetWindows.Snapshot,
        mapping: CoordinateMapping,
        done: (MappingTestResult) -> Unit,
    ) {
        if (active != null || !canInteract() || currentTarget(target) == null) {
            done(MappingTestResult.TARGET_UNAVAILABLE)
            return
        }
        var controlClick = false
        val request = Request { result ->
            done(when (result) {
                ActionResult.ACCEPTED -> if (controlClick) MappingTestResult.CONTROL_CLICK else MappingTestResult.TOUCH_DELIVERED
                ActionResult.INTERRUPTED -> MappingTestResult.INTERRUPTED
                else -> MappingTestResult.TARGET_UNAVAILABLE
            })
        }
        active = request
        pendingChanged()
        val coordinateOnly = TargetMapping(coordinates = listOf(mapping.copy(viewId = null)))
        mapped(request, target, coordinateOnly, onControlClick = { controlClick = true }) { finish(request, it) }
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
        val area = request.injectionArea ?: return
        if (target.identity.windowId == windowId && currentTarget(target)?.let { contains(it, area) } != true) {
            finish(request, ActionResult.INTERRUPTED)
        }
    }

    private fun mapped(
        request: Request,
        target: TargetWindows.Snapshot,
        mapping: TargetMapping,
        doubleTap: Boolean = false,
        useCapturedId: Boolean = true,
        onControlClick: () -> Unit = {},
        done: (ActionResult) -> Unit,
    ) {
        val variant = mapping.variantFor(target.orientation, target.bucket)
        // Undo and Redo can share an Android view ID. Replay the point tested in Mapper.
        val selector = mapping.selectorFor(variant, useCapturedId)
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
        val path = Path().apply { moveTo(point.x.toFloat(), point.y.toFloat()) }
        val builder = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
        if (doubleTap) builder.addStroke(GestureDescription.StrokeDescription(path, 130, 50))
        val controlPoint = point.takeIf { variant.replayPoint && !doubleTap }
        dispatch(request, target, builder.build(), Rect(point.x, point.y, point.x + 1, point.y + 1),
            controlPoint, onControlClick, done)
    }

    private fun swipe(
        request: Request,
        target: TargetWindows.Snapshot,
        down: Boolean,
        fraction: Float?,
        fingers: Int,
        done: (ActionResult) -> Unit,
    ) {
        val safe = target.safe
        val region = Region(target.region).apply {
            op(Rect(safe.left, safe.top, safe.right, safe.bottom), Region.Op.INTERSECT)
        }
        val iterator = RegionIterator(region)
        val next = Rect()
        val visible = Rect()
        while (iterator.next(next)) {
            if (next.width().toLong() * next.height() > visible.width().toLong() * visible.height()) visible.set(next)
        }
        if (visible.isEmpty) {
            done(ActionResult.UNAVAILABLE)
            return
        }
        val swipe = FingerSwipe.plan(
            PixelBounds(visible.left, visible.top, visible.right, visible.bottom),
            target.density, fraction ?: 0.5f, down, fingers,
        ) ?: return done(ActionResult.UNAVAILABLE)
        val builder = GestureDescription.Builder()
        for ((start, end) in swipe.paths) {
            val path = Path().apply {
                moveTo(start.x.toFloat(), start.y.toFloat())
                lineTo(end.x.toFloat(), end.y.toFloat())
            }
            // The accessibility injector treats parallel strokes with the same timing as touchscreen contacts.
            builder.addStroke(GestureDescription.StrokeDescription(path, 0, 300))
        }
        val area = swipe.area
        dispatch(request, target, builder.build(), Rect(area.left, area.top, area.right, area.bottom), done = done)
    }

    private fun macro(
        request: Request,
        expectedPackage: String,
        steps: List<MacroStep>,
        index: Int,
        useCapturedId: Boolean,
    ) {
        if (active !== request) return
        val target = if (canInteract()) windows.snapshot(expectedPackage) else null
        if (target == null) {
            finish(request, ActionResult.UNAVAILABLE)
            return
        }
        val step = steps[index]
        mapped(request, target, step.target, useCapturedId = useCapturedId) { result ->
            if (result != ActionResult.ACCEPTED || index == steps.lastIndex) {
                finish(request, result)
            } else {
                deadlines.set(request, SystemClock.uptimeMillis() + step.delayAfterMs) {
                    macro(request, expectedPackage, steps, index + 1, useCapturedId)
                }
            }
        }
    }

    private fun currentTarget(target: TargetWindows.Snapshot): TargetWindows.Snapshot? =
        (if (canInteract()) windows.snapshot(target.identity.packageName) else null)?.takeIf { current ->
            current.identity == target.identity && current.bounds == target.bounds && current.safe == target.safe &&
                current.orientation == target.orientation && current.density == target.density
        }

    private fun contains(target: TargetWindows.Snapshot, area: Rect): Boolean =
        Region(area).apply { op(target.region, Region.Op.DIFFERENCE) }.isEmpty

    private fun dispatch(
        request: Request,
        target: TargetWindows.Snapshot,
        gesture: GestureDescription,
        area: Rect,
        controlPoint: PixelPoint? = null,
        onControlClick: () -> Unit = {},
        done: (ActionResult) -> Unit,
    ) {
        val marker = Any()
        fun complete(result: ActionResult) {
            if (active !== request || gestureMarker !== marker) return
            gestureMarker = null
            request.injectionTarget = null
            request.injectionArea = null
            deadlines.remove(request)
            restoreTouch(request)
            done(result)
        }

        val frames = Choreographer.getInstance()
        fun send(attemptsLeft: Int) {
            if (active !== request) return
            val current = currentTarget(target)
            if (current != null && !contains(current, area) && attemptsLeft > 0) {
                // Accessibility window geometry can arrive a frame after our overlay is detached.
                frames.postFrameCallback { send(attemptsLeft - 1) }
                return
            }
            if (current == null || !contains(current, area)) {
                restoreTouch(request)
                done(ActionResult.UNAVAILABLE)
                return
            }
            if (controlPoint != null) {
                val result = timed {
                    windows.withVerifiedRoot(current.identity) { NodeActions.clickControlAt(it, controlPoint, current.density) } == true
                }
                if (result != ActionResult.UNAVAILABLE) {
                    if (result == ActionResult.ACCEPTED) onControlClick()
                    restoreTouch(request)
                    done(result)
                    return
                }
            }
            gestureMarker = marker
            request.injectionTarget = target
            request.injectionArea = area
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

        request.restore = visibility.suspendTouch()
        // Wait through traversal so the updated overlay touch flags reach WindowManager.
        frames.postFrameCallback {
            if (active === request) frames.postFrameCallback { send(3) }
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
