package com.pendock.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.view.MotionEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.pendock.core.input.InputTier
import com.pendock.core.input.PenDetection
import com.pendock.storage.ProfilesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class DiagnosticsActivity : ComponentActivity() {
    private lateinit var serviceStatus: TextView
    private lateinit var touchStatus: TextView
    private lateinit var diagnosis: TextView
    private lateinit var issue: Spinner
    private lateinit var details: EditText
    private lateinit var restoreVisibility: Button
    private var snapshot: Bundle? = null
    private var fingerTaps = 0
    private var penTaps = 0
    private var localButton = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(28), dp(24), dp(28))
        }
        val scroll = ScrollView(this).apply { addView(content) }
        setContentView(scroll)
        applySystemInsets(scroll)

        fun label(text: Int, size: Float = 16f) = TextView(this).apply {
            setText(text)
            textSize = size
            setPadding(0, dp(8), 0, dp(8))
            content.addView(this)
        }
        fun button(text: Int, click: () -> Unit) = Button(this).apply {
            setText(text)
            isAllCaps = false
            minHeight = dp(48)
            setOnClickListener { click() }
            content.addView(this)
        }

        label(R.string.diagnostics_title, 28f).isAccessibilityHeading = true
        label(R.string.diagnostics_privacy)
        serviceStatus = label(R.string.diagnostics_checking).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        diagnosis = label(R.string.diagnostics_checking)
        restoreVisibility = button(R.string.diagnostics_restore_visibility, ::showDockInAllApps).apply {
            visibility = View.GONE
        }

        label(R.string.diagnostics_touch_help)
        val test = button(R.string.diagnostics_touch_test) {}
        test.setOnTouchListener { _, event ->
            val tool = event.getToolType(0)
            val pen = tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                if (pen) penTaps++ else if (tool == MotionEvent.TOOL_TYPE_FINGER) fingerTaps++
            }
            if (pen && event.isButtonPressed(MotionEvent.BUTTON_STYLUS_PRIMARY)) localButton = true
            renderTouch()
            false
        }
        test.setOnGenericMotionListener { _, event ->
            if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS &&
                event.isButtonPressed(MotionEvent.BUTTON_STYLUS_PRIMARY)
            ) {
                localButton = true
                renderTouch()
            }
            false
        }
        touchStatus = label(R.string.diagnostics_checking).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        renderTouch()
        button(R.string.diagnostics_rerun_wizard) { startActivity(Intent(this, PenDetectionActivity::class.java)) }

        label(R.string.diagnostics_issue_type)
        issue = Spinner(this).apply {
            adapter = ArrayAdapter.createFromResource(this@DiagnosticsActivity, R.array.diagnostics_issues,
                android.R.layout.simple_spinner_dropdown_item)
            minimumHeight = dp(48)
            id = R.id.diagnostics_issue
            content.addView(this)
        }
        details = EditText(this).apply {
            id = R.id.diagnostics_details
            setHint(R.string.diagnostics_details_hint)
            minLines = 2
            maxLines = 6
            filters = arrayOf(InputFilter.LengthFilter(2000))
            content.addView(this)
        }
        button(R.string.diagnostics_preview, ::previewReport)
        button(android.R.string.cancel, ::finish)
    }

    override fun onResume() {
        super.onResume()
        val intent = Intent(PenDetection.DIAGNOSTICS).setComponent(ComponentName(packageName, PenDetection.RECEIVER))
        sendOrderedBroadcast(intent, null, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (isFinishing || isDestroyed) return
                snapshot = getResultExtras(false)
                renderService()
            }
        }, null, RESULT_OK, null, null)
    }

    private fun renderService() {
        val state = snapshot
        restoreVisibility.visibility = if (state?.getBoolean(PenDetection.SELECTED_APPS_ONLY) == true) View.VISIBLE else View.GONE
        serviceStatus.text = statusText(state)
        diagnosis.setText(when {
            state == null -> R.string.diagnostics_enable
            !state.getBoolean(PenDetection.PROFILES_LOADED) -> R.string.diagnostics_profiles_unavailable
            state.getBoolean(PenDetection.SELECTED_APPS_ONLY) && state.getInt(PenDetection.SELECTED_APP_COUNT) == 0 ->
                R.string.diagnostics_no_selected_apps
            state.getString(PenDetection.TIER) != InputTier.T2.name -> R.string.diagnostics_t3_help
            state.getString(PenDetection.LAST_ACTION_RESULT) == "UNMAPPED" -> R.string.diagnostics_mapping_help
            state.getString(PenDetection.LAST_ACTION_RESULT) == "UNAVAILABLE" -> R.string.diagnostics_window_help
            else -> R.string.diagnostics_connected_help
        })
    }

    private fun showDockInAllApps() {
        restoreVisibility.isEnabled = false
        lifecycleScope.launch {
            try {
                ProfilesStore.get(this@DiagnosticsActivity).update { it.copy(selectedAppsOnly = false) }
                snapshot?.putBoolean(PenDetection.SELECTED_APPS_ONLY, false)
                renderService()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(this@DiagnosticsActivity, R.string.diagnostics_visibility_failed, Toast.LENGTH_LONG).show()
            } finally {
                restoreVisibility.isEnabled = true
            }
        }
    }

    private fun statusText(state: Bundle?): String = if (state == null) getString(R.string.diagnostics_disconnected) else getString(
        R.string.diagnostics_connected,
        state.getString(PenDetection.TIER).orEmpty(),
        state.getInt(PenDetection.KEY_PRESSES),
        state.getInt(PenDetection.PILL_TOUCHES),
        state.getInt(PenDetection.PILL_STYLUS_TOUCHES),
        if (state.getBoolean(PenDetection.SELECTED_APPS_ONLY)) state.getInt(PenDetection.SELECTED_APP_COUNT).toString()
        else getString(R.string.diagnostics_all_apps),
        state.getString(PenDetection.LAST_ACTION_RESULT) ?: getString(R.string.diagnostics_no_action),
    )

    private fun renderTouch() {
        touchStatus.text = testText()
    }

    private fun testText() = getString(R.string.diagnostics_touch_result, fingerTaps, penTaps,
        getString(if (localButton) R.string.diagnostics_seen else R.string.diagnostics_unseen))

    @Suppress("DEPRECATION")
    private fun previewReport() {
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val report = listOf(
            getString(R.string.diagnostics_report_header, version, Build.MANUFACTURER, Build.MODEL, Build.VERSION.SDK_INT),
            issue.selectedItem.toString(),
            statusText(snapshot),
            testText(),
            details.text.toString().trim(),
        ).filter(String::isNotBlank).joinToString("\n\n")
        val preview = TextView(this).apply {
            setPadding(dp(24), dp(12), dp(24), dp(12))
            text = report
            setTextIsSelectable(true)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.diagnostics_preview)
            .setView(ScrollView(this).apply { addView(preview) })
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.diagnostics_share) { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.diagnostics_title))
                    .putExtra(Intent.EXTRA_TEXT, report)
                try {
                    startActivity(Intent.createChooser(send, getString(R.string.diagnostics_share)))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, R.string.diagnostics_no_share_app, Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
