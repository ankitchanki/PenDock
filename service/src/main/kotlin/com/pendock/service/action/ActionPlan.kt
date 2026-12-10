package com.pendock.service.action

import com.pendock.core.action.CoordinateTarget
import com.pendock.core.action.ProfileMatch

internal enum class PenAction {
    BACK, HOME, RECENTS, SCREENSHOT, PLAY_PAUSE, SEEK_FORWARD, SEEK_BACKWARD, SCROLL_DOWN,
    UNDO, REDO, PEN, PEN_BLACK, PEN_BLUE, PEN_RED, PEN_WIDTH_2PT, PEN_WIDTH_5PT,
    HIGHLIGHTER, LASSO, FORWARD, RELOAD, NEW_TAB, HIGHLIGHT,
}

internal data class NodeSelector(
    val viewId: String? = null,
    val descriptions: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
)

internal data class TargetMapping(
    val node: NodeSelector? = null,
    val coordinates: Map<ProfileMatch, CoordinateTarget> = emptyMap(),
)

internal data class MacroStep(val target: TargetMapping, val delayAfterMs: Long = 0) {
    init {
        require(delayAfterMs in 0..1000)
    }
}

internal data class ActionPlan(
    val direct: TargetMapping = TargetMapping(),
    val macro: List<MacroStep> = emptyList(),
) {
    init {
        require(macro.size <= 8)
    }
}

internal enum class ActionResult { ACCEPTED, UNMAPPED, UNAVAILABLE, INTERRUPTED }

internal fun interface GestureVisibility {
    /** Make PenDock's overlay untouchable and return the operation that restores touchability. */
    fun suspendTouch(): () -> Unit
}
