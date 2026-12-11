package com.pendock.service.mapper

import com.pendock.core.action.PixelBounds
import com.pendock.service.overlay.place

internal fun mapperPanelBounds(safe: PixelBounds, cursor: PixelBounds, width: Int, height: Int, gap: Int): PixelBounds {
    val right = safe.place(safe.right - width - gap, safe.top + gap, width, height)
    if (cursor.top >= right.bottom + gap) return right
    val besideRight = cursor.right + gap
    if (besideRight + width <= safe.right) return safe.place(besideRight, right.top, width, height)
    val besideLeft = cursor.left - gap - width
    if (besideLeft >= safe.left) return safe.place(besideLeft, right.top, width, height)
    // In a narrow pane clear the marker by the smallest vertical distance available.
    if (cursor.right + gap <= right.left || cursor.left - gap >= right.right) return right
    return safe.place(right.left, cursor.bottom + gap, width, height)
}
