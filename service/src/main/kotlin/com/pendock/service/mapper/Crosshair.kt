package com.pendock.service.mapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import com.pendock.core.action.PixelPoint
import com.pendock.service.R
import kotlin.math.roundToInt

internal class Crosshair(context: Context, private val move: (Int, Int) -> Unit) : View(context) {
    var center: PixelPoint = PixelPoint(0, 0)
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d get() = resources.displayMetrics.density
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var x = 0f
    private var y = 0f

    init {
        isFocusable = true
        contentDescription = context.getString(R.string.mapper_crosshair)
    }

    override fun onDraw(canvas: Canvas) {
        val x = center.x.toFloat()
        val y = center.y.toFloat()
        paint.style = Paint.Style.FILL
        paint.color = 0xbf151618.toInt()
        canvas.drawCircle(x, y, 20 * d, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = d * 1.5f
        paint.color = Color.WHITE
        canvas.drawCircle(x, y, 12 * d, paint)
        for (dir in -1..1 step 2) {
            canvas.drawLine(x + dir * 4 * d, y, x + dir * 22 * d, y, paint)
            canvas.drawLine(x, y + dir * 4 * d, x, y + dir * 22 * d, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = 0xffb7dbca.toInt()
        canvas.drawCircle(x, y, 2 * d, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointer = event.getPointerId(0)
                x = event.rawX
                y = event.rawY
            }

            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index < 0) return true
                val nextX = event.getRawX(index)
                val nextY = event.getRawY(index)
                val dx = (nextX - x).roundToInt()
                val dy = (nextY - y).roundToInt()
                if (dx != 0 || dy != 0) {
                    x += dx
                    y += dy
                    move(dx, dy)
                }
            }

            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_DOWN ->
                pointer = MotionEvent.INVALID_POINTER_ID
        }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        for ((id, label) in directions) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(id, context.getText(label)))
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val step = (8 * d).roundToInt()
        when (action) {
            R.id.mapper_left -> move(-step, 0)
            R.id.mapper_right -> move(step, 0)
            R.id.mapper_up -> move(0, -step)
            R.id.mapper_down -> move(0, step)
            else -> return super.performAccessibilityAction(action, arguments)
        }
        return true
    }

    private companion object {
        val directions = listOf(
            R.id.mapper_left to R.string.mapper_move_left, R.id.mapper_right to R.string.mapper_move_right,
            R.id.mapper_up to R.string.mapper_move_up, R.id.mapper_down to R.string.mapper_move_down,
        )
    }
}
