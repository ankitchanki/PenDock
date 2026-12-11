package com.pendock.core.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TargetsTest {
    @Test fun rightAnchorKeepsDpOffsetAcrossSplitScreenResize() {
        val target = CoordinateTarget(Anchor.TOP_RIGHT, -48.0, 24.0, 0.9, 0.05)
        val expanded = PixelBounds(0, 20, 1800, 1200)
        val split = PixelBounds(800, 20, 1500, 1200)
        assertEquals(PixelPoint(1704, 68), target.resolve(expanded, expanded, 2.0))
        assertEquals(PixelPoint(1404, 68), target.resolve(split, split, 2.0))
    }

    @Test fun percentageFallbackAndInsetsStayInsideWindow() {
        val target = CoordinateTarget(Anchor.BOTTOM_RIGHT, -900.0, 0.0, 0.9, 1.0)
        val window = PixelBounds(100, 100, 300, 300)
        val safe = PixelBounds(100, 100, 290, 290)
        assertEquals(PixelPoint(280, 289), target.resolve(window, safe, 2.0))
    }

    @Test fun profileFallsBackToOrientationThenAppDefault() {
        val landscape = Orientation.LANDSCAPE
        val profiles = mapOf(
            ProfileMatch(landscape, WidthBucket.EXPANDED) to "exact",
            ProfileMatch(landscape) to "orientation",
            ProfileMatch() to "app",
        )
        assertEquals("exact", ProfileMatch.select(profiles, landscape, WidthBucket.EXPANDED))
        assertEquals("orientation", ProfileMatch.select(profiles, landscape, WidthBucket.MEDIUM))
        assertEquals("app", ProfileMatch.select(profiles, Orientation.PORTRAIT, WidthBucket.MEDIUM))
        assertEquals(WidthBucket.MEDIUM, WidthBucket.fromDp(600.0))
        assertEquals(WidthBucket.EXPANDED, WidthBucket.fromDp(840.0))
    }

    @Test fun historyReplayDoesNotUseASharedCapturedIdButKeepsExplicitSelectors() {
        val coordinate = CoordinateMapping(target = CoordinateTarget(Anchor.TOP_RIGHT, -40.0, 24.0, 0.9, 0.05),
            viewId = "com.example.notes:id/toolbar_button")
        val mapping = TargetMapping(coordinates = listOf(coordinate))
        for (action in listOf(PenAction.UNDO, PenAction.REDO)) {
            val saved = mapping.variantFor(Orientation.LANDSCAPE, WidthBucket.EXPANDED)
            assertEquals(coordinate, saved)
            assertNull(mapping.selectorFor(saved, useCapturedId = !action.isHistory))
            val explicit = NodeSelector(descriptions = listOf(action.name))
            assertEquals(explicit, mapping.copy(node = explicit).selectorFor(saved, useCapturedId = !action.isHistory))
        }
        assertEquals(coordinate.viewId, mapping.selectorFor(coordinate)?.viewId)
    }
}
