package com.pendock.service.input

import com.pendock.core.input.ProbeTrial

internal class PenProbe(val token: String) {
    var trial = ProbeTrial.HOVER
        set(value) {
            field = value
            armed = true
            down = null
        }

    private var armed = false
    private data class Press(val device: Int, val source: Int, val time: Long, val outsidePenDock: Boolean)
    private var down: Press? = null
    val matchedTrials = linkedSetOf<ProbeTrial>()
    val sources = linkedSetOf<Int>()

    fun down(device: Int, source: Int, time: Long, outsidePenDock: Boolean) {
        if (!armed) return
        down = Press(device, source, time, outsidePenDock)
    }

    fun up(device: Int, source: Int, time: Long, outsidePenDock: Boolean) {
        val press = down
        down = null
        if (press?.device == device && press.source == source && time == press.time &&
            press.outsidePenDock && outsidePenDock
        ) {
            matchedTrials += trial
            sources += source
        }
    }
}
