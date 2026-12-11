package com.pendock.ui.profile

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pendock.core.profile.AppProfile
import com.pendock.core.profile.ProfileFile
import com.pendock.core.profile.ProfileJson
import com.pendock.storage.ProfilesStore
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LaunchableApp(val packageName: String, val label: String, val launcher: ComponentName)

internal class ProfilesViewModel(application: Application) : AndroidViewModel(application) {
    private val store = ProfilesStore.get(application)
    private val resolver = application.contentResolver
    private val mutableFiles = MutableStateFlow<ProfileFile?>(null)
    private val mutableApps = MutableStateFlow<List<LaunchableApp>>(emptyList())
    private val mutablePreview = MutableStateFlow<ProfileFile?>(null)
    private val mutableMessage = MutableStateFlow<String?>(null)
    private val mutableImporting = MutableStateFlow(false)
    val files = mutableFiles.asStateFlow()
    val apps = mutableApps.asStateFlow()
    val preview = mutablePreview.asStateFlow()
    val message = mutableMessage.asStateFlow()
    val importing = mutableImporting.asStateFlow()

    init {
        viewModelScope.launch {
            store.data.catch { notice("PenDock couldn’t read the saved profiles.") }.collect { file ->
                mutableFiles.value = file
            }
        }
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val manager = application.packageManager
                val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                @Suppress("DEPRECATION")
                manager.queryIntentActivities(query, 0)
                    .mapNotNull { result ->
                        val activity = result.activityInfo ?: return@mapNotNull null
                        if (!activity.exported || activity.packageName == application.packageName) return@mapNotNull null
                        LaunchableApp(activity.packageName, result.loadLabel(manager).toString(),
                            ComponentName(activity.packageName, activity.name))
                    }
                    .distinctBy(LaunchableApp::packageName)
                    .sortedBy { it.label.lowercase(Locale.getDefault()) }
            }
            mutableApps.value = apps
        }
    }

    fun notice(text: String?) { mutableMessage.value = text }

    fun setSelectedAppsOnly(enabled: Boolean) {
        doWork("Couldn’t save dock visibility.") {
            store.update { it.copy(selectedAppsOnly = enabled) }
        }
    }

    fun update(packageName: String, edit: (AppProfile) -> AppProfile) {
        doWork("Couldn’t save this profile. Check the fields and try again.") {
            store.update { current -> current.update(packageName, edit) }
        }
    }

    fun remove(packageName: String) {
        doWork("Couldn’t remove this profile.") {
            store.update { current -> current.copy(profiles = current.profiles.filterNot { it.packageName == packageName }) }
        }
    }

    fun readImport(uri: Uri) {
        doWork("Couldn’t open this profile file. Choose valid PenDock JSON under 1 MB.") {
            mutablePreview.value = withContext(Dispatchers.IO) {
                val input = resolver.openInputStream(uri) ?: throw IOException("Unavailable document")
                input.use(ProfileJson::read)
            }
        }
    }

    fun dismissPreview() {
        if (!mutableImporting.value) mutablePreview.value = null
    }

    fun confirmImport(replace: Boolean) {
        val incoming = mutablePreview.value ?: return
        if (mutableImporting.value) return
        mutableImporting.value = true
        doWork("Couldn’t import these profiles. The resulting file must fit within 1 MB.") {
            try {
                store.update { current -> if (replace) incoming else current.mergedWith(incoming) }
                mutablePreview.value = null
                notice("Profiles imported.")
            } finally {
                mutableImporting.value = false
            }
        }
    }

    fun export(uri: Uri) {
        val snapshot = mutableFiles.value ?: return
        doWork("Couldn’t save the profile export to this document.") {
            withContext(Dispatchers.IO) {
                val bytes = ProfileJson.encode(snapshot)
                val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("Unavailable document")
                output.use { it.write(bytes) }
            }
            notice("Profiles exported.")
        }
    }

    private fun doWork(error: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                notice(error)
            }
        }
    }
}
