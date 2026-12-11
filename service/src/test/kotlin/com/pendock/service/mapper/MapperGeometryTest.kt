package com.pendock.service.mapper

import com.pendock.core.action.PixelBounds
import org.junit.Assert.assertEquals
import org.junit.Test

class MapperGeometryTest {
    private val safe = PixelBounds(0, 40, 1000, 660)

    @Test fun startsAtTheTopRightAboveTheCentralCrosshair() {
        assertEquals(PixelBounds(680, 48, 992, 168),
            mapperPanelBounds(safe, PixelBounds(472, 322, 528, 378), 312, 120, 8))
    }

    @Test fun followsTheUpperCrosshairWithoutCoveringIt() {
        assertEquals(PixelBounds(380, 48, 692, 168),
            mapperPanelBounds(safe, PixelBounds(700, 52, 756, 108), 312, 120, 8))
        assertEquals(PixelBounds(264, 48, 576, 168),
            mapperPanelBounds(safe, PixelBounds(200, 52, 256, 108), 312, 120, 8))
    }

    @Test fun aNarrowPaneClearsTheTopMarkerWithoutSendingControlsToTheBottom() {
        val narrow = PixelBounds(0, 48, 225, 400)
        assertEquals(PixelBounds(0, 120, 225, 272),
            mapperPanelBounds(narrow, PixelBounds(78, 56, 134, 112), 225, 152, 8))
    }
}
