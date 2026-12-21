package com.monkey453qw.duckmail

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Soft neumorphic surface. Raised: dual offset shadows (dark bottom-right, light top-left).
 * Inset: gradient inner shadow around the edges. All shadows are drawn inside the drawable
 * bounds, so the surface is inset by [shadowDp] on every side for raised shapes.
 */
class NeuDrawable(
    context: Context,
    private val fillColor: Int,
    private val lightColor: Int,
    private val darkColor: Int,
    private val radiusDp: Float,
    private val shadowDp: Float = 3f,
    private val inset: Boolean = false,
    private val strokeColor: Int = 0,
    private val strokeDp: Float = 0f,
    private val pressedOverlay: Boolean = false,
    private val gradientEndColor: Int? = null,
    private val insetDarkColor: Int? = null,
    private val insetLightColor: Int? = null,
) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private var stateSet: IntArray = intArrayOf()
    private var alphaScale = 255

    private fun px(dp: Float): Float = dp * density

    override fun isStateful(): Boolean = pressedOverlay

    override fun onStateChange(state: IntArray): Boolean {
        stateSet = state
        invalidateSelf()
        return true
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())

        val radius = if (radiusDp < 0f) h / 2f else px(radiusDp)
        val pressed = pressedOverlay && stateSet.contains(android.R.attr.state_pressed)

        if (inset) {
            drawInset(canvas, w, h, radius, pressed)
        } else {
            drawRaised(canvas, w, h, radius, pressed)
        }

        canvas.restore()
    }

    private fun drawRaised(canvas: Canvas, w: Float, h: Float, radius: Float, pressed: Boolean) {
        val maxS = (minOf(w, h) - 2f).coerceAtLeast(0f) / 2f
        val s = px(shadowDp).coerceAtMost(maxS)
        val sl = s
        val st = s
        val sr = w - s
        val sb = h - s
        val rr = (radius - s).coerceAtLeast(0f)

        if (s > 0f) {
            val steps = floatArrayOf(0.45f, 0.72f, 1.0f)
            val alphas = floatArrayOf(0.50f, 0.32f, 0.20f)
            for (i in steps.indices) {
                val off = s * steps[i]
                shadowPaint.color = withAlpha(darkColor, alphas[i])
                rect.set(sl + off, st + off, sr + off, sb + off)
                canvas.drawRoundRect(rect, rr, rr, shadowPaint)
                shadowPaint.color = withAlpha(lightColor, alphas[i])
                rect.set(sl - off, st - off, sr - off, sb - off)
                canvas.drawRoundRect(rect, rr, rr, shadowPaint)
            }
        }

        rect.set(sl, st, sr, sb)
        fillPaint.shader = if (gradientEndColor != null) {
            LinearGradient(sl, st, sr, sb, fillColor, gradientEndColor, Shader.TileMode.CLAMP)
        } else {
            null
        }
        fillPaint.color = withAlpha(fillColor, 1f)
        canvas.drawRoundRect(rect, rr, rr, fillPaint)
        fillPaint.shader = null

        if (pressed) {
            fillPaint.color = Color.argb(18, 0, 0, 0)
            canvas.drawRoundRect(rect, rr, rr, fillPaint)
        }

        if (strokeColor != 0 && strokeDp > 0f) {
            val sw = px(strokeDp)
            strokePaint.color = withAlpha(strokeColor, 1f)
            strokePaint.strokeWidth = sw
            rect.inset(sw / 2f, sw / 2f)
            val r2 = (rr - sw / 2f).coerceAtLeast(0f)
            canvas.drawRoundRect(rect, r2, r2, strokePaint)
        }
    }

    private fun drawInset(canvas: Canvas, w: Float, h: Float, radius: Float, pressed: Boolean) {
        val rr = radius.coerceAtMost(minOf(w, h) / 2f)
        rect.set(0f, 0f, w, h)
        fillPaint.shader = if (gradientEndColor != null) {
            LinearGradient(0f, 0f, w, h, fillColor, gradientEndColor, Shader.TileMode.CLAMP)
        } else {
            null
        }
        fillPaint.color = withAlpha(fillColor, 1f)
        canvas.drawRoundRect(rect, rr, rr, fillPaint)
        fillPaint.shader = null

        val depth = px(shadowDp)
        if (depth > 0f) {
            val dColor = insetDarkColor ?: darkColor
            val lColor = insetLightColor ?: lightColor
            canvas.save()
            val path = Path()
            path.addRoundRect(rect, rr, rr, Path.Direction.CW)
            canvas.clipPath(path)
            strokePaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(withAlpha(dColor, 0.95f), Color.TRANSPARENT, withAlpha(lColor, 0.95f)),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            strokePaint.strokeWidth = depth * 2f
            canvas.drawRoundRect(rect, rr, rr, strokePaint)
            strokePaint.shader = null
            canvas.restore()
        }

        if (strokeColor != 0 && strokeDp > 0f) {
            val sw = px(strokeDp)
            strokePaint.color = withAlpha(strokeColor, 1f)
            strokePaint.strokeWidth = sw
            rect.inset(sw / 2f, sw / 2f)
            val r2 = (rr - sw / 2f).coerceAtLeast(0f)
            canvas.drawRoundRect(rect, r2, r2, strokePaint)
        }

        if (pressed) {
            rect.set(0f, 0f, w, h)
            fillPaint.color = Color.argb(14, 0, 0, 0)
            canvas.drawRoundRect(rect, rr, rr, fillPaint)
        }
    }

    private fun withAlpha(color: Int, factor: Float): Int {
        val a = (Color.alpha(color) * factor * (alphaScale / 255f)).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    override fun setAlpha(alpha: Int) {
        alphaScale = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        // no-op
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
