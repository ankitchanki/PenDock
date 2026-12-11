package com.pendock.core.action

import kotlinx.serialization.Serializable

@Serializable
enum class PenAction {
    BACK, HOME, RECENTS, SCREENSHOT, PLAY_PAUSE, SEEK_FORWARD, SEEK_BACKWARD, SCROLL_DOWN,
    UNDO, REDO, PEN, PEN_BLACK, PEN_BLUE, PEN_RED, PEN_WIDTH_2PT, PEN_WIDTH_5PT,
    HIGHLIGHTER, LASSO, FORWARD, RELOAD, NEW_TAB, HIGHLIGHT, SCROLL_UP;

    val isScroll: Boolean get() = this == SCROLL_UP || this == SCROLL_DOWN
    val isHistory: Boolean get() = this == UNDO || this == REDO
}

@Serializable
data class NodeSelector(
    val viewId: String? = null,
    val descriptions: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
)

@Serializable
data class TargetMapping(
    val node: NodeSelector? = null,
    val coordinates: List<CoordinateMapping> = emptyList(),
) {
    fun variantFor(orientation: Orientation, bucket: WidthBucket): CoordinateMapping? =
        ProfileMatch.select(coordinates.associateBy(CoordinateMapping::match), orientation, bucket)

    fun selectorFor(variant: CoordinateMapping?, useCapturedId: Boolean = true): NodeSelector? {
        if (variant?.replayPoint == true) return null
        val capturedId = variant?.viewId?.takeIf { useCapturedId && node?.viewId == null }
        return if (capturedId == null) node else (node ?: NodeSelector()).copy(viewId = capturedId)
    }

    fun withCoordinate(mapping: CoordinateMapping) =
        copy(coordinates = coordinates.filterNot { it.match == mapping.match } + mapping)
}

@Serializable
data class CoordinateMapping(
    val match: ProfileMatch = ProfileMatch(),
    val target: CoordinateTarget,
    val viewId: String? = null,
    val replayPoint: Boolean = false,
)

@Serializable
data class MacroStep(val target: TargetMapping, val delayAfterMs: Long = 0) {
    init {
        require(delayAfterMs in 0..1000)
    }
}

@Serializable
data class ActionPlan(
    val direct: TargetMapping = TargetMapping(),
    val macro: List<MacroStep> = emptyList(),
) {
    init {
        require(macro.size <= 8)
    }
}
