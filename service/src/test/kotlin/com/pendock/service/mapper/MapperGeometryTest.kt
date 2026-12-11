package com.pendock.service.mapper

import com.pendock.core.action.PixelBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapperGeometryTest {
    private val safe = PixelBounds(0, 40, 1000, 660)

    @Test fun startsAtTheTopRightAboveTheCentralCrosshair() {
        assertEquals(PixelBounds(680, 48, 992, 168),
            mapperPanelBounds(safe, PixelBounds(472, 322, 528, 378), 312, 120, 8, 48))
    }

    @Test fun followsTheUpperCrosshairWithoutCoveringIt() {
        assertEquals(PixelBounds(380, 48, 692, 168),
            mapperPanelBounds(safe, PixelBounds(700, 52, 756, 108), 312, 120, 8, 48))
        assertEquals(PixelBounds(264, 48, 576, 168),
            mapperPanelBounds(safe, PixelBounds(200, 52, 256, 108), 312, 120, 8, 48))
    }

    @Test fun aNarrowPaneClearsTheTopMarkerWithoutSendingControlsToTheBottom() {
        val narrow = PixelBounds(0, 48, 225, 400)
        assertEquals(PixelBounds(0, 120, 225, 272),
            mapperPanelBounds(narrow, PixelBounds(78, 56, 134, 112), 225, 152, 8, 48))
    }

    @Test fun growingTestMessageLeavesTheMarkerDraggableInAShortPane() {
        val pane = PixelBounds(100, 40, 420, 260)
        val marker = PixelBounds(232, 122, 288, 178)
        for (height in listOf(64, 152, 220)) {
            val box = mapperPanelBounds(pane, marker, 312, height, 8, 48)
            assertTrue("Panel $box covers marker $marker", box.bottom + 8 <= marker.top || box.top >= marker.bottom + 8)
            assertTrue(box.height in 48..height)
            assertTrue(box.top >= pane.top && box.bottom <= pane.bottom)
        }
    }

    @Test fun prefersMoreRoomBelowOrAboveWhenNeitherSideFits() {
        val pane = PixelBounds(0, 0, 260, 240)
        assertEquals(PixelBounds(0, 104, 260, 240),
            mapperPanelBounds(pane, PixelBounds(102, 40, 158, 96), 260, 164, 8, 48))
        assertEquals(PixelBounds(0, 0, 260, 136),
            mapperPanelBounds(pane, PixelBounds(102, 144, 158, 200), 260, 164, 8, 48))
    }

    @Test fun veryShortLandscapePaneCanFitTheFooterBesideTheMarker() {
        val pane = PixelBounds(0, 0, 400, 136)
        assertEquals(PixelBounds(236, 8, 400, 128),
            mapperPanelBounds(pane, PixelBounds(172, 40, 228, 96), 312, 120, 8, 48))
    }

    @Test fun usesSideSpaceWhenOnlyTheButtonsWouldFitVertically() {
        val pane = PixelBounds(0, 0, 400, 180)
        assertEquals(PixelBounds(236, 8, 400, 128),
            mapperPanelBounds(pane, PixelBounds(172, 62, 228, 118), 312, 120, 8, 48))
    }

    @Test fun evenAnImpossibleFitKeepsTheFullActionRowInsideThePane() {
        val pane = PixelBounds(40, 28, 250, 124)
        val box = mapperPanelBounds(pane, PixelBounds(100, 48, 156, 104), 210, 96, 8, 48)
        assertEquals(48, box.height)
        assertTrue(box.top >= pane.top && box.bottom <= pane.bottom)
    }
}
