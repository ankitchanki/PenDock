package com.pendock.service.overlay

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.PathInterpolator
import com.pendock.core.action.PixelPoint
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Keep the approach on the line from the handle, even for a wheel clamped near a corner. */
internal fun wheelOffset(center: PixelPoint, origin: PixelPoint, limit: Int): PixelPoint {
    val dx = (origin.x - center.x).toDouble()
    val dy = (origin.y - center.y).toDouble()
    val distance = hypot(dx, dy)
    if (distance <= limit) return PixelPoint(dx.toInt(), dy.toInt())
    return PixelPoint((dx * limit / distance).roundToInt(), (dy * limit / distance).roundToInt())
}

internal object PaletteMotion {
    val settle = PathInterpolator(0.20f, 0.85f, 0.24f, 1f)
    private val retreat = PathInterpolator(0.38f, 0f, 0.75f, 0.55f)
    private val release = PathInterpolator(0.18f, 1.22f, 0.36f, 1f)

    fun reveal(view: View, offset: PixelPoint) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        view.translationX = offset.x.toFloat()
        view.translationY = offset.y.toFloat()
        view.scaleX = 0.76f
        view.scaleY = 0.76f
        view.rotation = if (offset.x > 0) 6f else -6f
        view.alpha = 0f
        view.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).rotation(0f).alpha(1f)
            .setDuration(250L).setInterpolator(settle).start()
    }

    fun conceal(view: View, offset: PixelPoint, finished: () -> Unit) {
        view.animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) return finished()
        view.animate().translationX(offset.x.toFloat()).translationY(offset.y.toFloat())
            .scaleX(0.80f).scaleY(0.80f).alpha(0f)
            .setDuration(145L).setInterpolator(retreat).withEndAction { finished() }.start()
    }

    fun press(view: View, pressed: Boolean) {
        view.animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        val size = if (pressed) 0.92f else 1f
        view.animate().scaleX(size).scaleY(size).setDuration(if (pressed) 85L else 215L)
            .setInterpolator(if (pressed) settle else release).start()
    }
}
