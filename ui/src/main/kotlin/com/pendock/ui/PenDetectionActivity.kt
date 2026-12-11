package com.pendock.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.pendock.core.input.InputTier
import com.pendock.core.input.PenDetection
import com.pendock.core.input.ProbeTrial
import java.util.UUID

class PenDetectionActivity : Activity() {
    private data class Sample(val buttons: Int, val source: Int, val tool: Int)
    private data class RetainedEvidence(
        val samples: Map<ProbeTrial, MutableSet<Sample>>,
        val report: Bundle?,
    )

    private lateinit var status: TextView
    private lateinit var instructions: TextView
    private lateinit var localEvidence: TextView
    private lateinit var serviceEvidence: TextView
    private lateinit var next: Button
    private var trial: ProbeTrial? = null
    private var session: String? = null
    private var tier: InputTier? = null
    private var connected = false
    private var busy = false
    private var finished = false
    private val localSamples = mutableMapOf<ProbeTrial, MutableSet<Sample>>()
    private var report: Bundle? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        trial = savedInstanceState?.getString(STATE_TRIAL)?.let(ProbeTrial::valueOf)
        session = savedInstanceState?.getString(STATE_SESSION)
        finished = savedInstanceState?.getBoolean(STATE_FINISHED) == true
        @Suppress("DEPRECATION")
        val evidence = lastNonConfigurationInstance as? RetainedEvidence
        if (evidence != null) {
            localSamples.putAll(evidence.samples)
            report = evidence.report
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val horizontal = dp(24)
            setPadding(horizontal, dp(28), horizontal, dp(28))
        }
        val scroll = ScrollView(this).apply { addView(content) }
        setContentView(scroll)
        applySystemInsets(scroll)

