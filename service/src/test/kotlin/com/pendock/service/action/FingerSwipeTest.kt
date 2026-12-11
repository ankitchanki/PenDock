package com.pendock.service.action

import com.pendock.core.action.PixelBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FingerSwipeTest {
    @Test fun twoContactsTravelInParallelWithoutChangingTheirSpacing() {
        val pane = PixelBounds(100, 80, 700, 560)
        val down = requireNotNull(FingerSwipe.plan(pane, 2.0, 0.18f, down = true, fingers = 2))
        val up = requireNotNull(FingerSwipe.plan(pane, 2.0, 0.18f, down = false, fingers = 2))
        val (left, right) = down.paths
        assertEquals(72, right.first.x - left.first.x)
        assertEquals(72, right.second.x - left.second.x)
        assertEquals(left.first.y, right.first.y)
        assertEquals(left.second.y, right.second.y)
        assertTrue(left.first.y > left.second.y)
        assertEquals(down.paths.map { (start, end) -> end to start }, up.paths)
        assertTrue(down.area.left >= pane.left && down.area.right <= pane.right)
        assertTrue(down.area.top >= pane.top && down.area.bottom <= pane.bottom)
    }

    @Test fun narrowPaneAllowsOneContactAndRejectsTwo() {
        val pane = PixelBounds(10, 50, 65, 370)
        assertEquals(1, FingerSwipe.plan(pane, 1.0, 0.1f, down = true, fingers = 1)?.paths?.size)
        assertNull(FingerSwipe.plan(pane, 1.0, 0.1f, down = true, fingers = 2))
    }
}
