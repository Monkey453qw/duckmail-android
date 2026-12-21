package com.monkey453qw.duckmail

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class NeuSwitch(
    context: Context,
    private val colors: SwitchColors,
    initiallyChecked: Boolean,
    private val reducedMotion: Boolean,
    private val onChanged: (Boolean) -> Unit,
) : View(context) {

    data class SwitchColors(
        val fillOff: Int,
        val fillOn: Int,
        val light: Int,
        val dark: Int,
        val thumbOff: Int,
        val thumbOn: Int,
        val trackBorder: Int,
    )

    var checked: Boolean = initiallyChecked
        private set

    private var progress: Float = if (initiallyChecked) 1f else 0f
    private var animator: ValueAnimator? = null
    private val density = resources.displayMetrics.density
    private fun px(dp: Float): Float = dp * density

    private val trackOff = NeuDrawable(
        context, colors.fillOff, colors.light, colors.dark,
        radiusDp = -1f, shadowDp = 2.2f, inset = true, strokeColor = colors.trackBorder, strokeDp = 0.8f,
    )
    private val trackOn = NeuDrawable(
        context, colors.fillOn, colors.light, colors.dark,
        radiusDp = -1f, shadowDp = 2.2f, inset = true,
        insetDarkColor = Color.argb(102, 0, 0, 0), insetLightColor = Color.TRANSPARENT,
    )
    private val thumbOff = NeuDrawable(context, colors.thumbOff, colors.light, colors.dark, radiusDp = 50f, shadowDp = 2.0f)
    private val thumbOn = NeuDrawable(context, colors.thumbOn, colors.light, colors.dark, radiusDp = 50f, shadowDp = 2.0f)

    init {
        isClickable = true
        isFocusable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(px(50f).toInt(), px(28f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val track = if (checked) trackOn else trackOff
        track.setBounds(0, 0, w.toInt(), h.toInt())
        track.draw(canvas)

        val shadow = px(2f)
        val visible = px(20f)
        val box = visible + shadow * 2f
        val travel = w - px(4f) * 2f - visible
        val left = px(4f) - shadow + progress * travel
        val top = px(4f) - shadow
        val thumb = if (progress > 0.5f) thumbOn else thumbOff
        thumb.setBounds(left.toInt(), top.toInt(), (left + box).toInt(), (top + box).toInt())
        thumb.draw(canvas)
    }

    override fun performClick(): Boolean {
        super.performClick()
        toggle()
        return true
    }

    fun toggle() {
        checked = !checked
        animateTo(if (checked) 1f else 0f)
        onChanged(checked)
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED)
    }

    private fun animateTo(target: Float) {
        animator?.cancel()
        if (reducedMotion) {
            progress = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = 220
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"
        info.isCheckable = true
        info.isChecked = checked
        info.isClickable = true
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
