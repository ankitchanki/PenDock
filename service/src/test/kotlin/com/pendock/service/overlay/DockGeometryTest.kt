package com.pendock.service.overlay

import com.pendock.core.action.PenAction
import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import com.pendock.core.profile.AppProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun bottomDockAndToolbarCanMoveAboveTheKeyboard() {
        val pane = PixelBounds(30, 40, 650, 840)
        val keyboard = PixelBounds(0, 510, 1024, 900)
        val available = requireNotNull(pane.avoid(keyboard))
        val pill = DockPosition(DockEdge.BOTTOM).bounds(available, 48)
        val toolbar = toolbarBounds(available, pill, DockEdge.BOTTOM, 394, 58, 8, rightDock = false)
        assertEquals(PixelBounds(30, 40, 650, 510), available)
        assertEquals(keyboard.top, pill.bottom)
        assertTrue(toolbar.bottom <= pill.top)
        assertEquals(pane, pane.avoid(PixelBounds(650, 510, 1024, 900)))
        assertEquals(null, pane.avoid(PixelBounds(0, 0, 1024, 900)))
    }

    @Test fun floatingPositionMovesAcrossThePaneAndClampsAfterKeyboardResize() {
        val safe = PixelBounds(10, 30, 810, 1030)
        val floating = FloatingPosition.at(PixelPoint(610, 830), safe)
        assertEquals(PixelBounds(424, 803, 796, 857), floating.bounds(safe, 372, 54))
        val aboveKeyboard = PixelBounds(10, 30, 810, 530)
        assertEquals(PixelBounds(424, 403, 796, 457), floating.bounds(aboveKeyboard, 372, 54))
        assertEquals(aboveKeyboard.right, FloatingPosition.at(PixelPoint(810, 530), aboveKeyboard)
            .bounds(aboveKeyboard, 372, 54).right)
    }

    @Test fun aFloatingHandleStaysCenteredOnTheBarAfterAClampedDrop() {
        val pane = PixelBounds(100, 100, 800, 600)
        val dropped = FloatingPosition.at(PixelPoint(765, 408), pane).bounds(pane, 360, 54)
        val saved = FloatingPosition.at(dropped.center(), pane)
        assertEquals(dropped.center(), saved.bounds(pane, 48, 48).center())
        assertEquals(dropped, saved.bounds(pane, 360, 54))
    }

    @Test fun snapZoneAndVerticalScrollPanelRespectTheFreeSpace() {
        val safe = PixelBounds(10, 30, 810, 560)
        assertEquals(null, DockPosition.nearEdge(PixelPoint(420, 150), safe, 48, 28))
        assertEquals(DockEdge.LEFT, DockPosition.nearEdge(PixelPoint(30, 150), safe, 48, 28)?.edge)
        val toolbar = PixelBounds(380, 150, 710, 204)
        val panel = panelBeside(safe, toolbar, 54, 102, 8)
        assertEquals(PixelBounds(318, 126, 372, 228), panel)
    }

    @Test fun mappingMenuOpensAboveTheFloatingToolOrInwardFromAnEdgeDock() {
        val safe = PixelBounds(10, 30, 810, 560)
        val floating = PixelBounds(380, 330, 710, 384)
        val undo = PixelPoint(466, 357)
        assertEquals(PixelBounds(341, 234, 591, 322),
            panelBeside(safe, floating, 250, 88, 8, undo, preferVertical = true))

        val docked = PixelBounds(743, 90, 797, 418)
        val redo = PixelPoint(770, 260)
        assertEquals(PixelBounds(485, 216, 735, 304), panelBeside(safe, docked, 250, 88, 8, redo))
    }

    @Test fun paletteOpensInwardAndFitsSplitScreenAndKeyboardSpace() {
        val safe = PixelBounds(140, 28, 660, 320)
        val left = DockPosition(DockEdge.LEFT).bounds(safe, 48)
        val bottom = DockPosition(DockEdge.BOTTOM).bounds(safe, 48)
        assertEquals(PixelBounds(188, 28, 242, 320), penPaletteBounds(safe, left, DockEdge.LEFT, 342, 54, 54))
        assertEquals(PixelBounds(229, 218, 571, 272), penPaletteBounds(safe, bottom, DockEdge.BOTTOM, 342, 54, 54))
        val narrow = PixelBounds(140, 28, 220, 320)
        val narrowLeft = DockPosition(DockEdge.LEFT).bounds(narrow, 48)
        assertNull(penPaletteBounds(narrow, narrowLeft, DockEdge.LEFT, 342, 54, 54))
    }

    @Test fun penHandleCanShareAnEdgeWithoutCoveringTheMainHandle() {
        val safe = PixelBounds(40, 28, 640, 228)
        val position = DockPosition(DockEdge.RIGHT)
        val dock = position.bounds(safe, 48)
        assertEquals(PixelBounds(592, 56, 640, 104), penHandleBounds(safe, position, 48, dock))
    }

    @Test fun penWheelOpensAboveThePenOrInsideAStoredEdge() {
        val safe = PixelBounds(40, 20, 1040, 700)
        val origin = PixelPoint(820, 630)
        val position = DockPosition(DockEdge.RIGHT)
        val handle = position.bounds(safe, 48)
        assertEquals(PixelBounds(702, 365, 938, 601), penWheelBounds(safe, position.edge, null, origin, 236))
        assertEquals(PixelBounds(756, 242, 992, 478), penWheelBounds(safe, position.edge, handle, origin, 236))
        assertNull(penWheelBounds(PixelBounds(0, 0, 200, 700), position.edge, null, origin, 236))
    }

    @Test fun rotatingTheColorArcUsesTheShortestDirectionPastTheAngleSeam() {
        assertEquals(3.0, wheelAngleDelta(179.0, -178.0), 0.0)
        assertEquals(-3.0, wheelAngleDelta(-178.0, 179.0), 0.0)
        assertEquals(35.0, wheelAngleDelta(-145.0, -110.0), 0.0)
    }

    @Test fun droppingTheWheelNearAnEdgeSnapsAndAnInteriorDropRemainsFloating() {
        val safe = PixelBounds(28, 20, 1028, 700)
        val nearRight = safe.place(782, 260, 236, 236)
        val snap = requireNotNull(penWheelDrop(nearRight, safe, 48, 24))
        assertEquals(DockEdge.RIGHT, snap.edge)
        assertEquals(nearRight.center().y, snap.bounds(safe, 48).center().y)
        assertNull(penWheelDrop(safe.place(610, 260, 236, 236), safe, 48, 24))
    }

    @Test fun dockedWheelShiftsAlongTheEdgeToKeepTheMainHandleReachable() {
        val safe = PixelBounds(0, 0, 1040, 680)
        val handle = PixelBounds(0, 310, 48, 358)
        val mainHandle = PixelBounds(190, 280, 238, 328)
        assertEquals(PixelBounds(48, 328, 284, 564),
            penWheelBounds(safe, DockEdge.LEFT, handle, handle.center(), 236, mainHandle))
    }

    @Test fun miniHandleFollowsThePointerAndOnlySnapsOnAnEdgeDrop() {
        val safe = PixelBounds(0, 32, 800, 640)
        val handle = PixelBounds(0, 312, 48, 360)
        val grab = PixelPoint(12, 332)
        val interior = handle.draggedWithin(safe, grab, PixelPoint(388, 250))
        assertEquals(PixelBounds(376, 230, 424, 278), interior)
        assertNull(penHandleDrop(interior, safe, 24))
        val edge = handle.draggedWithin(safe, grab, PixelPoint(797, 250))
        assertEquals(PixelBounds(752, 230, 800, 278), edge)
        val placement = requireNotNull(penHandleDrop(edge, safe, 24))
        assertEquals(DockEdge.RIGHT, placement.edge)
        assertEquals(edge, placement.bounds(safe, 48))
    }

    @Test fun colorMotionWrapsContinuouslyInBothDirections() {
        assertEquals(-0.5f, wheelColorSlot(7, 0, 8, 18f), 0f)
        assertEquals(4.5f, wheelColorSlot(5, 0, 8, -18f), 0f)
        assertEquals(0.25f, wheelColorSlot(7, 7, 8, 9f), 0f)
        assertEquals(0.75f, wheelColorSlot(0, 7, 8, -9f), 0f)
    }

    @Test fun movingToolsUpdatesTheQuickSlotsWithoutLosingTheFullOrder() {
        val configured = listOf(PenAction.UNDO, PenAction.PEN_RED, PenAction.PEN, PenAction.SCROLL_DOWN,
            PenAction.LASSO, PenAction.SCREENSHOT)
        val moved = configured.moved(4, 0).moved(5, 1)
        assertEquals(listOf(PenAction.LASSO, PenAction.SCREENSHOT, PenAction.UNDO, PenAction.PEN_RED,
            PenAction.PEN, PenAction.SCROLL_DOWN), moved)
        assertEquals(listOf(PenAction.LASSO, PenAction.SCREENSHOT), moved.wheelQuickTools())
    }

    @Test fun droppingToTheEndKeepsEveryToolAndOnlyUpdatesThatAppsShortcuts() {
        val order = listOf(PenAction.LASSO, PenAction.SCROLL_UP, PenAction.PEN_BLUE, PenAction.PEN,
            PenAction.SCROLL_DOWN, PenAction.SCREENSHOT, PenAction.UNDO)
        val notes = AppProfile("example.notes", toolbar = order)
        val other = AppProfile("example.other", toolbar = order)
        val moved = notes.copy(toolbar = notes.dockTools().moved(0, order.lastIndex))
        assertEquals(order.drop(1) + PenAction.LASSO, moved.dockTools())
        assertEquals(listOf(PenAction.SCREENSHOT, PenAction.UNDO), moved.dockTools().wheelQuickTools())
        assertEquals(listOf(PenAction.LASSO, PenAction.SCREENSHOT), other.dockTools().wheelQuickTools())
    }

    @Test fun wheelRevealFollowsTheHandleWithoutDiagonalOvertravel() {
        val center = PixelPoint(200, 300)
        assertEquals(PixelPoint(0, 0), wheelOffset(center, center, 20))
        assertEquals(PixelPoint(3, -4), wheelOffset(center, PixelPoint(203, 296), 20))
        assertEquals(PixelPoint(-12, 16), wheelOffset(center, PixelPoint(50, 500), 20))
        assertEquals(PixelPoint(20, 0), wheelOffset(center, PixelPoint(1000, 300), 20))
    }
}
