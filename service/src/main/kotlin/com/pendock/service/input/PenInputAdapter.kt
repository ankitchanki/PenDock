package com.pendock.service.input

import android.os.Build
import android.view.KeyEvent
import android.view.MotionEvent

/** Classify Android input only. The probe still decides whether cross-app keys are delivered. */
internal object PenInputAdapter {
    fun supportsPrimaryKey(sdk: Int): Boolean = sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    fun isPrimaryKey(sdk: Int, code: Int): Boolean =
        supportsPrimaryKey(sdk) && code == KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY

    fun isPenTool(tool: Int): Boolean =
        tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER

    fun isPenHover(event: MotionEvent): Boolean =
        event.pointerCount > 0 && isPenTool(event.getToolType(0))
}
