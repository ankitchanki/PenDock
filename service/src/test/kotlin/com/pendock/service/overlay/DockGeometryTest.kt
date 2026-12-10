package com.pendock.service.overlay

import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockGeometryTest {
    @Test fun storedFractionAdaptsToNewOrientationAndInsets() {
        val position = DockPosition(DockEdge.RIGHT, 0.25f)
        assertEquals(PixelBounds(892, 316, 940, 364), position.bounds(PixelBounds(0, 28, 940, 1228), 48))
        assertEquals(PixelBounds(1152, 230, 1200, 278), position.bounds(PixelBounds(100, 42, 1200, 842), 48))
    }

    @Test fun draggingSnapsToNearestEdgeAndKeepsTheCenterNearThePointer() {
        val safe = PixelBounds(30, 50, 530, 850)
        val moved = DockPosition.nearest(PixelPoint(210, 58), safe, 48)
        assertEquals(DockEdge.TOP, moved.edge)
        assertEquals(PixelPoint(210, 74), moved.bounds(safe, 48).center())
        assertEquals(0f, moved.moveAlong(-1f).fraction)
        assertEquals(1f, moved.moveAlong(1f).fraction)
    }

    @Test fun browserDockRemainsRightAlignedAndDoesNotCoverTheHandle() {
        val safe = PixelBounds(0, 0, 500, 900)
        val pill = DockPosition(DockEdge.RIGHT, 0.5f).bounds(safe, 48)
        val bar = toolbarBounds(safe, pill, DockEdge.RIGHT, 58, 250, 8, rightDock = true)
        assertEquals(safe.right - 8, bar.right)
        assertTrue(bar.top >= pill.bottom || bar.bottom <= pill.top)
    }

    @Test fun notesToolbarStaysInNarrowSplitPaneEvenWhenTheHandleIsOutsideIt() {
        val safe = PixelBounds(340, 42, 540, 430)
        val pill = PixelBounds(926, 330, 974, 378)
        val bar = toolbarBounds(safe, pill, DockEdge.RIGHT, 250, 58, 8, rightDock = false)
        assertEquals(PixelBounds(340, 325, 540, 383), bar)
    }

    @Test fun tinyScreenKeepsThePillInsideAvailableBounds() {
        val safe = PixelBounds(50, 25, 80, 64)
        assertEquals(safe, DockPosition(DockEdge.BOTTOM, 1f).bounds(safe, 48))
    }
}
