package com.pendock.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.RemoteException
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.pendock.core.gesture.ButtonInput
import com.pendock.core.gesture.ButtonSource
import com.pendock.core.gesture.GestureConfig
import com.pendock.core.gesture.GestureRecognizer
import com.pendock.core.gesture.PenGesture
import com.pendock.core.input.InputTier
import com.pendock.core.input.PenDetection
import com.pendock.core.input.ProbeTrial
import com.pendock.service.action.ActionPlan
import com.pendock.service.action.ActionResolver
import com.pendock.service.action.ActionResult
import com.pendock.service.action.GestureVisibility
import com.pendock.service.action.PenAction
import com.pendock.service.input.Deadlines
import com.pendock.service.input.PenProbe
import com.pendock.service.overlay.PenDockOverlay
import com.pendock.service.window.AppMode
import com.pendock.service.window.AppModes
import com.pendock.service.window.TargetWindows

class PenDockAccessibilityService : AccessibilityService() {
    internal data class AppContext(val packageName: String, val windowId: Int, val mode: AppMode)
    private data class KeyPress(val device: Int, val downTime: Long, val consume: Boolean)
    private data class ProbeConnection(
        val probe: PenProbe,
        val owner: IBinder,
        val death: IBinder.DeathRecipient,
    )

    private val main = Handler(Looper.getMainLooper())
    private val deadlines = Deadlines(main)
    private val gestureDeadline = Any()
    private var gestures = GestureRecognizer()
    private val windows = TargetWindows(this)
    private val actions = ActionResolver(this, windows, deadlines, GestureVisibility {
        suspendOverlayTouch?.invoke() ?: {}
    })

    internal var suspendOverlayTouch: (() -> (() -> Unit))? = null
    internal var onToolbarGesture: ((PenGesture, AppContext?) -> Unit)? = null
    internal var onActionResult: ((ActionResult) -> Unit)? = null
    internal var buttonOwnedByApp: (String) -> Boolean = { false }
    internal var actionForGesture: (String, PenGesture) -> PenAction? = { _, gesture ->
        when (gesture) {
            PenGesture.Double -> PenAction.UNDO
            PenGesture.Triple -> PenAction.LASSO
            else -> null
        }
    }
    internal var actionPlanForApp: (String, PenAction) -> ActionPlan = { _, _ -> ActionPlan() }

