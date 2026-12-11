package com.pendock.service.overlay

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.pendock.service.R

internal class DockSettings(private val preferences: SharedPreferences) {
    val fade get() = preferences.getBoolean("idle_fade", true)
    val dots get() = preferences.getBoolean("idle_dots", true)
    val delayMs get() = preferences.getLong("idle_delay_ms", 12_000L)
    val notesSwipe get() = preferences.getBoolean("notes_swipe", false)

    fun panel(
        context: Context,
        edge: DockEdge,
        dp: (Int) -> Int,
        chooseEdge: (DockEdge) -> Unit,
        changed: () -> Unit,
        openProfile: () -> Unit,
        openDiagnostics: () -> Unit,
        close: () -> Unit,
    ): ScrollView {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        fun label(res: Int, size: Float = 14f) = TextView(context).apply {
            setText(res)
            setTextColor(Color.WHITE)
            textSize = size
        }
        fun button(res: Int, click: () -> Unit) = Button(context).apply {
            setText(res)
            setTextColor(Color.WHITE)
            isAllCaps = false
            minimumHeight = dp(48)
            minimumWidth = 0
            setPadding(dp(5), 0, dp(5), 0)
            backgroundTintList = ColorStateList.valueOf(0xff343937.toInt())
            setOnClickListener { click() }
        }
        fun choices(values: List<Pair<Int, Boolean>>, pick: (Int) -> Unit) {
            val row = LinearLayout(context)
            val buttons = values.mapIndexed { index, (label, selected) ->
                button(label) { pick(index) }.apply {
                    isSelected = selected
                    isEnabled = !selected
                    row.addView(this, LinearLayout.LayoutParams(0, dp(48), 1f))
                }
            }
            buttons.forEachIndexed { index, view -> view.setOnClickListener {
                buttons.forEachIndexed { selected, choice ->
                    choice.isSelected = selected == index
                    choice.isEnabled = selected != index
                }
                pick(index)
            } }
            content.addView(row)
        }
        fun toggle(res: Int, key: String, checked: Boolean) {
            content.addView(Switch(context).apply {
                setText(res)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                isChecked = checked
                setOnCheckedChangeListener { _, enabled ->
                    preferences.edit().putBoolean(key, enabled).apply()
                    changed()
                }
            })
        }
        content.addView(label(R.string.dock_settings, 19f).apply { isAccessibilityHeading = true })
        content.addView(label(R.string.dock_position))
        val sides = listOf(R.string.dock_left, R.string.dock_top, R.string.dock_right, R.string.dock_bottom)
        choices(sides.mapIndexed { index, label -> label to (DockEdge.entries[index] == edge) }) {
            chooseEdge(DockEdge.entries[it])
        }
        content.addView(label(R.string.dock_idle_time))
        val delays = listOf(6_000L, 12_000L, 25_000L)
        val times = listOf(R.string.dock_time_short, R.string.dock_time_medium, R.string.dock_time_long)
        choices(times.mapIndexed { index, label -> label to (delays[index] == delayMs) }) {
            preferences.edit().putLong("idle_delay_ms", delays[it]).apply()
            changed()
        }
        toggle(R.string.dock_fade, "idle_fade", fade)
        toggle(R.string.dock_minimize, "idle_dots", dots)
        toggle(R.string.dock_swipe_notes, "notes_swipe", notesSwipe)
        content.addView(button(R.string.dock_app_profile, openProfile))
        content.addView(button(R.string.dock_diagnostics, openDiagnostics))
        content.addView(button(R.string.dock_done, close))
        return ScrollView(context).apply { addView(content) }
    }
}
