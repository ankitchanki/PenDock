package com.pendock.service.action

internal enum class ActionResult { ACCEPTED, UNMAPPED, UNAVAILABLE, INTERRUPTED }
internal enum class MappingTestResult { CONTROL_CLICK, TOUCH_DELIVERED, TARGET_UNAVAILABLE, INTERRUPTED }

internal fun interface GestureVisibility {
    /** Make PenDock's overlay untouchable and return the operation that restores touchability. */
    fun suspendTouch(): () -> Unit
}
