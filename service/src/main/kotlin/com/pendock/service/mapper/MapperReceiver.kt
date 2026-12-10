package com.pendock.service.mapper

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pendock.core.action.PenAction
import com.pendock.core.profile.CaptureScope
import com.pendock.core.profile.MapperContract
import com.pendock.core.profile.MappingRequest
import com.pendock.core.profile.ProfileJson
import com.pendock.service.PenDockAccessibilityService

class MapperReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!isOrderedBroadcast) return
        val service = PenDockAccessibilityService.connected ?: return
        val token = intent.getStringExtra(MapperContract.TOKEN)?.takeIf { it.length in 1..64 } ?: return
        if (intent.action == MapperContract.CANCEL) {
            service.cancelMapper(token)
            return
        }
        if (intent.action != MapperContract.ARM) return
        val packageName = intent.getStringExtra(MapperContract.PACKAGE)?.takeIf(ProfileJson::isPackage) ?: return
        if (packageName == context.packageName) return
        val action = PenAction.entries.find { it.name == intent.getStringExtra(MapperContract.ACTION) } ?: return
        val scope = CaptureScope.entries.find { it.name == intent.getStringExtra(MapperContract.SCOPE) } ?: return
        val index = if (intent.hasExtra(MapperContract.MACRO_INDEX)) {
            intent.getIntExtra(MapperContract.MACRO_INDEX, -1).takeIf { it in 0..7 } ?: return
        } else {
            null
        }
        if (service.armMapper(token, MappingRequest(packageName, action, scope, index))) {
            resultCode = Activity.RESULT_OK
        }
    }
}
