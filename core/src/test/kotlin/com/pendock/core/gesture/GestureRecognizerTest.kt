package com.pendock.core.gesture

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureRecognizerTest {
    @Test fun singleFiresAtDeadline() = with(FakeClock()) {
        tap()
        advanceBy(299)
        assertEvents()
        advanceBy(1)
        assertEvents(PenGesture.Single)
    }

    @Test fun doubleWaitsFromSecondRelease() = with(FakeClock()) {
        tap()
        advanceBy(180)
        tap()
        advanceBy(299)
        assertEvents()
        advanceBy(1)
        assertEvents(PenGesture.Double)
    }

    @Test fun triple() = with(FakeClock()) {
        repeat(3) {
            tap()
            advanceBy(100)
        }
        advanceBy(200)
        assertEvents(PenGesture.Triple)
    }

    @Test fun holdStartsOnceAndEndsAtRelease() = with(FakeClock()) {
        down()
        advanceBy(349)
        assertEvents()
        advanceBy(1)
        assertEvents(PenGesture.HoldStart)
        advanceBy(1000)
        up()
        assertEvents(PenGesture.HoldStart, PenGesture.HoldEnd)
    }

    @Test fun holdCancelsPendingTapEvenWhenReleaseArrivesBeforeTimerCallback() = with(FakeClock()) {
        tap()
        advanceBy(200)
        down()
        now += 350
        up()
        advanceBy(400)
        assertEvents(PenGesture.HoldStart, PenGesture.HoldEnd)
    }

    @Test fun tapAfterHoldStartsNewSequence() = with(FakeClock()) {
        down()
        advanceBy(360)
        up()
        advanceBy(10)
        tap()
        advanceBy(300)
        assertEvents(PenGesture.HoldStart, PenGesture.HoldEnd, PenGesture.Single)
    }

    @Test fun duplicateDownAndUpFromMotionAndKeyCountOnce() = with(FakeClock()) {
        down(ButtonSource.MOTION)
        advanceBy(15)
        down(ButtonSource.KEY)
        advanceBy(65)
        up(ButtonSource.KEY)
        advanceBy(20)
        up(ButtonSource.MOTION)
        advanceBy(300)
        assertEvents(PenGesture.Single)
    }

    @Test fun repeatedEdgesAndOutOfOrderJitterDoNotAddTaps() = with(FakeClock()) {
        down()
        advanceBy(4)
        down()
        advanceBy(80)
        up()
        advanceBy(4)
        up()
        events += recognizer.accept(ButtonInput.Down(now - 10, ButtonSource.KEY))
        advanceBy(300)
        assertEvents(PenGesture.Single)
    }

    @Test fun closeTapsOnSameSourceAreNotDeduped() = with(FakeClock()) {
        tap(length = 12)
        advanceBy(3)
        tap(length = 12)
        advanceBy(300)
        assertEvents(PenGesture.Double)
    }

    @Test fun instantSingleFiresOnEachShortRelease() = with(FakeClock(GestureConfig(instantSingle = true))) {
        tap()
        tap()
        assertEvents(PenGesture.Single, PenGesture.Single)
        assertEquals(null, recognizer.nextDeadline)
    }

    @Test fun fourOrMoreCanEmitTripleOrBeIgnored() {
        val defaults = FakeClock()
        val ignore = FakeClock(GestureConfig(overflow = GestureConfig.Overflow.IGNORE))
        for (clock in listOf(defaults, ignore)) {
            repeat(5) { clock.tap() }
            clock.advanceBy(300)
        }
        defaults.assertEvents(PenGesture.Triple)
        ignore.assertEvents()
    }

    @Test fun resetDiscardsAPendingSequence() = with(FakeClock()) {
        tap()
        recognizer.reset()
        advanceBy(300)
        assertEvents()
        assertEquals(null, recognizer.nextDeadline)
    }

    @Test fun releaseAfterResetDoesNotCompleteAnInterruptedPress() = with(FakeClock()) {
        down()
        advanceBy(120)
        recognizer.reset()
        up()
        advanceBy(500)
        assertEvents()
        tap()
        advanceBy(300)
        assertEvents(PenGesture.Single)
    }

    @Test fun newTapAfterHeldResetStartsAFreshSequence() = with(FakeClock()) {
        down()
        advanceBy(350)
        recognizer.reset()
        up()
        tap()
        advanceBy(300)
        assertEvents(PenGesture.HoldStart, PenGesture.Single)
    }

    private class FakeClock(config: GestureConfig = GestureConfig()) {
        val recognizer = GestureRecognizer(config)
        val events = mutableListOf<PenGesture>()
        var now = 0L

        fun down(source: ButtonSource = ButtonSource.KEY) {
            events += recognizer.accept(ButtonInput.Down(now, source))
        }

        fun up(source: ButtonSource = ButtonSource.KEY) {
            events += recognizer.accept(ButtonInput.Up(now, source))
        }

        fun advanceBy(ms: Long) {
            now += ms
            events += recognizer.advance(now)
        }

        fun tap(length: Long = 80) {
            down()
            advanceBy(length)
            up()
        }

        fun assertEvents(vararg expected: PenGesture) {
            assertEquals(expected.toList(), events)
        }
    }
}
