package com.pendock.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class OnboardingActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var settingsButton: Button
    private lateinit var settingsError: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        val centeredContainer = FrameLayout(this)
        val content = column().apply {
            layoutDirection = View.LAYOUT_DIRECTION_LOCALE
        }
        val setup = column()
        val help = column()
        content.addView(setup)
        content.addView(help)
        centeredContainer.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        scroll.addView(centeredContainer, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(scroll)
        applySystemInsets(scroll)
        centeredContainer.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                val width = right - left
                val wide = width >= dp(840)
                val gutter = dp(if (wide) 44 else 24)
                val contentWidth = (width - 2 * gutter).coerceIn(0, dp(if (wide) 1120 else 620))
                content.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                setup.layoutParams = LinearLayout.LayoutParams(if (wide) 0 else MATCH_PARENT, WRAP_CONTENT, if (wide) 1f else 0f)
                help.layoutParams = LinearLayout.LayoutParams(if (wide) 0 else MATCH_PARENT, WRAP_CONTENT, if (wide) 1f else 0f)
                    .apply { marginStart = if (wide) dp(32) else 0 }
                help.setPadding(0, dp(if (wide) 54 else 0), 0, 0)
                content.layoutParams = FrameLayout.LayoutParams(
                    contentWidth,
                    WRAP_CONTENT,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL,
                )
            }
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(ImageView(this).apply {
            setImageDrawable(applicationInfo.loadIcon(packageManager))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(52), dp(52)))
        brand.addView(label(R.string.onboarding_brand, 18, bold = true),
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(10) })
        setup.append(brand, top = 24)

        setup.append(heading(R.string.onboarding_title, size = 34), top = 26)
        setup.append(body(R.string.onboarding_intro), top = 8)

        val disclosure = column().apply {
            background = rounded(getColor(R.color.pendock_card), 20).apply {
                setStroke(dp(1), getColor(R.color.pendock_outline))
            }
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }
        disclosure.append(heading(R.string.disclosure_title), top = 0)
        disclosure.append(body(R.string.disclosure_body), top = 8)
        disclosure.append(body(R.string.disclosure_current_build), top = 12)
        help.append(disclosure, top = 24)

        status = label(R.string.status_disabled, 14, bold = true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        setup.append(status, top = 24)
        settingsButton = Button(this).apply {
            isAllCaps = false
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.pendock_surface))
            minHeight = dp(52)
            setPaddingRelative(dp(16), dp(12), dp(16), dp(12))
            background = RippleDrawable(
                ColorStateList.valueOf(getColor(R.color.pendock_action_pressed)),
                rounded(getColor(R.color.pendock_text), 16),
                null,
            )
            setOnClickListener { openAccessibilitySettings() }
        }
        setup.append(settingsButton, top = 8)
        settingsError = body(R.string.settings_unavailable).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        setup.append(settingsError, top = 8)
        setup.append(body(R.string.settings_hint), top = 8)
        val detection = Button(this).apply {
            isAllCaps = false
            setText(R.string.pen_detection_title)
            setOnClickListener { startActivity(Intent(this@OnboardingActivity, PenDetectionActivity::class.java)) }
        }
        setup.append(detection, top = 16)
        setup.append(Button(this).apply {
            isAllCaps = false
            setText(R.string.diagnostics_title)
            setOnClickListener { startActivity(Intent(this@OnboardingActivity, DiagnosticsActivity::class.java)) }
        }, top = 4)

        val dockHelp = column().apply {
            background = rounded(getColor(R.color.pendock_card), 20)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            append(heading(R.string.onboarding_dock_title), 0)
            append(body(R.string.onboarding_dock_body), 6)
        }
        setup.append(dockHelp, top = 20)

        help.append(heading(R.string.setup_help_title, size = 20), top = 32)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { // API 33: restricted settings.
            help.appendHelp(R.string.restricted_settings_title, R.string.restricted_settings_body)
        }
        help.appendHelp(R.string.samsung_setup_title, R.string.samsung_setup_body)
        help.appendHelp(R.string.other_setup_title, R.string.other_setup_body)
        content.setPadding(0, 0, 0, dp(32))
    }

    override fun onResume() {
        super.onResume()

        val manager = getSystemService(AccessibilityManager::class.java)
        val service = ComponentName(packageName, SERVICE_CLASS)
        val enabled = manager?.isEnabled == true && manager.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK,
        ).any { info ->
            val registered = info.resolveInfo.serviceInfo
            ComponentName(registered.packageName, registered.name) == service
        }

        status.setText(if (enabled) R.string.status_enabled else R.string.status_disabled)
        status.setTextColor(getColor(if (enabled) R.color.pendock_accent else R.color.pendock_secondary_text))
        settingsButton.setText(if (enabled) R.string.manage_accessibility else R.string.open_accessibility)
    }

    private fun openAccessibilitySettings() {
        settingsError.visibility = View.GONE
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            settingsError.visibility = View.VISIBLE
        }
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun LinearLayout.append(view: View, top: Int) {
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(top)
        })
    }

    private fun LinearLayout.appendHelp(title: Int, description: Int) {
        append(heading(title, size = 16), top = 16)
        append(body(description), top = 4)
    }

    private fun heading(text: Int, size: Int = 18) = label(text, size, bold = true).apply {
        isAccessibilityHeading = true
    }

    private fun body(text: Int) = label(text, 15).apply {
        setTextColor(getColor(R.color.pendock_secondary_text))
        setLineSpacing(dp(3).toFloat(), 1f)
    }

    private fun label(text: Int, size: Int, bold: Boolean = false) = TextView(this).apply {
        setText(text)
        textSize = size.toFloat()
        setTextColor(getColor(R.color.pendock_text))
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val SERVICE_CLASS = "com.pendock.service.PenDockAccessibilityService"
    }
}
