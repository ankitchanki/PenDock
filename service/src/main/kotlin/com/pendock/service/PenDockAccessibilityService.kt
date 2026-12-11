package com.pendock.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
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
import com.pendock.core.action.ActionPlan
import com.pendock.core.action.PixelBounds
import com.pendock.core.action.NodeSelector
import com.pendock.core.action.TargetMapping
import com.pendock.service.action.ActionResolver
import com.pendock.service.action.ActionResult
import com.pendock.service.action.GestureVisibility
import com.pendock.core.action.PenAction
import com.pendock.service.input.Deadlines
import com.pendock.service.input.PenProbe
import com.pendock.service.overlay.PenDockOverlay
import com.pendock.service.mapper.PenMapper
import com.pendock.core.profile.CaptureScope
import com.pendock.core.profile.AppProfile
import com.pendock.core.profile.ScrollMode
import com.pendock.core.profile.MappingRequest
import com.pendock.core.profile.ProfileFile
import com.pendock.core.profile.TapBinding
import com.pendock.core.profile.TapGesture
import com.pendock.core.profile.TapKind
import com.pendock.storage.ProfilesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.pendock.core.profile.AppMode
import com.pendock.core.profile.AppModes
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
    private val actions = ActionResolver(
        this, windows, deadlines,
        GestureVisibility { mapper?.takeIf { it.active }?.suspendTouch() ?: overlay?.suspendTouch() ?: {} },
        canInteract = ::canInteract,
        pendingChanged = ::watchWindowBounds,
    )
    private var pendingGestureAction: Runnable? = null
    private var pendingGestureWindowId: Int? = null
    private var mapper: PenMapper? = null
    private var storeScope: CoroutineScope? = null
    private var appList: List<Pair<String, String>> = emptyList()
    private var profiles: ProfileFile? = null
    private var dockWatchesBounds = false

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
    private var keyPresses = 0
    private var pillTouches = 0
    private var pillStylusTouches = 0
    private var lastActionResult: ActionResult? = null
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                resetGestures(clearKey = false)
                actions.cancel()
                clearProbe()
                updateKeyFilter()
                mapper?.close()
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
                this, windows, deadlines, ::submitEdgeButton, ::cancelEdgeButton, ::runOverlayAction,
                { enabled ->
                    dockWatchesBounds = enabled
                    watchWindowBounds()
                },
                ::modeFor,
                ::runDockScroll,
                ::scrollDuringPress,
                { stylus ->
                    if (stylus) pillStylusTouches++ else pillTouches++
                },
                { profiles },
                { name, edit -> updateProfiles { it.update(name, edit) } },
                { name, enabled -> updateProfiles { file ->
                    if (enabled) file.update(name) { it.copy(showDock = true) }.copy(selectedAppsOnly = true)
                    else file.copy(selectedAppsOnly = false)
                } },
                { appList },
                { export -> openUi("com.pendock.ui.ProfileFilesActivity") { putExtra("export", export) } },
                ::showsDock,
                ::startDockMapping,
            )
            overlay = dock
            val store = ProfilesStore.get(this)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            storeScope = scope
            scope.launch { appList = withContext(Dispatchers.IO) { installedApps() } }
            mapper = PenMapper(this, windows, store, scope, actions::testTap) {
                if (mapper?.active == false) actions.cancel()
                watchWindowBounds()
                refreshOverlayAvailability()
            }
            scope.launch {
                store.data.catch {
                    profiles = null
                    resetGestures(clearKey = false)
                    actions.cancel()
                    refreshOverlayAvailability()
                }.collect { updated ->
                    val app = foreground
                    val previous = profiles
                    profiles = updated
                    if (app != null && app.mode != modeFor(app.packageName)) {
                        foreground = app.copy(mode = modeFor(app.packageName))
                    }
                    dock.onProfilesChanged(previous, updated)
                    if (previous?.showsDock(app?.packageName) != updated.showsDock(app?.packageName)) {
                        resetGestures(clearKey = false)
                        actions.cancel()
                    }
                    watchWindowBounds()
                    refreshOverlayAvailability()
                }
            }
            registerScreenReceiver()
        }
        refreshOverlayAvailability()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            val bounds = AccessibilityEvent.WINDOWS_CHANGE_BOUNDS or AccessibilityEvent.WINDOWS_CHANGE_REMOVED
            val geometryChanged = event.windowChanges and bounds != 0
            if (geometryChanged && (event.windowId == gestureApp?.windowId || event.windowId == pendingGestureWindowId)) resetGestures(clearKey = false)
            if (mapper?.active == true) {
                val activation = AccessibilityEvent.WINDOWS_CHANGE_ADDED or AccessibilityEvent.WINDOWS_CHANGE_FOCUSED or
                    AccessibilityEvent.WINDOWS_CHANGE_ACTIVE
                if (event.windowChanges and (bounds or activation) != 0) mapper?.onBoundsChanged(event.windowId)
            } else if (geometryChanged || event.windowChanges and AccessibilityEvent.WINDOWS_CHANGE_ADDED != 0) {
                overlay?.onWindowBoundsChanged(event.windowId)
            }
            val focus = AccessibilityEvent.WINDOWS_CHANGE_FOCUSED or AccessibilityEvent.WINDOWS_CHANGE_ACTIVE
            if (geometryChanged || event.windowChanges and focus != 0) actions.invalidateWindow(event.windowId)
            if (!ownActivityInFront && probe == null &&
                (profiles?.selectedAppsOnly == true || overlay?.penPaletteOpen == true ||
                    profiles?.profiles.orEmpty().any { it.penPalettePinned == true }) &&
                event.windowChanges and (focus or AccessibilityEvent.WINDOWS_CHANGE_REMOVED or AccessibilityEvent.WINDOWS_CHANGE_ADDED) != 0
            ) {
                refreshOverlayAvailability()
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
        val app = if (foregroundIsExternal) AppContext(sourcePackage, event.windowId, modeFor(sourcePackage)) else null
        rememberForeground(app)
        mapper?.onForeground(sourcePackage, event.windowId)
        refreshOverlayAvailability()
    }

    private fun rememberForeground(app: AppContext?) {
        val previous = foreground
        foreground = app
        // Keep the down/up ownership decision, but do not carry tap sequences to another app.
        if (previous != foreground) {
            resetGestures(clearKey = false)
            overlay?.closeToolbar()
        }
        if (previous?.packageName != foreground?.packageName) {
            actions.cancel()
        } else if (previous != null && previous.windowId != foreground?.windowId) {
            actions.invalidateWindow(previous.windowId)
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        // API 34: Android may route this key to SystemUI instead of the accessibility filter.
        if (event.keyCode != KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) keyPresses++
        val current = activeKey
        if (!canInteract() || mapper?.active == true) {
            if (event.action == KeyEvent.ACTION_UP && current?.matches(event) == true) {
                activeKey = null
                return current.consume
            }
            return false
        }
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
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount != 0) return current?.takeIf { it.matches(event) }?.consume == true
            if (gestureSource == ButtonSource.EDGE) return false
            if (current != null) resetGestures(clearKey = true)
            val app = focusedApp()?.takeIf { showsDock(it.packageName) }
            if ((profiles?.selectedAppsOnly == true && app == null) || ownActivityInFront) return false
            val consume = app?.let { profiles?.profileFor(it.packageName)?.ownsButton } == true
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
                accept(ButtonInput.Up(event.eventTime, ButtonSource.KEY), gestureApp)
            }
            return current.consume
        }
        return false
    }

    /** Only touch events originating on the service-owned edge pill enter this path. */
    internal fun submitEdgeButton(down: Boolean, time: Long) {
        if (!canInteract() || probe != null || mapper?.active == true) return
        // An incomplete hardware key pair must not disable the touch fallback.
        if (down && gestureSource == ButtonSource.KEY) resetGestures(clearKey = false)
        val event = if (down) ButtonInput.Down(time, ButtonSource.EDGE) else ButtonInput.Up(time, ButtonSource.EDGE)
        accept(event, if (down) focusedApp() else gestureApp)
    }

    internal fun cancelEdgeButton() {
        if (gestureSource == ButtonSource.EDGE) resetGestures(clearKey = false)
    }

    internal fun configureGestures(config: GestureConfig) {
        resetGestures(clearKey = false)
        gestures = GestureRecognizer(config)
    }

    private fun runOverlayAction(action: PenAction, identity: TargetWindows.Identity?) {
        val app = identity?.let { AppContext(it.packageName, it.windowId, modeFor(it.packageName)) }
        runAction(action, app)
    }

    private fun runDockScroll(down: Boolean, identity: TargetWindows.Identity, fraction: Float) {
        val app = AppContext(identity.packageName, identity.windowId, modeFor(identity.packageName))
        runAction(if (down) PenAction.SCROLL_DOWN else PenAction.SCROLL_UP, app, fraction)
    }

    private fun scrollDuringPress(down: Boolean, identity: TargetWindows.Identity, fraction: Float): Boolean {
        val mode = profiles?.profileFor(identity.packageName)?.scrollMode ?: ScrollMode.AUTO
        return mode == ScrollMode.AUTO && actions.scrollDuringPress(down, identity, fraction)
    }

    private fun runAction(action: PenAction, app: AppContext?, fraction: Float? = null) {
        if (!showsDock(app?.packageName)) return
        val profile = app?.let { profiles?.profileFor(it.packageName) }
        val plan = profile?.actions?.get(action) ?: defaultActionPlan(action, app?.packageName)
        val scroll = if (action.isScroll) ActionResolver.ScrollStep(
            fraction,
            profile?.scrollMode ?: ScrollMode.AUTO,
            automaticSwipe = app?.mode in listOf(AppMode.BROWSER, AppMode.READING_MEDIA),
        ) else null
        actions.execute(action, app?.packageName, app?.windowId?.takeIf { it >= 0 }, plan, scroll) {
            report(it, app, action)
        }
    }

    private fun updateProfiles(edit: (ProfileFile) -> ProfileFile) {
        val scope = storeScope ?: return
        scope.launch {
            try {
                ProfilesStore.get(this@PenDockAccessibilityService).update(edit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showHint(R.string.dock_setting_save_error)
            }
        }
    }

    private fun installedApps(): List<Pair<String, String>> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return packageManager.queryIntentActivities(query, 0).asSequence()
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase(java.util.Locale.ROOT) }
            .toList()
    }

    private fun defaultActionPlan(action: PenAction, packageName: String?): ActionPlan {
        if (packageName != "com.samsung.android.app.notes") return ActionPlan()
        val label = when (action) {
            PenAction.UNDO -> "Undo"
            PenAction.REDO -> "Redo"
            else -> return ActionPlan()
        }
        return ActionPlan(TargetMapping(node = NodeSelector(descriptions = listOf(label), labels = listOf(label))))
    }

    private fun modeFor(packageName: String) =
        profiles?.profileFor(packageName)?.mode ?: AppModes.forPackage(packageName)

    private fun focusedApp() = windows.focusedIdentity()?.let {
        AppContext(it.packageName, it.windowId, modeFor(it.packageName))
    }

    private fun startDockMapping(
        action: PenAction, expected: TargetWindows.Identity, bar: PixelBounds?, fromWheel: Boolean = false,
    ): Boolean {
        val activeMapper = mapper ?: return false
        val loaded = profiles ?: return false
        if (!action.canMapFromDock || action.isScroll || !canInteract() || ownActivityInFront || probe != null || activeMapper.active ||
            !loaded.showsDock(expected.packageName)
        ) return false
        val target = windows.snapshot(expected.packageName)?.takeIf { it.identity == expected } ?: return false
        val baseline = loaded.profileFor(expected.packageName)?.actions?.get(action) ?: ActionPlan()
        val request = MappingRequest(expected.packageName, action,
            CaptureScope.forDock(baseline, target.orientation, target.bucket))
        resetGestures(clearKey = false)
        actions.cancel()
        val started = activeMapper.startFromDock(request, baseline, target) { saved ->
            overlay?.restoreAfterMapping(expected, action, saved, fromWheel, bar)
        }
        if (!started && bar != null) overlay?.restoreAfterMapping(expected, action, false, fromWheel, bar)
        return started
    }

    internal fun armMapper(token: String, request: MappingRequest): Boolean {
        val loaded = profiles ?: return false
        if (!canInteract() || probe != null || mapper?.active == true) return false
        resetGestures(clearKey = false)
        actions.cancel()
        val baseline = loaded.profileFor(request.packageName)?.actions?.get(request.action) ?: ActionPlan()
        return mapper?.arm(token, request, baseline) == true
    }

    internal fun cancelMapper(token: String) = mapper?.close(token)


    override fun onInterrupt() {
        resetGestures(clearKey = false)
        actions.cancel()
        mapper?.close()
        overlay?.closePenPalette()
        overlay?.closeToolbar()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        resetGestures(clearKey = false)
        actions.cancel()
        mapper?.close()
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
        if (command == PenDetection.DIAGNOSTICS) return probeResult().apply {
            putInt(PenDetection.KEY_PRESSES, keyPresses)
            putInt(PenDetection.PILL_TOUCHES, pillTouches)
            putInt(PenDetection.PILL_STYLUS_TOUCHES, pillStylusTouches)
            putString(PenDetection.LAST_ACTION_RESULT, lastActionResult?.name)
            putBoolean(PenDetection.PROFILES_LOADED, profiles != null)
            putBoolean(PenDetection.SELECTED_APPS_ONLY, profiles?.selectedAppsOnly == true)
            putInt(PenDetection.SELECTED_APP_COUNT, profiles?.profiles.orEmpty().count { it.showDock == true })
        }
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
        mapper?.close()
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
        // The remote UI process may have died and removed the death recipient already.
        try {
            connection.owner.unlinkToDeath(connection.death, 0)
        } catch (_: NoSuchElementException) {
            // Nothing remains registered.
        }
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
        watchWindowBounds()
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
        if (!canInteract() || !showsDock(app?.packageName)) return
        when (gesture) {
            PenGesture.Single, PenGesture.Double, PenGesture.Triple -> {
                gestureApp = null
                gestureSource = null
                val tap = when (gesture) {
                    PenGesture.Single -> TapGesture.SINGLE
                    PenGesture.Double -> TapGesture.DOUBLE
                    else -> TapGesture.TRIPLE
                }
                val binding = app?.let { profiles?.profileFor(it.packageName)?.binding(tap) } ?: TapBinding.default(tap)
                when (binding.kind) {
                    TapKind.TOOLBAR -> overlay?.toggleToolbar() ?: showHint(R.string.pen_button_detected)
                    TapKind.ACTION -> {
                        val action = requireNotNull(binding.action)
                        if (app == null) report(ActionResult.UNAVAILABLE) else {
                            enqueueGestureAction(action, app)
                        }
                    }
                    TapKind.DISABLED -> Unit
                }
            }

            PenGesture.HoldStart -> {
                actions.cancel()
                overlay?.closeToolbar()
            }

            PenGesture.HoldEnd -> {
                gestureApp = null
                gestureSource = null
                if (app != null) {
                    profiles?.profileFor(app.packageName)?.holdAction?.let { enqueueGestureAction(it, app) }
                }
            }
        }
    }

    private fun report(result: ActionResult, app: AppContext? = null, action: PenAction? = null) {
        lastActionResult = result
        val dock = overlay
        if (dock != null) {
            val open: (() -> Unit)? = if (app != null && app.windowId >= 0 && action != null &&
                action.canMapFromDock && !action.isScroll
            ) ({
                if (!startDockMapping(action, TargetWindows.Identity(app.windowId, app.packageName), null)) {
                    showHint(R.string.action_unavailable)
                }
            }) else null
            val identity = app?.takeIf { it.windowId >= 0 }?.let { TargetWindows.Identity(it.windowId, it.packageName) }
            dock.onActionResult(result, identity, action, open)
        } else when (result) {
            ActionResult.UNMAPPED -> showHint(R.string.action_unmapped)
            ActionResult.UNAVAILABLE -> showHint(R.string.action_unavailable)
            ActionResult.INTERRUPTED -> showHint(R.string.action_interrupted)
            ActionResult.ACCEPTED -> Unit
        }
    }

    private fun openUi(activity: String, extras: Intent.() -> Unit = {}) {
        val intent = Intent().setClassName(packageName, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply(extras)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            showHint(R.string.action_unmapped)
        } catch (_: SecurityException) {
            showHint(R.string.action_unmapped)
        }
    }

    private fun showHint(text: Int) {
        feedback?.cancel()
        feedback = Toast.makeText(this, text, Toast.LENGTH_SHORT).also { it.show() }
    }

    private fun currentImePackage(): String? =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    private fun KeyPress.matches(event: KeyEvent): Boolean = device == event.deviceId && downTime == event.downTime

    private fun enqueueGestureAction(action: PenAction, app: AppContext) {
        pendingGestureAction?.let(main::removeCallbacks)
        val pending = Runnable {
            pendingGestureAction = null
            pendingGestureWindowId = null
            watchWindowBounds()
            if (canInteract() && probe == null && mapper?.active != true && focusedApp() == app) runAction(action, app)
        }
        pendingGestureAction = pending
        pendingGestureWindowId = app.windowId
        main.post(pending)
    }

    private fun resetGestures(clearKey: Boolean) {
        deadlines.remove(gestureDeadline)
        pendingGestureAction?.let(main::removeCallbacks)
        pendingGestureAction = null
        pendingGestureWindowId = null
        gestures.reset()
        gestureApp = null
        gestureSource = null
        if (clearKey) activeKey = null
        watchWindowBounds()
    }

    private fun watchWindowBounds() {
        if (connected !== this) return
        val watch = dockWatchesBounds || mapper?.active == true || gestures.isActive ||
            pendingGestureAction != null || actions.hasPendingAction || profiles?.selectedAppsOnly == true
        val info = serviceInfo ?: return
        val flag = AccessibilityEvent.TYPE_WINDOWS_CHANGED
        val types = if (watch) info.eventTypes or flag else info.eventTypes and flag.inv()
        if (types != info.eventTypes) {
            info.eventTypes = types
            serviceInfo = info
        }
    }

    private fun canInteract(): Boolean =
        connected === this &&
            getSystemService(PowerManager::class.java)?.isInteractive == true &&
            getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false

    private fun refreshOverlayAvailability() {
        var showDock = canInteract() && !ownActivityInFront && probe == null && mapper?.active != true && profiles != null
        if (showDock && profiles?.selectedAppsOnly == true) {
            val identity = windows.focusedIdentity()
            rememberForeground(identity?.let { AppContext(it.packageName, it.windowId, modeFor(it.packageName)) })
            showDock = showsDock(identity?.packageName)
        }
        overlay?.setAvailable(showDock)
    }

    private fun showsDock(packageName: String?) = profiles?.showsDock(packageName) == true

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
        mapper?.close()
        mapper = null
        overlay?.close()
        overlay = null
        storeScope?.cancel()
        storeScope = null
        appList = emptyList()
        profiles = null
        foreground = null
        foregroundIsExternal = false
        ownActivityInFront = false
        dockWatchesBounds = false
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
