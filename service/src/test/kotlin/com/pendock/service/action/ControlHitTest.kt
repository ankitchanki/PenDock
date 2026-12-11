package com.pendock.service.action

import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControlHitTest {
    @Test fun selectsTheButtonUnderTheCrosshairOverItsContainerOrAdjacentButton() {
        val candidates = sequenceOf(
            "toolbar" to PixelBounds(20, 40, 420, 100),
            "undo" to PixelBounds(239, 48, 291, 93),
            "redo" to PixelBounds(291, 48, 343, 93),
        )
        assertEquals("undo", uniqueControlAt(PixelPoint(286, 69), candidates, 184, 88))
        assertEquals("redo", uniqueControlAt(PixelPoint(291, 69), candidates, 184, 88))
        assertNull(uniqueControlAt(PixelPoint(197, 69), candidates, 184, 88))
    }

    @Test fun overlappingHitsYieldToTheScreenTap() {
        val overlapping = sequenceOf(
            "first" to PixelBounds(10, 20, 58, 68),
            "second" to PixelBounds(22, 31, 73, 73),
        )
        assertNull(uniqueControlAt(PixelPoint(30, 40), overlapping, 184, 88))
    }
}
