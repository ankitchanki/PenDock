package com.pendock.core.action

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable
enum class Anchor(val x: Double, val y: Double) {
    TOP_LEFT(0.0, 0.0),
    TOP_RIGHT(1.0, 0.0),
    BOTTOM_LEFT(0.0, 1.0),
    BOTTOM_RIGHT(1.0, 1.0),
    TOP_CENTER(0.5, 0.0),
    BOTTOM_CENTER(0.5, 1.0),
    CENTER(0.5, 0.5),
}

@Serializable
enum class Orientation { PORTRAIT, LANDSCAPE }

@Serializable
enum class WidthBucket {
    COMPACT, MEDIUM, EXPANDED;

    companion object {
        fun fromDp(width: Double): WidthBucket = when {
            width < 600 -> COMPACT
            width < 840 -> MEDIUM
            else -> EXPANDED
        }
    }
}

data class PixelBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    init {
        require(right > left && bottom > top)
    }

    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

data class PixelPoint(val x: Int, val y: Int)

@Serializable
data class CoordinateTarget(
    val anchor: Anchor,
    val offsetXdp: Double,
    val offsetYdp: Double,
    val xPct: Double,
    val yPct: Double,
) {
    init {
        require(offsetXdp.isFinite() && offsetYdp.isFinite())
        require(xPct in 0.0..1.0 && yPct in 0.0..1.0)
    }

    companion object {
        fun capture(anchor: Anchor, window: PixelBounds, point: PixelPoint, density: Double): CoordinateTarget {
            require(density.isFinite() && density > 0)
            val x = (point.x - window.left).toDouble()
            val y = (point.y - window.top).toDouble()
            return CoordinateTarget(
                anchor,
                (x - anchor.x * window.width) / density,
                (y - anchor.y * window.height) / density,
                x / window.width,
                y / window.height,
            )
        }
    }

    fun resolve(window: PixelBounds, safe: PixelBounds, density: Double): PixelPoint {
        require(density.isFinite() && density > 0)
        val x = window.left + anchor.x * window.width + offsetXdp * density
        val y = window.top + anchor.y * window.height + offsetYdp * density
        val anchorFits = x >= window.left && x <= window.right && y >= window.top && y <= window.bottom
        val resolvedX = if (anchorFits) x else window.left + xPct * window.width
        val resolvedY = if (anchorFits) y else window.top + yPct * window.height
        return PixelPoint(
            resolvedX.roundToInt().coerceIn(safe.left, safe.right - 1),
            resolvedY.roundToInt().coerceIn(safe.top, safe.bottom - 1),
        )
    }
}

@Serializable
data class ProfileMatch(val orientation: Orientation? = null, val bucket: WidthBucket? = null) {
    init {
        require(orientation != null || bucket == null)
    }

    companion object {
        fun <T> select(profiles: Map<ProfileMatch, T>, orientation: Orientation, width: WidthBucket): T? =
            profiles[ProfileMatch(orientation, width)] ?: profiles[ProfileMatch(orientation)] ?: profiles[ProfileMatch()]
    }
}
