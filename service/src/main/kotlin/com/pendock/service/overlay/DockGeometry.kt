package com.pendock.service.overlay

import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class DockEdge { LEFT, TOP, RIGHT, BOTTOM }

internal val DockEdge.isSide: Boolean get() = this == DockEdge.LEFT || this == DockEdge.RIGHT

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
        fun nearEdge(point: PixelPoint, safe: PixelBounds, size: Int, threshold: Int): DockPosition? {
            val distance = minOf(abs(point.x - safe.left), abs(point.x - safe.right),
                abs(point.y - safe.top), abs(point.y - safe.bottom))
            return if (distance <= threshold) nearest(point, safe, size) else null
        }

        fun nearest(point: PixelPoint, safe: PixelBounds, size: Int): DockPosition {
            val edge = DockEdge.entries.minBy { edge ->
                when (edge) {
                    DockEdge.LEFT -> abs(point.x - safe.left)
                    DockEdge.TOP -> abs(point.y - safe.top)
                    DockEdge.RIGHT -> abs(point.x - safe.right)
                    DockEdge.BOTTOM -> abs(point.y - safe.bottom)
                }
            }
            val vertical = edge.isSide
            val span = if (vertical) safe.height else safe.width
            val coordinate = if (vertical) point.y - safe.top else point.x - safe.left
            val travel = span - size
            val fraction = if (travel > 0) (coordinate - size / 2f) / travel else 0.5f
            return DockPosition(edge, fraction.coerceIn(0f, 1f))
        }
    }
}

internal data class FloatingPosition(val x: Float, val y: Float) {
    fun bounds(safe: PixelBounds, width: Int, height: Int): PixelBounds = safe.place(
        safe.left + (safe.width * x).roundToInt() - width / 2,
        safe.top + (safe.height * y).roundToInt() - height / 2,
        width, height,
    )

    companion object {
        fun at(point: PixelPoint, safe: PixelBounds) = FloatingPosition(
            ((point.x - safe.left).toFloat() / safe.width).coerceIn(0f, 1f),
            ((point.y - safe.top).toFloat() / safe.height).coerceIn(0f, 1f),
        )
    }
}

internal fun PixelBounds.center() = PixelPoint(left + width / 2, top + height / 2)

internal fun PixelBounds.draggedWithin(safe: PixelBounds, start: PixelPoint, pointer: PixelPoint): PixelBounds =
    safe.place(left + pointer.x - start.x, top + pointer.y - start.y, width, height)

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

internal fun penHandleBounds(safe: PixelBounds, position: DockPosition, size: Int, dock: PixelBounds?): PixelBounds? {
    val desired = position.bounds(safe, size)
    return clearHandleBounds(safe, desired, dock, position.edge)
}

internal fun clearHandleBounds(safe: PixelBounds, desired: PixelBounds, dock: PixelBounds?, edge: DockEdge? = null): PixelBounds? {
    if (dock == null || !desired.overlaps(dock)) return desired
    val around = buildList {
        if (edge == null || edge.isSide) {
            add(safe.place(desired.left, dock.top - desired.height, desired.width, desired.height))
            add(safe.place(desired.left, dock.bottom, desired.width, desired.height))
        }
        if (edge == null || !edge.isSide) {
            add(safe.place(dock.left - desired.width, desired.top, desired.width, desired.height))
            add(safe.place(dock.right, desired.top, desired.width, desired.height))
        }
    }
    return around.filterNot { it.overlaps(dock) }.minByOrNull { abs(it.top - desired.top) + abs(it.left - desired.left) }
}

internal fun penHandleDrop(handle: PixelBounds, safe: PixelBounds, gap: Int): DockPosition? =
    DockPosition.nearEdge(handle.center(), safe, handle.width, handle.width / 2 + gap)

