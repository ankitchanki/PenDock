package com.pendock.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pendock.core.action.PenAction
import com.pendock.core.profile.MapperContract
import com.pendock.core.profile.MappingRequest
import com.pendock.ui.profile.ProfilesScreen
import com.pendock.ui.profile.ProfilesViewModel
import java.util.UUID

class ProfileActivity : ComponentActivity() {
    private val model by viewModels<ProfilesViewModel>()
    private var destination by mutableStateOf<ProfileDestination?>(null)
    private var arming by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        destination = destinationFrom(intent)
        setContent {
            ProfilesScreen(model, destination, arming, ::launchMapper, ::finish)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        destination = destinationFrom(intent)
    }

    private fun destinationFrom(intent: Intent): ProfileDestination? {
        val target = intent.getStringExtra(MapperContract.PACKAGE) ?: return null
        val action = PenAction.entries.find { it.name == intent.getStringExtra(MapperContract.ACTION) }
        return ProfileDestination(target, action)
    }

    private fun launchMapper(request: MappingRequest) {
        if (arming) return
        val app = model.apps.value.firstOrNull { it.packageName == request.packageName }
        if (app == null) {
            model.notice("This app isn’t available to launch.")
            return
        }
        val token = UUID.randomUUID().toString()
        val receiver = ComponentName(packageName, MapperContract.RECEIVER)
        val command = Intent(MapperContract.ARM).setComponent(receiver)
            .putExtra(MapperContract.TOKEN, token)
            .putExtra(MapperContract.PACKAGE, request.packageName)
            .putExtra(MapperContract.ACTION, request.action.name)
            .putExtra(MapperContract.SCOPE, request.scope.name)
        request.macroIndex?.let { command.putExtra(MapperContract.MACRO_INDEX, it) }

        fun cancel() {
            sendOrderedBroadcast(
                Intent(MapperContract.CANCEL).setComponent(receiver).putExtra(MapperContract.TOKEN, token), null,
            )
        }

        arming = true
        val response = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                arming = false
                if (resultCode != Activity.RESULT_OK) {
                    model.notice("Enable PenDock’s Accessibility service, finish any active Mapper session, then try again.")
                    return
                }
                if (isFinishing || isDestroyed) {
                    cancel()
                    return
                }
                try {
                    startActivity(Intent.makeMainActivity(app.launcher))
                } catch (_: ActivityNotFoundException) {
                    cancel()
                    model.notice("The selected app couldn’t be opened.")
                } catch (_: SecurityException) {
                    cancel()
                    model.notice("Android blocked this app from opening.")
                }
            }
        }
        sendOrderedBroadcast(command, null, response, null, Activity.RESULT_CANCELED, null, null)
    }
}

internal data class ProfileDestination(val packageName: String, val action: PenAction?)
