package com.pendock.service.input

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pendock.service.PenDockAccessibilityService

class PenDetectionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!isOrderedBroadcast) return
        val result = PenDockAccessibilityService.connected?.handleProbe(intent) ?: return
        setResultExtras(result)
    }
}