        content.addView(TextView(this).apply {
            setText(R.string.pen_detection_title)
            textSize = 30f
            isAccessibilityHeading = true
        })
        status = content.addBody().apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        instructions = content.addBody()
        val target = content.addBody().apply {
            setText(R.string.pen_detection_test_area)
            minHeight = dp(112)
            gravity = android.view.Gravity.CENTER
            setBackgroundColor(getColor(R.color.pendock_card))
        }
        target.isFocusable = true
        localEvidence = content.addBody()
        serviceEvidence = content.addBody()
        next = Button(this).apply {
            isAllCaps = false
            minHeight = dp(52)
            setOnClickListener { nextTrial() }
        }
        content.addView(next)
        content.addView(Button(this).apply {
            isAllCaps = false
            minHeight = dp(48)
            setText(R.string.diagnostics_title)
            setOnClickListener { startActivity(Intent(this@PenDetectionActivity, DiagnosticsActivity::class.java)) }
        })
        content.addView(Button(this).apply {
            isAllCaps = false
            minHeight = dp(48)
            setText(R.string.pen_detection_close)
            setOnClickListener { finish() }
        })
        render()
    }

    override fun onResume() {
        super.onResume()
        if (busy) return
        send(PenDetection.STATUS) { result ->
            if (session != null && trial != null && result?.getString(PenDetection.SESSION) != session) {
                session = null
                trial = null
                finished = false
                localSamples.clear()
            }
            if (!finished) report = result
            setAvailability(result)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_TRIAL, trial?.name)
        outState.putString(STATE_SESSION, session)
        outState.putBoolean(STATE_FINISHED, finished)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onRetainNonConfigurationInstance(): Any = RetainedEvidence(localSamples.toMap(), report)

    override fun onDestroy() {
        if (isFinishing && session != null) send(PenDetection.CANCEL)
        super.onDestroy()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        recordLocal(event)
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        recordLocal(event)
        return super.dispatchGenericMotionEvent(event)
    }

    private fun recordLocal(event: MotionEvent) {
        val active = trial ?: return
        for (index in 0 until event.pointerCount) {
            val tool = event.getToolType(index)
            if (tool != MotionEvent.TOOL_TYPE_STYLUS && tool != MotionEvent.TOOL_TYPE_ERASER) continue
            val samples = localSamples.getOrPut(active, ::linkedSetOf)
            if (samples.size < MAX_SAMPLES && samples.add(Sample(event.buttonState, event.source, tool))) {
                updateLocalEvidence()
            }
        }
    }

    private fun nextTrial() {
        if (busy) return
        when (trial) {
            null -> startTrials()
            ProbeTrial.HOVER -> arm(ProbeTrial.CONTACT)
            ProbeTrial.CONTACT -> arm(ProbeTrial.AWAY)
            ProbeTrial.AWAY -> finishTrials()
        }
    }

    private fun startTrials() {
        localSamples.clear()
        report = null
        finished = false
        // API 34: the cross-app probe is only offered on Android versions with the stylus keycode.
        if (!connected || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            arm(ProbeTrial.HOVER)
            return
        }
        val token = UUID.randomUUID().toString()
        session = token
        send(PenDetection.START, includeOwner = true) { result ->
            if (result?.getString(PenDetection.SESSION) != token) session = null
            arm(ProbeTrial.HOVER)
        }
    }

    private fun arm(candidate: ProbeTrial) {
        trial = candidate
        if (session == null) {
            render()
        } else {
            send(PenDetection.ARM, candidate) { result ->
                if (result == null) session = null
                report = result
            }
        }
    }

    private fun finishTrials() {
        trial = null
        finished = true
        if (session == null) {
            render()
            return
        }
        send(PenDetection.FINISH) { result ->
            session = null
            report = result
            setAvailability(result)
        }
    }

    private fun setAvailability(result: Bundle?) {
        connected = result != null
        tier = result?.getString(PenDetection.TIER)?.let(InputTier::valueOf)
    }

    private fun send(
        action: String,
        candidate: ProbeTrial? = null,
        includeOwner: Boolean = false,
        answer: ((Bundle?) -> Unit)? = null,
    ) {
        val intent = Intent(action).setComponent(ComponentName(packageName, PenDetection.RECEIVER))
        intent.putExtra(PenDetection.SESSION, session)
        candidate?.let { intent.putExtra(PenDetection.TRIAL, it.name) }
        if (includeOwner) intent.putExtras(Bundle().apply { putBinder(PenDetection.OWNER, OWNER) })
        if (answer == null) {
            sendOrderedBroadcast(intent, null)
            return
        }
        busy = true
        render()
        val response = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (isDestroyed || isFinishing) return
                busy = false
                answer(getResultExtras(false))
                render()
            }
        }
        sendOrderedBroadcast(intent, null, response, null, Activity.RESULT_CANCELED, null, null)
    }

    private fun render() {
        status.setText(when (tier) {
            InputTier.T2 -> R.string.pen_detection_t2
            InputTier.T3 -> R.string.pen_detection_t3
            null -> R.string.pen_detection_service_off
        })
        instructions.setText(when (trial) {
            ProbeTrial.HOVER -> R.string.pen_detection_hover
            ProbeTrial.CONTACT -> R.string.pen_detection_contact
            ProbeTrial.AWAY -> R.string.pen_detection_away
            null -> if (finished) R.string.pen_detection_finished else R.string.pen_detection_intro
        })
        next.setText(when (trial) {
            ProbeTrial.HOVER, ProbeTrial.CONTACT -> R.string.pen_detection_next
            ProbeTrial.AWAY -> R.string.pen_detection_finish
            null -> if (finished) R.string.pen_detection_again else R.string.pen_detection_start
        })
        next.isEnabled = !busy
        updateLocalEvidence()
        val matches = report?.getStringArray(PenDetection.MATCHED_TRIALS).orEmpty()
        serviceEvidence.visibility = if (trial != null || finished) View.VISIBLE else View.GONE
        val lines = mutableListOf(
            if (matches.isEmpty()) getString(
                if (session == null && report?.containsKey(PenDetection.MATCHED_TRIALS) != true) {
                    R.string.pen_detection_local_only
                } else {
                    R.string.pen_detection_no_key
                },
            ) else getString(
                R.string.pen_detection_key,
                matches.map { trialName(ProbeTrial.valueOf(it)) }.joinToString(),
                report?.getInt(PenDetection.KEYCODE) ?: 0,
                report?.getIntArray(PenDetection.SOURCES)?.joinToString { "0x${it.toString(16)}" }.orEmpty(),
            ),
        )
        if (session != null) lines += getString(R.string.pen_detection_cross_app)
        serviceEvidence.text = lines.joinToString("\n")
    }

    private fun updateLocalEvidence() {
        localEvidence.visibility = if (trial != null || finished) View.VISIBLE else View.GONE
        val lines = arrayListOf(getString(R.string.pen_detection_local_title))
        for ((candidate, samples) in localSamples) {
            for (sample in samples) {
                lines += getString(R.string.pen_detection_sample, trialName(candidate),
                    sample.buttons.toString(16), sample.source.toString(16), sample.tool)
            }
        }
        if (lines.size == 1) lines += getString(R.string.pen_detection_no_local)
        localEvidence.text = lines.joinToString("\n")
    }

    private fun trialName(candidate: ProbeTrial): String = getString(when (candidate) {
        ProbeTrial.HOVER -> R.string.pen_trial_hover
        ProbeTrial.CONTACT -> R.string.pen_trial_contact
        ProbeTrial.AWAY -> R.string.pen_trial_away
    })

    private fun LinearLayout.addBody() = TextView(this@PenDetectionActivity).also {
        it.textSize = 16f
        it.setPadding(0, dp(12), 0, dp(12))
        addView(it)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        val OWNER = Binder()
        const val MAX_SAMPLES = 8
        const val STATE_TRIAL = "active_trial"
        const val STATE_SESSION = "active_session"
        const val STATE_FINISHED = "finished"
    }
}
