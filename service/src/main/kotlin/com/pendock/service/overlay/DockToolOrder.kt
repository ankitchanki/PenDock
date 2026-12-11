package com.pendock.service.overlay

import android.content.Context
import android.os.Bundle
import android.text.TextUtils
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import com.pendock.core.action.PenAction
import com.pendock.service.R

internal class DockToolOrder(
    private val context: Context,
    private val panel: DockPanel,
    initial: List<PenAction>,
    private val defaults: List<PenAction>,
    private val save: (List<PenAction>?) -> Unit,
    private val dragState: (Boolean) -> Unit,
) {
    private data class Reorder(val action: PenAction, val before: List<PenAction>, var accepted: Boolean = false)

    private var tools = initial
    private val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val rowHeight = panel.dp(48)
    private var drag: Reorder? = null
    private var fingerY = 0f
    private val scroll = object : Runnable {
        override fun run() {
            val active = drag ?: return
            val border = panel.dp(40)
            val delta = when {
                fingerY < border -> -panel.dp(12)
                fingerY > panel.view.height - border -> panel.dp(12)
                else -> return
            }
            if (!panel.view.canScrollVertically(delta)) return
            panel.view.scrollBy(0, delta)
            moveTo(active, fingerY)
            panel.view.postOnAnimation(this)
        }
    }

    init {
        panel.caption(panel.text(R.string.dock_reorder_hint))
        panel.view.setOnDragListener { _, event -> onDrag(event) }
        panel.view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) {
                panel.view.removeCallbacks(scroll)
                if (drag != null) {
                    drag = null
                    dragState(false)
                }
            }
        })
        render()
    }

    private fun render() {
        val existing = panel.content.indexOfChild(rows)
        if (existing >= 0) panel.content.removeViews(existing, panel.content.childCount - existing)
        rows.removeAllViews()
        panel.content.addView(rows)
        tools.forEach { action -> rows.addView(row(action), LinearLayout.LayoutParams(-1, rowHeight)) }
        panel.picker(panel.text(R.string.dock_add_tools), PenAction.entries.filterNot(tools::contains),
            { it.label(context) }) { change(tools + it) }
        panel.option(panel.text(R.string.dock_reset_tools)) { change(null) }
    }

    private fun row(action: PenAction): LinearLayout = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val grip = ToolButton(context, OverlayTool(R.drawable.ic_overlay_grip, R.string.overlay_move) {}).apply {
            contentDescription = context.getString(R.string.dock_drag_tool, action.label(context))
            tooltipText = contentDescription
        }
        grip.setOnLongClickListener {
            val move = Reorder(action, tools)
            grip.startDragAndDrop(null, View.DragShadowBuilder(this), move, 0)
        }
        grip.accessibilityDelegate = reorderAccessibility(action)
        addView(grip, LinearLayout.LayoutParams(rowHeight, rowHeight))
        addView(panel.label(action.label(context)).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(panel.button("×") { change(tools - action) }.apply {
            contentDescription = context.getString(R.string.dock_remove_tool, action.label(context))
        }, LinearLayout.LayoutParams(rowHeight, rowHeight))
    }

    private fun reorderAccessibility(action: PenAction) = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            val index = tools.indexOf(action)
            if (index > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.dock_reorder_up,
                context.getString(R.string.dock_move_up, action.label(context))))
            if (index in 0 until tools.lastIndex) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.dock_reorder_down,
                context.getString(R.string.dock_move_down, action.label(context))))
        }

        override fun performAccessibilityAction(host: View, id: Int, args: Bundle?): Boolean {
            val destination = when (id) {
                R.id.dock_reorder_up -> tools.indexOf(action) - 1
                R.id.dock_reorder_down -> tools.indexOf(action) + 1
                else -> return super.performAccessibilityAction(host, id, args)
            }
            val from = tools.indexOf(action)
            if (from < 0 || destination !in tools.indices) return false
            change(tools.moved(from, destination))
            return true
        }
    }

    private fun onDrag(event: DragEvent): Boolean {
        val active = event.localState as? Reorder ?: return false
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> {
                if (active.before != tools || active.action !in tools) return false
                drag = active
                rows.getChildAt(tools.indexOf(active.action)).alpha = 0.45f
                dragState(true)
            }
            DragEvent.ACTION_DRAG_LOCATION -> {
                if (drag !== active) return false
                fingerY = event.y
                moveTo(active, fingerY)
                panel.view.removeCallbacks(scroll)
                panel.view.postOnAnimation(scroll)
            }
            DragEvent.ACTION_DRAG_EXITED -> panel.view.removeCallbacks(scroll)
            DragEvent.ACTION_DROP -> {
                if (drag !== active) return false
                // ACTION_DRAG_ENDED can arrive on a later frame. An edge-scroll
                // callback must not move the item again after the drop.
                panel.view.removeCallbacks(scroll)
                moveTo(active, event.y)
                active.accepted = true
            }
            DragEvent.ACTION_DRAG_ENDED -> {
                if (drag !== active) return false
                panel.view.removeCallbacks(scroll)
                drag = null
                dragState(false)
                if (active.accepted && tools != active.before) change(tools) else {
                    tools = active.before
                    render()
                }
            }
        }
        return true
    }

    private fun moveTo(active: Reorder, y: Float) {
        val from = tools.indexOf(active.action)
        val to = ((y + panel.view.scrollY - rows.top) / rowHeight).toInt().coerceIn(0, tools.lastIndex)
        if (from == to) return
        val view = rows.getChildAt(from)
        rows.removeViewAt(from)
        rows.addView(view, to)
        tools = tools.moved(from, to)
    }

    private fun change(order: List<PenAction>?) {
        tools = order ?: defaults
        save(order)
        render()
    }
}

internal fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }
