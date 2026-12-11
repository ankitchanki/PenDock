package com.pendock.service.action

import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import kotlin.math.roundToInt

internal data class FingerSwipe(val area: PixelBounds, val paths: List<Pair<PixelPoint, PixelPoint>>) {
    companion object {
        fun plan(
            visible: PixelBounds,
            density: Double,
            fraction: Float,
            down: Boolean,
            fingers: Int,
        ): FingerSwipe? {
            val margin = (12 * density).roundToInt().coerceAtLeast(1)
            val minimum = (24 * density).roundToInt().coerceAtLeast(1)
            val spacing = if (fingers == 2) (36 * density).roundToInt().coerceAtLeast(2) else 0
            val travel = visible.height - margin * 2 - 1
            if (travel < minimum || visible.width <= spacing + margin * 2) return null
            val distance = (visible.height * fraction).roundToInt().coerceIn(minimum, travel)
            val left = visible.left + (visible.width - spacing) / 2
            val right = left + spacing
            val top = visible.top + (visible.height - distance) / 2
            val bottom = top + distance
            val points = if (fingers == 2) listOf(left, right) else listOf(left)
            val paths = points.map { x ->
                PixelPoint(x, if (down) bottom else top) to PixelPoint(x, if (down) top else bottom)
            }
            return FingerSwipe(PixelBounds(left, top, right + 1, bottom + 1), paths)
        }
    }
}
