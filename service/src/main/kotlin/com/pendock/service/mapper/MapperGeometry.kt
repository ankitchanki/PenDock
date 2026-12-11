package com.pendock.service.mapper

import com.pendock.core.action.PixelBounds
import com.pendock.service.overlay.place

internal fun mapperPanelBounds(
    safe: PixelBounds, cursor: PixelBounds, width: Int, height: Int, gap: Int, footerHeight: Int,
): PixelBounds {
    val right = safe.place(safe.right - width - gap, safe.top + gap, width, height)
    if (cursor.top >= right.bottom + gap) return right
    val besideRight = cursor.right + gap
    if (besideRight + width <= safe.right) return safe.place(besideRight, right.top, width, height)
    val besideLeft = cursor.left - gap - width
    if (besideLeft >= safe.left) return safe.place(besideLeft, right.top, width, height)

    // Clamping a tall Test result below the cursor can hide the entire drag target.
    // Prefer the top when it fits; otherwise give the scrolling details the larger space.
    val above = cursor.top - safe.top
    val below = safe.bottom - cursor.bottom
    if (above >= height + gap) return safe.place(right.left, safe.top, width, height)
    if (below >= height + gap) return safe.place(right.left, cursor.bottom + gap, width, height)
    val room = maxOf(above, below)
    // Keep enough height for at least one line of status as well as the buttons.
    if (room < footerHeight + footerHeight / 2 + gap) {
        // A short landscape pane may still fit three full-size buttons beside the marker.
        val leftSpace = cursor.left - safe.left - gap
        val rightSpace = safe.right - besideRight
        if (maxOf(leftSpace, rightSpace) >= 3 * footerHeight + 2 * gap) {
            return if (rightSpace >= leftSpace) safe.place(besideRight, right.top, rightSpace, height)
            else safe.place(safe.left, right.top, leftSpace, height)
        }
    }
    val fitted = (room - gap).coerceIn(footerHeight, height)
    return safe.place(right.left, if (above >= below) safe.top else safe.bottom - fitted, width, fitted)
}
