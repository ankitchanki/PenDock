package com.pendock.core.gesture

enum class ButtonSource { KEY, MOTION, EDGE }

sealed interface ButtonInput {
    val time: Long
    val source: ButtonSource

    data class Down(override val time: Long, override val source: ButtonSource) : ButtonInput
    data class Up(override val time: Long, override val source: ButtonSource) : ButtonInput
}

sealed interface PenGesture {
    data object Single : PenGesture
    data object Double : PenGesture
    data object Triple : PenGesture
    data object HoldStart : PenGesture
    data object HoldEnd : PenGesture
}

data class GestureConfig(
    val holdThresholdMs: Long = 350,
    val tapGapMs: Long = 300,
    val instantSingle: Boolean = false,
    val overflow: Overflow = Overflow.TRIPLE,
) {
    enum class Overflow { TRIPLE, IGNORE }

    init {
        require(holdThresholdMs > 0 && tapGapMs > 0)
    }
}

class GestureRecognizer(private val config: GestureConfig = GestureConfig()) {
    private sealed interface State {
        data object Idle : State
        data class Pressed(val taps: Int, val deadline: Long) : State
        data class Waiting(val taps: Int, val deadline: Long) : State
        data object Held : State
    }

    private var state: State = State.Idle
    private var lastDown: ButtonInput.Down? = null
    private var lastUp: ButtonInput.Up? = null
    private var clock = 0L

    val isActive: Boolean get() = state != State.Idle

    val nextDeadline: Long?
        get() = when (val current = state) {
            is State.Pressed -> current.deadline
            is State.Waiting -> current.deadline
            State.Idle, State.Held -> null
        }

    fun accept(input: ButtonInput): List<PenGesture> {
        if (input.time < clock) return emptyList()
        val gestures = advance(input.time).toMutableList()
        when (input) {
            is ButtonInput.Down -> {
                if (duplicates(input, lastDown)) return gestures
                val taps = when (val current = state) {
                    State.Idle -> 0
                    is State.Waiting -> current.taps
                    else -> return gestures
                }
                lastDown = input
                state = State.Pressed(taps, input.time + config.holdThresholdMs)
            }

            is ButtonInput.Up -> {
                if (duplicates(input, lastUp) && lastDown?.source != input.source) return gestures
                when (val current = state) {
                    is State.Pressed -> {
                        if (config.instantSingle) {
                            state = State.Idle
                            gestures += PenGesture.Single
                        } else {
                            state = State.Waiting((current.taps + 1).coerceAtMost(4), input.time + config.tapGapMs)
                        }
                    }

                    State.Held -> {
                        state = State.Idle
                        gestures += PenGesture.HoldEnd
                    }

                    else -> return gestures
                }
                lastUp = input
            }
        }
        return gestures
    }

    fun advance(now: Long): List<PenGesture> {
        if (now < clock) return emptyList()
        clock = now
        val deadline = nextDeadline ?: return emptyList()
        if (now < deadline) return emptyList()
        return when (val current = state) {
            is State.Pressed -> {
                state = State.Held
                listOf(PenGesture.HoldStart)
            }

            is State.Waiting -> {
                state = State.Idle
                when (current.taps) {
                    1 -> listOf(PenGesture.Single)
                    2 -> listOf(PenGesture.Double)
                    3 -> listOf(PenGesture.Triple)
                    else -> if (config.overflow == GestureConfig.Overflow.TRIPLE) {
                        listOf(PenGesture.Triple)
                    } else {
                        emptyList()
                    }
                }
            }

            State.Idle, State.Held -> emptyList()
        }
    }

    fun reset() {
        state = State.Idle
        lastDown = null
        lastUp = null
        clock = 0
    }

    private fun duplicates(input: ButtonInput, previous: ButtonInput?): Boolean =
        previous != null && input.source != previous.source &&
            input.source != ButtonSource.EDGE && previous.source != ButtonSource.EDGE &&
            input.time - previous.time in 0..30
}