    private val inputPreferences by lazy { getSharedPreferences("pen_input", MODE_PRIVATE) }
    private var tier = InputTier.T3
    private var foreground: AppContext? = null
    private var foregroundIsExternal = false
    private var activeKey: KeyPress? = null
    private var gestureApp: AppContext? = null
    private var gestureSource: ButtonSource? = null
    private var probe: ProbeConnection? = null
    private var feedback: Toast? = null
    private var overlay: PenDockOverlay? = null
    private var screenReceiverRegistered = false
    private var ownActivityInFront = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                resetGestures(clearKey = false)
                actions.cancel()
                overlay?.setAvailable(false)
            } else {
                refreshOverlayAvailability()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = this
        tier = if (supportsStylusKey() && inputPreferences.getBoolean(VERIFIED_KEY, false)) {
            InputTier.T2
        } else {
            InputTier.T3
        }
        updateKeyFilter()
        if (overlay == null) {
            val dock = PenDockOverlay(
                this, windows, deadlines, ::submitEdgeButton, ::cancelEdgeButton, ::runOverlayAction, ::watchWindowBounds,
            )
            overlay = dock
            suspendOverlayTouch = dock::suspendTouch
            onToolbarGesture = { gesture, _ ->
                if (gesture == PenGesture.Single) dock.toggleToolbar() else if (gesture == PenGesture.HoldStart) dock.closeToolbar()
            }
            onActionResult = dock::onActionResult
            registerScreenReceiver()
        }
        refreshOverlayAvailability()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (event.windowChanges and (AccessibilityEvent.WINDOWS_CHANGE_BOUNDS or AccessibilityEvent.WINDOWS_CHANGE_REMOVED) != 0) {
                overlay?.onWindowBoundsChanged(event.windowId)
            }
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val sourcePackage = event.packageName?.toString() ?: return
        val className = event.className?.toString().orEmpty()
        if (sourcePackage in SYSTEM_PACKAGES || className.contains("Dialog", ignoreCase = true) ||
            className.contains("PopupWindow", ignoreCase = true) || sourcePackage == currentImePackage()
        ) {
            return
        }
        // PenDock's service-owned overlay must not replace the remembered target app.
        if (sourcePackage == packageName && !className.startsWith("com.pendock.ui.")) return
        ownActivityInFront = sourcePackage == packageName
        foregroundIsExternal = !ownActivityInFront
        val previous = foreground
        if (foregroundIsExternal) {
            val mode = if (previous?.packageName == sourcePackage) previous.mode else AppModes.forPackage(sourcePackage)
            foreground = AppContext(sourcePackage, event.windowId, mode)
        } else {
            foreground = null
        }
        // Keep the down/up ownership decision, but do not carry tap sequences to another app.
        if (previous != foreground) {
            resetGestures(clearKey = false)
            overlay?.closeToolbar()
        }
        if (previous?.packageName != foreground?.packageName) actions.cancel()
        refreshOverlayAvailability()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        // API 34: Android may route this key to SystemUI instead of the accessibility filter.
        if (event.keyCode != KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY) return false
        val trial = probe?.probe
        if (trial != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                trial.down(event.deviceId, event.source, event.downTime, foregroundIsExternal)
            } else if (event.action == KeyEvent.ACTION_UP) {
                trial.up(event.deviceId, event.source, event.downTime, foregroundIsExternal && !event.isCanceled)
            }
            return false
        }
        if (tier != InputTier.T2) return false
        val current = activeKey
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount != 0) return current?.takeIf { it.matches(event) }?.consume == true
            if (gestureSource == ButtonSource.EDGE) return false
            if (current != null) resetGestures(clearKey = true)
            val app = foreground
            val consume = app?.let { buttonOwnedByApp(it.packageName) } == true
            activeKey = KeyPress(event.deviceId, event.downTime, consume)
            accept(ButtonInput.Down(event.eventTime, ButtonSource.KEY), app)
            return consume
        }
        if (event.action == KeyEvent.ACTION_UP && current?.matches(event) == true) {
            activeKey = null
            if (gestureSource != ButtonSource.KEY) return current.consume
            if (event.isCanceled) {
                resetGestures(clearKey = false)
            } else {
                accept(ButtonInput.Up(event.eventTime, ButtonSource.KEY), foreground)
            }
            return current.consume
        }
        return false
    }

    /** Only touch events originating on the service-owned edge pill enter this path. */
    internal fun submitEdgeButton(down: Boolean, time: Long) {
        if (probe != null) return
        // An incomplete hardware key pair must not disable the touch fallback.
        if (down && gestureSource == ButtonSource.KEY) resetGestures(clearKey = false)
        val event = if (down) ButtonInput.Down(time, ButtonSource.EDGE) else ButtonInput.Up(time, ButtonSource.EDGE)
        accept(event, foreground)
    }

    internal fun cancelEdgeButton() {
        if (gestureSource == ButtonSource.EDGE) resetGestures(clearKey = false)
    }

    internal fun configureGestures(config: GestureConfig) {
        resetGestures(clearKey = false)
        gestures = GestureRecognizer(config)
    }

    private fun runOverlayAction(action: PenAction, identity: TargetWindows.Identity?) {
        val app = identity?.let { AppContext(it.packageName, it.windowId, AppModes.forPackage(it.packageName)) }
        runAction(action, app)
    }

    private fun runAction(action: PenAction, app: AppContext?) {
        val plan = app?.let { actionPlanForApp(it.packageName, action) } ?: ActionPlan()
        actions.execute(action, app?.packageName, app?.windowId?.takeIf { it >= 0 }, plan, ::report)
    }

    override fun onInterrupt() {
        resetGestures(clearKey = false)
        actions.cancel()
        overlay?.closeToolbar()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        resetGestures(clearKey = false)
        actions.cancel()
        overlay?.onConfigurationChanged()
        refreshOverlayAvailability()
    }

    override fun onUnbind(intent: Intent): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    internal fun handleProbe(intent: Intent): Bundle? {
        val command = intent.action
        if (command == PenDetection.STATUS) return probeResult()
        val token = intent.getStringExtra(PenDetection.SESSION)?.takeIf { it.isNotBlank() } ?: return null
        if (command == PenDetection.START) {
            if (!supportsStylusKey()) return probeResult()
            val owner = intent.extras?.getBinder(PenDetection.OWNER) ?: return null
            beginProbe(token, owner) ?: return null
            return probeResult()
        }
        val connection = probe?.takeIf { it.probe.token == token } ?: return null
        val active = connection.probe
        return when (command) {
            PenDetection.ARM -> {
                val trial = ProbeTrial.entries.firstOrNull { it.name == intent.getStringExtra(PenDetection.TRIAL) }
                    ?: return null
                active.trial = trial
                foregroundIsExternal = false
                probeResult()
            }

            PenDetection.FINISH -> {
                tier = if (active.matchedTrials.isEmpty()) InputTier.T3 else InputTier.T2
                inputPreferences.edit().putBoolean(VERIFIED_KEY, tier == InputTier.T2).apply()
                probeResult().also { endProbe() }
            }

            PenDetection.CANCEL -> {
                endProbe()
                probeResult()
            }

            else -> null
        }
    }

    private fun beginProbe(token: String, owner: IBinder): PenProbe? {
        val death = IBinder.DeathRecipient {
            main.post { if (probe?.probe?.token == token) endProbe() }
        }
        try {
            owner.linkToDeath(death, 0)
        } catch (_: RemoteException) {
            return null
        }
        clearProbe()
        resetGestures(clearKey = true)
        actions.cancel()
        foregroundIsExternal = false
        val session = PenProbe(token)
        probe = ProbeConnection(session, owner, death)
        updateKeyFilter()
        refreshOverlayAvailability()
        return session
    }

    private fun probeResult() = Bundle().apply {
        putString(PenDetection.TIER, tier.name)
        val active = probe?.probe
        if (active != null) {
            putString(PenDetection.SESSION, active.token)
            putStringArray(PenDetection.MATCHED_TRIALS, active.matchedTrials.map(ProbeTrial::name).toTypedArray())
            putIntArray(PenDetection.SOURCES, active.sources.toIntArray())
            if (active.matchedTrials.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                putInt(PenDetection.KEYCODE, KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY) // API 34.
            }
        }
    }

    private fun endProbe() {
        clearProbe()
        updateKeyFilter()
        refreshOverlayAvailability()
    }

    private fun clearProbe() {
        val connection = probe ?: return
        probe = null
        connection.owner.unlinkToDeath(connection.death, 0)
    }

    private fun supportsStylusKey() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE // API 34.

    private fun updateKeyFilter() {
        val info = serviceInfo ?: return
        val flag = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val flags = if (probe != null || tier == InputTier.T2) info.flags or flag else info.flags and flag.inv()
        if (info.flags != flags) {
            info.flags = flags
            serviceInfo = info
        }
    }

    private fun accept(input: ButtonInput, app: AppContext?) {
        val previousSource = gestureSource
        if (input is ButtonInput.Down && previousSource != null &&
            (input.source == ButtonSource.EDGE) != (previousSource == ButtonSource.EDGE)
        ) {
            resetGestures(clearKey = false)
        }
        gestures.accept(input).forEach(::handleGesture)
        if (input is ButtonInput.Down && gestureSource == null) {
            gestureApp = app
            gestureSource = input.source
        }
        armGesture()
    }

    private fun armGesture() {
        if (!gestures.isActive) {
            gestureApp = null
            gestureSource = null
        }
        val next = gestures.nextDeadline
        if (next == null) {
            deadlines.remove(gestureDeadline)
        } else {
            deadlines.set(gestureDeadline, next) {
                gestures.advance(SystemClock.uptimeMillis()).forEach(::handleGesture)
                armGesture()
            }
        }
    }

    private fun handleGesture(gesture: PenGesture) {
        val app = gestureApp
        when (gesture) {
            PenGesture.Single, PenGesture.Double, PenGesture.Triple -> {
                gestureApp = null
                gestureSource = null
                val action = app?.let { actionForGesture(it.packageName, gesture) }
                if (action != null) {
                    main.post { if (connected === this) runAction(action, app) }
                } else if (gesture == PenGesture.Single) {
                    val toolbar = onToolbarGesture
                    if (toolbar != null) toolbar(gesture, app) else showHint(R.string.pen_button_detected)
                } else if (app == null) {
                    report(ActionResult.UNAVAILABLE)
                } else {
                    report(ActionResult.UNMAPPED)
                }
            }

            PenGesture.HoldStart -> {
                actions.cancel()
                onToolbarGesture?.invoke(gesture, app)
            }

            PenGesture.HoldEnd -> {
                gestureApp = null
                gestureSource = null
            }
        }
    }

    private fun report(result: ActionResult) {
        val feedbackHandler = onActionResult
        if (feedbackHandler != null) {
            feedbackHandler(result)
        } else when (result) {
            ActionResult.UNMAPPED -> showHint(R.string.action_unmapped)
            ActionResult.UNAVAILABLE -> showHint(R.string.action_unavailable)
            ActionResult.INTERRUPTED -> showHint(R.string.action_interrupted)
            ActionResult.ACCEPTED -> Unit
        }
    }

    private fun showHint(text: Int) {
        feedback?.cancel()
        feedback = Toast.makeText(this, text, Toast.LENGTH_SHORT).also { it.show() }
    }

    private fun currentImePackage(): String? =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    private fun KeyPress.matches(event: KeyEvent): Boolean = device == event.deviceId && downTime == event.downTime

    private fun resetGestures(clearKey: Boolean) {
        deadlines.remove(gestureDeadline)
        gestures.reset()
        gestureApp = null
        gestureSource = null
        if (clearKey) activeKey = null
    }

    private fun watchWindowBounds(watch: Boolean) {
        val info = serviceInfo ?: return
        val flag = AccessibilityEvent.TYPE_WINDOWS_CHANGED
        val types = if (watch) info.eventTypes or flag else info.eventTypes and flag.inv()
        if (types != info.eventTypes) {
            info.eventTypes = types
            serviceInfo = info
        }
    }

    private fun refreshOverlayAvailability() {
        val awake = getSystemService(PowerManager::class.java)?.isInteractive == true
        val locked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        overlay?.setAvailable(awake && !locked && !ownActivityInFront && probe == null)
    }

    @Suppress("UnspecifiedRegisterReceiverFlag")
    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED) // API 33.
        } else {
            registerReceiver(screenReceiver, filter)
        }
        screenReceiverRegistered = true
    }

    private fun disconnect() {
        if (connected === this) connected = null
        clearProbe()
        resetGestures(clearKey = true)
        actions.cancel()
        overlay?.close()
        overlay = null
        suspendOverlayTouch = null
        onToolbarGesture = null
        onActionResult = null
        if (screenReceiverRegistered) {
            unregisterReceiver(screenReceiver)
            screenReceiverRegistered = false
        }
        deadlines.clear()
        feedback?.cancel()
        feedback = null
    }

    internal companion object {
        var connected: PenDockAccessibilityService? = null
            private set

        private const val VERIFIED_KEY = "verified_stylus_key"
        private val SYSTEM_PACKAGES = setOf("android", "com.android.systemui")
    }
}
