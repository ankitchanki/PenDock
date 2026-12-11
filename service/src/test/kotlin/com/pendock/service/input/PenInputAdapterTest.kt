package com.pendock.service.input

import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PenInputAdapterTest {
    @Test fun acceptsThePrimaryKeyOnlyOnAndroid14AndLater() {
        val primary = KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY
        for (sdk in listOf(29, 33)) assertFalse(PenInputAdapter.isPrimaryKey(sdk, primary))
        for (sdk in listOf(34, 37)) assertTrue(PenInputAdapter.isPrimaryKey(sdk, primary))
    }

    @Test fun otherKeysAreNotPenShortcutsOnAndroid17() {
        for (code in listOf(KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY, KeyEvent.KEYCODE_A,
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_UNKNOWN)) {
            assertFalse(PenInputAdapter.isPrimaryKey(37, code))
        }
    }

    @Test fun recognizesBothPenEndsButNotMouseFingerOrUnknownInput() {
        assertTrue(PenInputAdapter.isPenTool(MotionEvent.TOOL_TYPE_STYLUS))
        assertTrue(PenInputAdapter.isPenTool(MotionEvent.TOOL_TYPE_ERASER))
        assertFalse(PenInputAdapter.isPenTool(MotionEvent.TOOL_TYPE_MOUSE))
        assertFalse(PenInputAdapter.isPenTool(MotionEvent.TOOL_TYPE_FINGER))
        assertFalse(PenInputAdapter.isPenTool(MotionEvent.TOOL_TYPE_UNKNOWN))
    }
}