internal fun penPaletteBounds(
    safe: PixelBounds, handle: PixelBounds, edge: DockEdge, length: Int, thickness: Int, minimum: Int,
): PixelBounds? {
    val space = when (edge) {
        DockEdge.LEFT -> safe.right - handle.right
        DockEdge.TOP -> safe.bottom - handle.bottom
        DockEdge.RIGHT -> handle.left - safe.left
        DockEdge.BOTTOM -> handle.top - safe.top
    }
    if (space < minimum) return null
    val inward = when (edge) {
        DockEdge.LEFT -> safe.copy(left = handle.right)
        DockEdge.TOP -> safe.copy(top = handle.bottom)
        DockEdge.RIGHT -> safe.copy(right = handle.left)
        DockEdge.BOTTOM -> safe.copy(bottom = handle.top)
    }
    if (inward.width < minimum || inward.height < minimum) return null
    val center = handle.center()
    return when (edge) {
        DockEdge.LEFT -> inward.place(inward.left, center.y - length / 2, thickness, length)
        DockEdge.RIGHT -> inward.place(inward.right - thickness, center.y - length / 2, thickness, length)
        DockEdge.TOP -> inward.place(center.x - length / 2, inward.top, length, thickness)
        DockEdge.BOTTOM -> inward.place(center.x - length / 2, inward.bottom - thickness, length, thickness)
    }
}

internal fun penWheelBounds(
    safe: PixelBounds, edge: DockEdge, handle: PixelBounds?, origin: PixelPoint, size: Int, dock: PixelBounds? = null,
): PixelBounds? {
    if (safe.width < size || safe.height < size) return null
    if (handle != null) {
        val wheel = penPaletteBounds(safe, handle, edge, size, size, size) ?: return null
        if (dock == null || !wheel.overlaps(dock)) return wheel
        val clear = if (edge.isSide) listOf(
            safe.place(wheel.left, dock.top - size, size, size), safe.place(wheel.left, dock.bottom, size, size),
        ) else listOf(
            safe.place(dock.left - size, wheel.top, size, size), safe.place(dock.right, wheel.top, size, size),
        )
        return clear.filterNot { it.overlaps(dock) }.minByOrNull { abs(it.top - wheel.top) + abs(it.left - wheel.left) }
            ?: wheel
    }
    val preferred = safe.place(origin.x - size / 2, origin.y - size - size / 8, size, size)
    if (preferred.bottom <= origin.y - size / 8) return preferred
    return safe.place(origin.x - size / 2, origin.y + size / 8, size, size)
}

internal fun penWheelDrop(wheel: PixelBounds, safe: PixelBounds, handleSize: Int, gap: Int): DockPosition? =
    DockPosition.nearEdge(wheel.center(), safe, handleSize, wheel.width / 2 + gap)

internal fun panelBeside(
    safe: PixelBounds,
    bar: PixelBounds,
    width: Int,
    height: Int,
    gap: Int,
    anchor: PixelPoint = bar.center(),
    preferVertical: Boolean = false,
): PixelBounds? {
    val left = bar.left - safe.left - gap
    val right = safe.right - bar.right - gap
    val top = bar.top - safe.top - gap
    val bottom = safe.bottom - bar.bottom - gap
    val w = width.coerceAtMost(safe.width)
    val h = height.coerceAtMost(safe.height)
    val x = anchor.x - w / 2
    val y = anchor.y - h / 2
    val side = when {
        right >= w && (left < w || right >= left) -> safe.place(bar.right + gap, y, w, h)
        left >= w -> safe.place(bar.left - gap - w, y, w, h)
        else -> null
    }
    val stacked = when {
        preferVertical && top >= h -> safe.place(x, bar.top - gap - h, w, h)
        bottom >= h && (top < h || bottom >= top) -> safe.place(x, bar.bottom + gap, w, h)
        top >= h -> safe.place(x, bar.top - gap - h, w, h)
        else -> null
    }
    return if (preferVertical) stacked ?: side else side ?: stacked
}

private fun PixelBounds.overlaps(other: PixelBounds): Boolean =
    left < other.right && right > other.left && top < other.bottom && bottom > other.top
