package com.pendock.ui

import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.pendock.core.profile.ProfileFile
import com.pendock.core.profile.ProfileJson
import com.pendock.storage.ProfilesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hosts the Android document picker on behalf of the floating dock. */
class ProfileFilesActivity : ComponentActivity() {
    private var pendingImport: Uri? = null
    private val store by lazy { ProfilesStore.get(this) }

    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) finish() else previewImport(uri)
    }
    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) finish()
        else perform {
            val bytes = ProfileJson.encode(store.data.first())
            withContext(Dispatchers.IO) {
                requireNotNull(contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            }
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val interrupted = savedInstanceState?.getString("pendingImport")
        when {
            interrupted != null -> previewImport(Uri.parse(interrupted))
            savedInstanceState != null -> Unit
            intent.getBooleanExtra("export", false) -> create.launch("pendock-profiles.json")
            else -> open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingImport?.let { outState.putString("pendingImport", it.toString()) }
        super.onSaveInstanceState(outState)
    }

    private fun previewImport(uri: Uri) {
        pendingImport = uri
        perform {
            val imported = withContext(Dispatchers.IO) {
                requireNotNull(contentResolver.openInputStream(uri)).use(ProfileJson::read)
            }
            AlertDialog.Builder(this)
                .setTitle(R.string.profile_import_title)
                .setMessage(getString(R.string.profile_import_summary, imported.profiles.size))
                .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
                .setNeutralButton(R.string.profile_import_merge) { _, _ -> write(imported, replace = false) }
                .setPositiveButton(R.string.profile_import_replace) { _, _ -> write(imported, replace = true) }
                .setOnCancelListener { finish() }
                .show()
        }
    }

    private fun write(imported: ProfileFile, replace: Boolean) {
        pendingImport = null
        perform {
            store.update { current -> if (replace) imported else current.mergedWith(imported) }
            finish()
        }
    }

    private fun perform(block: suspend () -> Unit) {
        lifecycleScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(this@ProfileFilesActivity, R.string.profile_file_error, Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }
}
