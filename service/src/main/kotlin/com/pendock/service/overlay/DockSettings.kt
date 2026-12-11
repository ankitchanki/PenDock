package com.pendock.service.overlay

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.pendock.core.profile.ScrollMode
import com.pendock.service.R
import kotlin.math.roundToInt

internal class DockSettings(private val preferences: SharedPreferences) {
    val fade get() = preferences.getBoolean("idle_fade", true)
    val dots get() = preferences.getBoolean("idle_dots", true)
    val delayMs get() = preferences.getLong("idle_delay_ms", 12_000L)

    fun placement(panel: DockPanel, edge: DockEdge?, chooseEdge: (DockEdge) -> Unit, changed: () -> Unit) {
        panel.caption(panel.text(R.string.dock_position))
        val sides = listOf(R.string.dock_left, R.string.dock_top, R.string.dock_right, R.string.dock_bottom)
        panel.choices(sides.map(panel::text), edge?.ordinal) { chooseEdge(DockEdge.entries[it]) }
        panel.caption(panel.text(R.string.dock_idle_time))
        val delays = listOf(6_000L, 12_000L, 25_000L)
        val times = listOf(R.string.dock_time_short, R.string.dock_time_medium, R.string.dock_time_long)
        panel.choices(times.map(panel::text), delays.indexOf(delayMs)) {
            preferences.edit().putLong("idle_delay_ms", delays[it]).apply()
            changed()
        }
        panel.toggle(panel.text(R.string.dock_fade), fade) {
            preferences.edit().putBoolean("idle_fade", it).apply()
            changed()
        }
        panel.toggle(panel.text(R.string.dock_minimize), dots) {
            preferences.edit().putBoolean("idle_dots", it).apply()
            changed()
        }
    }
}

internal class DockPanel(private val context: Context, title: Int, back: (() -> Unit)?) {
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(6), dp(12), dp(8))
    }
    val view = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        addView(content)
    }

    init {
        row {
            if (back != null) addView(button("‹", back).apply {
                contentDescription = text(R.string.dock_previous)
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(label(text(title), 15f).apply { isAccessibilityHeading = true },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    fun text(id: Int) = context.getString(id)
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun caption(value: String) {
        content.addView(label(value, 12f).apply {
            setTextColor(0xffc4cdc6.toInt())
            setPadding(0, dp(8), 0, dp(4))
        })
    }

    fun option(value: String, click: () -> Unit) {
        content.addView(button(value, click), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
    }

    fun <T> picker(
        value: String,
        options: List<T>,
        label: (T) -> String,
        selectedLabel: ((T) -> String)? = null,
        pick: (T) -> Unit,
    ) {
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val trigger = button(value) {}
        trigger.setOnClickListener {
            if (list.childCount == 0) options.forEach { item ->
                list.addView(button(label(item)) {
                    pick(item)
                    selectedLabel?.let { trigger.text = it(item) }
                    list.visibility = View.GONE
                })
            }
            list.visibility = if (list.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        trigger.isEnabled = options.isNotEmpty()
        content.addView(trigger, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        content.addView(list)
    }

    fun toggle(value: String, checked: Boolean, change: (Boolean) -> Unit) {
        content.addView(Switch(context).apply {
            text = value
            setTextColor(Color.WHITE)
            textSize = 13f
            minHeight = dp(48)
            isChecked = checked
            setOnCheckedChangeListener { _, enabled -> change(enabled) }
        })
    }

    fun choices(values: List<String>, selected: Int?, pick: (Int) -> Unit) {
        row {
            val buttons = values.mapIndexed { index, value ->
                button(value) { }.apply {
                    isEnabled = selected != index
                    addView(this, LinearLayout.LayoutParams(0, dp(48), 1f))
                }
            }
            buttons.forEachIndexed { index, view ->
                view.setOnClickListener {
                    buttons.forEachIndexed { other, button -> button.isEnabled = index != other }
                    pick(index)
                }
            }
        }
    }

    fun row(block: LinearLayout.() -> Unit) {
        content.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            block()
        })
    }

    fun label(value: String, size: Float = 13f) = TextView(context).apply {
        text = value
        setTextColor(Color.WHITE)
        textSize = size
        setPadding(0, dp(6), 0, dp(6))
    }

    fun button(value: String, click: () -> Unit) = Button(context).apply {
        text = value
        setTextColor(Color.WHITE)
        textSize = 12f
        gravity = Gravity.CENTER
        isAllCaps = false
        minHeight = dp(48)
        minWidth = 0
        setPadding(dp(4), 0, dp(4), 0)
        backgroundTintList = ColorStateList.valueOf(0xff353d38.toInt())
        setOnClickListener { click() }
    }
}

internal fun DockPanel.scrollControls(mode: ScrollMode, change: (ScrollMode) -> Unit, arrow: (Boolean) -> View) {
    choices(listOf(R.string.dock_scroll_auto, R.string.dock_scroll_one, R.string.dock_scroll_two).map(::text),
        mode.ordinal) { index -> change(ScrollMode.entries[index]) }
    for (down in listOf(false, true)) row {
        addView(arrow(down), LinearLayout.LayoutParams(-1, dp(48)))
    }
    caption(text(R.string.dock_two_finger_hint))
}
