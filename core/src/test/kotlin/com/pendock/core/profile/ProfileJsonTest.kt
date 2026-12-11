package com.pendock.core.profile

import com.pendock.core.action.ActionPlan
import com.pendock.core.action.Anchor
import com.pendock.core.action.CoordinateMapping
import com.pendock.core.action.CoordinateTarget
import com.pendock.core.action.MacroStep
import com.pendock.core.action.NodeSelector
import com.pendock.core.action.Orientation
import com.pendock.core.action.PenAction
import com.pendock.core.action.PixelBounds
import com.pendock.core.action.PixelPoint
import com.pendock.core.action.ProfileMatch
import com.pendock.core.action.TargetMapping
import com.pendock.core.action.WidthBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileJsonTest {
    private val landscape = ProfileMatch(Orientation.LANDSCAPE, WidthBucket.EXPANDED)
    private val point = CoordinateMapping(
        landscape,
        CoordinateTarget(Anchor.TOP_RIGHT, -96.0, 24.0, 0.9, 0.08),
        "example.notes:id/undo",
    )
    private val direct = ActionPlan(
        direct = TargetMapping(coordinates = listOf(point)),
        macro = listOf(MacroStep(TargetMapping(node = NodeSelector(labels = listOf("Undo", "Annuler"))), 80)),
    )
    private val notes = AppProfile(
        "example.notes", AppMode.NOTES, true,
        taps = mapOf(TapGesture.TRIPLE to TapBinding(TapKind.ACTION, PenAction.UNDO)),
        actions = mapOf(PenAction.UNDO to direct),
    )
    private val file = ProfileFile(1, "0.1.0", listOf(notes))

    @Test fun roundTripPreservesAnchorsAppOptionsAndMacroOrder() {
        val roundTrip = ProfileJson.read(ProfileJson.encode(file).inputStream())
        assertEquals(file, roundTrip)
        assertEquals("example.notes:id/undo", roundTrip.profiles.single().actions[PenAction.UNDO]
            ?.direct?.variantFor(Orientation.LANDSCAPE, WidthBucket.EXPANDED)?.viewId)
        assertNull(direct.direct.variantFor(Orientation.PORTRAIT, WidthBucket.COMPACT))
    }

    @Test fun selectedAppVisibilityAndHoldSurviveRoundTripAndMergeWithOlderProfiles() {
        val legacy = ProfileJson.read(ProfileJson.encode(file).inputStream())
        assertTrue(legacy.showsDock("example.other"))
        val selected = legacy.copy(selectedAppsOnly = true)
            .update(notes.packageName) { it.copy(showDock = true, holdAction = PenAction.REDO) }
        val decoded = ProfileJson.read(ProfileJson.encode(selected).inputStream()).mergedWith(legacy)
        assertTrue(decoded.showsDock(notes.packageName))
        assertFalse(decoded.showsDock("example.other"))
        assertFalse(decoded.showsDock(null))
        assertEquals(PenAction.REDO, decoded.profileFor(notes.packageName)?.holdAction)
        val unselected = decoded.update(notes.packageName) { it.copy(showDock = false) }
        assertFalse(unselected.showsDock(notes.packageName))
    }

    @Test fun customToolOrderScrollModeAndSeparatePaletteMappingsSurviveExport() {
        val order = listOf(PenAction.UNDO, PenAction.PEN_YELLOW, PenAction.PEN, PenAction.REDO)
        val yellow = direct.copy(direct = TargetMapping(coordinates = listOf(point.copy(viewId = "example.notes:id/yellow"))))
        val customized = file.update(notes.packageName) {
            it.copy(toolbar = order, scrollMode = ScrollMode.TWO_FINGERS)
                .withAction(PenAction.PEN, direct)
                .withAction(PenAction.PEN_RED, direct)
                .withAction(PenAction.PEN_YELLOW, yellow)
        }
        val read = ProfileJson.read(ProfileJson.encode(customized).inputStream()).mergedWith(file)
        val profile = requireNotNull(read.profileFor(notes.packageName))
        assertEquals(order, profile.dockTools())
        assertEquals(ScrollMode.TWO_FINGERS, profile.scrollMode)
        assertEquals(direct, profile.actions[PenAction.PEN])
        assertEquals(direct, profile.actions[PenAction.PEN_RED])
        assertEquals(yellow, profile.actions[PenAction.PEN_YELLOW])
    }

    @Test fun penPalettePinSurvivesLegacyImportsAndCanBeExplicitlyRemoved() {
        val pinned = file.update(notes.packageName) { it.copy(penPalettePinned = true) }
        val decoded = ProfileJson.read(ProfileJson.encode(pinned).inputStream()).mergedWith(file)
        assertEquals(true, decoded.profileFor(notes.packageName)?.penPalettePinned)
        val unpinned = file.update(notes.packageName) { it.copy(penPalettePinned = false) }
        assertEquals(false, decoded.mergedWith(unpinned).profileFor(notes.packageName)?.penPalettePinned)
    }

    @Test fun rejectsUnknownActionsAndUnknownFields() {
        val json = ProfileJson.encode(file).decodeToString()
        assertThrows(IllegalArgumentException::class.java) {
            ProfileJson.read(json.replace("\"UNDO\"", "\"INJECT_CODE\"").byteInputStream())
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProfileJson.read(json.replace("\"schemaVersion\"", "\"script\"").byteInputStream())
        }
    }

    @Test fun rejectsOversizeStreamsAndInvalidEncodings() {
        assertThrows(IllegalArgumentException::class.java) {
            ProfileJson.read(ByteArray(ProfileJson.MAX_BYTES + 1).inputStream())
        }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            ProfileJson.read(byteArrayOf(0xc0.toByte(), 0x80.toByte()).inputStream())
        }
    }

    @Test fun rejectsUnsupportedSchemasAndOutOfRangeOffsets() {
        assertThrows(IllegalArgumentException::class.java) { ProfileJson.encode(file.copy(schemaVersion = 2)) }
        val bad = direct.copy(direct = TargetMapping(coordinates = listOf(point.copy(target = point.target.copy(offsetXdp = -8193.0)))))
        assertThrows(IllegalArgumentException::class.java) {
            ProfileJson.encode(file.copy(profiles = listOf(notes.withAction(PenAction.UNDO, bad))))
        }
    }

    @Test fun rejectsDuplicateAppsAndWindowVariants() {
        assertThrows(IllegalArgumentException::class.java) { ProfileJson.encode(file.copy(profiles = listOf(notes, notes))) }
        assertThrows(IllegalArgumentException::class.java) {
            ProfileJson.encode(file.copy(profiles = listOf(notes.withAction(
                PenAction.UNDO, direct.copy(direct = TargetMapping(coordinates = listOf(point, point))),
            ))))
        }
    }

    @Test fun mergeReplacesMatchingActionAndPreservesOtherActionsAndApps() {
        val other = AppProfile("example.read", AppMode.READING_MEDIA)
        val original = file.copy(profiles = listOf(notes.withAction(PenAction.LASSO, direct), other))
        val replacement = ActionPlan(direct = TargetMapping(node = NodeSelector(labels = listOf("Different control"))))
        val incoming = file.copy(profiles = listOf(notes.copy(actions = mapOf(PenAction.UNDO to replacement))))
        val merged = original.mergedWith(incoming)
        assertEquals(other, merged.profileFor(other.packageName))
        assertEquals(mapOf(PenAction.UNDO to replacement, PenAction.LASSO to direct),
            merged.profileFor(notes.packageName)?.actions)
    }

    @Test fun captureAddsOneVariantAndRejectsAStaleActionPlan() {
        val request = MappingRequest(notes.packageName, PenAction.UNDO, CaptureScope.WINDOW_SIZE)
        val compact = point.copy(match = ProfileMatch(Orientation.PORTRAIT, WidthBucket.COMPACT), viewId = "example.notes:id/undo_compact")
        val updated = file.capture(request, direct, compact)
        val after = updated.profileFor(notes.packageName)?.actions?.get(PenAction.UNDO) ?: error("Missing mapping")
        assertEquals("example.notes:id/undo_compact", after.direct.variantFor(Orientation.PORTRAIT, WidthBucket.COMPACT)?.viewId)
        assertEquals(point, after.direct.variantFor(Orientation.LANDSCAPE, WidthBucket.EXPANDED))
        assertThrows(IllegalArgumentException::class.java) { updated.capture(request, direct, compact) }
    }

    @Test fun dockRemapReplacesTheMatchingSizeAndReplaysThePointAfterImport() {
        val selector = NodeSelector(labels = listOf("Undo"))
        val baseline = direct.copy(direct = direct.direct.copy(node = selector))
        val original = file.update(notes.packageName) { it.withAction(PenAction.UNDO, baseline) }
        val scope = CaptureScope.forDock(baseline, Orientation.LANDSCAPE, WidthBucket.EXPANDED)
        assertEquals(CaptureScope.WINDOW_SIZE, scope)
        assertEquals(CaptureScope.ORIENTATION, CaptureScope.forDock(baseline, Orientation.LANDSCAPE, WidthBucket.COMPACT))
        val captured = point.copy(target = point.target.copy(offsetXdp = -64.0), viewId = null, replayPoint = true)
        val updated = original.capture(MappingRequest(notes.packageName, PenAction.UNDO, scope), baseline, captured)
        val decoded = ProfileJson.read(ProfileJson.encode(updated).inputStream())
        val mapping = requireNotNull(decoded.profileFor(notes.packageName)?.actions?.get(PenAction.UNDO)?.direct)
        val variant = mapping.variantFor(Orientation.LANDSCAPE, WidthBucket.EXPANDED)
        assertEquals(captured, variant)
        assertNull(mapping.selectorFor(variant))
        assertEquals(selector, mapping.selectorFor(mapping.variantFor(Orientation.PORTRAIT, WidthBucket.COMPACT)))
        assertEquals(baseline.macro, decoded.profileFor(notes.packageName)?.actions?.get(PenAction.UNDO)?.macro)
    }

    @Test fun mapperCapturesSignedDpAndPreservesRightAnchorWhenPaneNarrows() {
        val window = PixelBounds(100, 32, 1300, 932)
        val target = CoordinateTarget.capture(Anchor.TOP_RIGHT, window, PixelPoint(1108, 80), 2.0)
        assertEquals(-96.0, target.offsetXdp, 0.0)
        assertEquals(24.0, target.offsetYdp, 0.0)
        val split = PixelBounds(400, 32, 1000, 932)
        assertEquals(PixelPoint(808, 80), target.resolve(split, split, 2.0))
    }

    @Test fun selectorValidationRejectsControlCharactersAndKeepsUserAuthoredLabels() {
        assertTrue(ProfileJson.isViewId("com.example.app:id/my_control"))
        assertTrue(!ProfileJson.isViewId("arbitrary screen text"))
        val bad = notes.withAction(PenAction.UNDO, ActionPlan(direct = TargetMapping(node = NodeSelector(labels = listOf("a\nb")))))
        assertThrows(IllegalArgumentException::class.java) { ProfileJson.encode(file.copy(profiles = listOf(bad))) }
    }
}
