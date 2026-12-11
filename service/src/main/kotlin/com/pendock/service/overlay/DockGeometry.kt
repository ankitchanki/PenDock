package com.pendock.service.overlay

import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class DockEdge { LEFT, TOP, RIGHT, BOTTOM }

internal data class DockPosition(val edge: DockEdge = DockEdge.RIGHT, val fraction: Float = 0.5f) {
    init {
        require(fraction in 0f..1f)
    }

    fun bounds(safe: PixelBounds, size: Int): PixelBounds {
        val width = minOf(size, safe.width)
        val height = minOf(size, safe.height)
        val x = when (edge) {
            DockEdge.LEFT -> safe.left
            DockEdge.RIGHT -> safe.right - width
            DockEdge.TOP, DockEdge.BOTTOM -> safe.left + ((safe.width - width) * fraction).roundToInt()
        }
        val y = when (edge) {
            DockEdge.TOP -> safe.top
            DockEdge.BOTTOM -> safe.bottom - height
            DockEdge.LEFT, DockEdge.RIGHT -> safe.top + ((safe.height - height) * fraction).roundToInt()
        }
        return PixelBounds(x, y, x + width, y + height)
    }

    fun moveAlong(delta: Float) = copy(fraction = (fraction + delta).coerceIn(0f, 1f))

    companion object {
        fun nearest(point: PixelPoint, safe: PixelBounds, size: Int): DockPosition {
            val edge = DockEdge.entries.minBy { edge ->
                when (edge) {
                    DockEdge.LEFT -> abs(point.x - safe.left)
                    DockEdge.TOP -> abs(point.y - safe.top)
                    DockEdge.RIGHT -> abs(point.x - safe.right)
                    DockEdge.BOTTOM -> abs(point.y - safe.bottom)
                }
            }
            val vertical = edge == DockEdge.LEFT || edge == DockEdge.RIGHT
            val span = if (vertical) safe.height else safe.width
            val coordinate = if (vertical) point.y - safe.top else point.x - safe.left
            val travel = span - size
            val fraction = if (travel > 0) (coordinate - size / 2f) / travel else 0.5f
            return DockPosition(edge, fraction.coerceIn(0f, 1f))
        }
    }
}

internal fun PixelBounds.center() = PixelPoint(left + width / 2, top + height / 2)

internal fun PixelBounds.avoid(covered: PixelBounds?): PixelBounds? {
    if (covered == null || !overlaps(covered)) return this
    return listOfNotNull(
        covered.top.takeIf { it > top }?.let { copy(bottom = it) },
        covered.bottom.takeIf { it < bottom }?.let { copy(top = it) },
        covered.left.takeIf { it > left }?.let { copy(right = it) },
        covered.right.takeIf { it < right }?.let { copy(left = it) },
    ).maxByOrNull { it.width.toLong() * it.height }
}

internal fun PixelBounds.place(x: Int, y: Int, width: Int, height: Int): PixelBounds {
    val w = width.coerceIn(1, this.width)
    val h = height.coerceIn(1, this.height)
    val left = x.coerceIn(this.left, right - w)
    val top = y.coerceIn(this.top, bottom - h)
    return PixelBounds(left, top, left + w, top + h)
}

internal fun toolbarBounds(
    safe: PixelBounds,
    pill: PixelBounds,
    dockEdge: DockEdge,
    width: Int,
    height: Int,
    gap: Int,
    rightDock: Boolean,
): PixelBounds {
    val center = pill.center()
    val x = if (rightDock) safe.right - width - gap else when (dockEdge) {
        DockEdge.LEFT -> pill.right + gap
        DockEdge.RIGHT -> pill.left - width - gap
        DockEdge.TOP, DockEdge.BOTTOM -> center.x - width / 2
    }
    val y = when {
        rightDock && dockEdge == DockEdge.TOP -> pill.bottom + gap
        rightDock && dockEdge == DockEdge.BOTTOM -> pill.top - height - gap
        rightDock -> center.y - height / 2
        dockEdge == DockEdge.TOP -> pill.bottom + gap
        dockEdge == DockEdge.BOTTOM -> pill.top - height - gap
        else -> center.y - height / 2
    }
    val bounds = safe.place(x, y, width, height)
    if (!bounds.overlaps(pill)) return bounds
    // A right-aligned browser dock can line up with its handle in a short window.
    val above = pill.top - height - gap
    val below = pill.bottom + gap
    return listOf(
        safe.place(x, above, width, height),
        safe.place(x, below, width, height),
        safe.place(pill.left - width - gap, y, width, height),
        safe.place(pill.right + gap, y, width, height),
    ).firstOrNull { !it.overlaps(pill) } ?: bounds
}

private fun PixelBounds.overlaps(other: PixelBounds): Boolean =
    left < other.right && right > other.left && top < other.bottom && bottom > other.top
