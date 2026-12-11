package com.pendock.core.profile

import com.pendock.core.action.ActionPlan
import com.pendock.core.action.CoordinateMapping
import com.pendock.core.action.MacroStep
import com.pendock.core.action.Orientation
import com.pendock.core.action.PenAction
import com.pendock.core.action.ProfileMatch
import com.pendock.core.action.TargetMapping
import com.pendock.core.action.WidthBucket
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TapGesture { SINGLE, DOUBLE, TRIPLE }

@Serializable
enum class TapKind { TOOLBAR, ACTION, DISABLED }

@Serializable
enum class ScrollMode { AUTO, ONE_FINGER, TWO_FINGERS }

@Serializable
data class TapBinding(val kind: TapKind, val action: PenAction? = null) {
    init {
        require((kind == TapKind.ACTION) == (action != null))
    }

    companion object {
        fun default(gesture: TapGesture): TapBinding = when (gesture) {
            TapGesture.SINGLE -> TapBinding(TapKind.TOOLBAR)
            TapGesture.DOUBLE -> TapBinding(TapKind.ACTION, PenAction.UNDO)
            TapGesture.TRIPLE -> TapBinding(TapKind.ACTION, PenAction.LASSO)
        }
    }
}

enum class CaptureScope {
    WINDOW_SIZE, ORIENTATION, ALL_WINDOWS;

    fun match(orientation: Orientation, bucket: WidthBucket): ProfileMatch = when (this) {
        WINDOW_SIZE -> ProfileMatch(orientation, bucket)
        ORIENTATION -> ProfileMatch(orientation)
        ALL_WINDOWS -> ProfileMatch()
    }

    companion object {
        fun forDock(plan: ActionPlan, orientation: Orientation, bucket: WidthBucket): CaptureScope =
            if (plan.direct.coordinates.any { it.match == ProfileMatch(orientation, bucket) }) WINDOW_SIZE else ORIENTATION
    }
}

data class MappingRequest(
    val packageName: String,
    val action: PenAction,
    val scope: CaptureScope,
    val macroIndex: Int? = null,
)

@Serializable
data class AppProfile(
    @SerialName("package") val packageName: String,
    val mode: AppMode = AppModes.forPackage(packageName),
    val ownsButton: Boolean = false,
    val taps: Map<TapGesture, TapBinding> = emptyMap(),
    val actions: Map<PenAction, ActionPlan> = emptyMap(),
    val showDock: Boolean? = null,
    val holdAction: PenAction? = null,
    val toolbar: List<PenAction>? = null,
    val scrollMode: ScrollMode? = null,
    val penPalettePinned: Boolean? = null,
) {
    init {
        require(toolbar == null || toolbar.size == toolbar.distinct().size) { "Duplicate toolbar action." }
    }

    fun binding(gesture: TapGesture) = taps[gesture] ?: TapBinding.default(gesture)

    fun dockTools() = toolbar ?: mode.dockTools()

    fun withAction(action: PenAction, plan: ActionPlan): AppProfile =
        copy(actions = if (plan == ActionPlan()) actions - action else actions + (action to plan))
}

@Serializable
data class ProfileFile(
    val schemaVersion: Int,
    val appVersion: String,
    val profiles: List<AppProfile>,
    val selectedAppsOnly: Boolean = false,
) {
    fun profileFor(packageName: String) = profiles.find { it.packageName == packageName }

    fun showsDock(packageName: String?): Boolean =
        !selectedAppsOnly || (packageName != null && profileFor(packageName)?.showDock == true)

    fun update(packageName: String, edit: (AppProfile) -> AppProfile): ProfileFile {
        val edited = edit(profileFor(packageName) ?: AppProfile(packageName))
        require(edited.packageName == packageName)
        return copy(profiles = (profiles.filterNot { it.packageName == packageName } + edited).sortedBy { it.packageName })
    }

    fun mergedWith(imported: ProfileFile): ProfileFile =
        imported.profiles.fold(this) { current, incoming ->
            current.update(incoming.packageName) { existing ->
                incoming.copy(
                    actions = existing.actions + incoming.actions,
                    taps = existing.taps + incoming.taps,
                    showDock = incoming.showDock ?: existing.showDock,
                    holdAction = incoming.holdAction ?: existing.holdAction,
                    toolbar = incoming.toolbar ?: existing.toolbar,
                    scrollMode = incoming.scrollMode ?: existing.scrollMode,
                    penPalettePinned = incoming.penPalettePinned ?: existing.penPalettePinned,
                )
            }
        }

    fun capture(request: MappingRequest, baseline: ActionPlan, coordinate: CoordinateMapping): ProfileFile =
        update(request.packageName) { profile ->
            val plan = profile.actions[request.action] ?: ActionPlan()
            require(plan == baseline) { "The mapping changed while the Mapper was open." }
            val index = request.macroIndex
            fun captured(old: TargetMapping) = old.withCoordinate(coordinate)
            val edited = if (index == null) plan.copy(direct = captured(plan.direct)) else {
                require(index in 0..plan.macro.size && index < 8)
                val steps = plan.macro.toMutableList()
                val old = steps.getOrNull(index) ?: MacroStep(TargetMapping())
                val updated = old.copy(target = captured(old.target))
                if (index == steps.size) steps.add(updated) else steps[index] = updated
                plan.copy(macro = steps)
            }
            profile.withAction(request.action, edited)
        }
}
