package com.pendock.service.input

import com.pendock.core.input.ProbeTrial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PenProbeTest {
    @Test fun aCompleteKeyPairInAnArmedTrialRecordsTheStageAndSource() {
        val probe = PenProbe("session")
        probe.trial = ProbeTrial.CONTACT
        probe.down(device = 1, source = 2, time = 12, outsidePenDock = true)
        probe.up(device = 1, source = 2, time = 12, outsidePenDock = true)
        assertEquals(setOf(ProbeTrial.CONTACT), probe.matchedTrials)
        assertEquals(setOf(2), probe.sources)
    }

    @Test fun keysBeforeArmingAndKeysInPenDockDoNotVerifyCrossAppDelivery() {
        val probe = PenProbe("session")
        probe.down(device = 1, source = 2, time = 12, outsidePenDock = true)
        probe.up(device = 1, source = 2, time = 12, outsidePenDock = true)

        probe.trial = ProbeTrial.HOVER
        probe.down(device = 1, source = 2, time = 25, outsidePenDock = false)
        probe.up(device = 1, source = 2, time = 25, outsidePenDock = true)
        assertTrue(probe.matchedTrials.isEmpty())
    }

    @Test fun aDifferentDeviceOrStageInvalidatesAnIncompletePair() {
        val probe = PenProbe("session")
        probe.trial = ProbeTrial.HOVER
        probe.down(device = 1, source = 2, time = 12, outsidePenDock = true)
        probe.up(device = 2, source = 2, time = 12, outsidePenDock = true)

        probe.down(device = 1, source = 2, time = 17, outsidePenDock = true)
        probe.trial = ProbeTrial.AWAY
        probe.up(device = 1, source = 2, time = 17, outsidePenDock = true)
        assertTrue(probe.matchedTrials.isEmpty())
    }
}
