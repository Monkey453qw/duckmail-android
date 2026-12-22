package com.monkey453qw.duckmail

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.abs

fun Context.llp(
    w: Int = MP,
    h: Int = WC,
    weight: Float = 0f,
    top: Int = 0,
    bottom: Int = 0,
    start: Int = 0,
    end: Int = 0,
): LinearLayout.LayoutParams {
    val lp = LinearLayout.LayoutParams(if (weight > 0f) 0 else w, h, weight)
    lp.setMargins(dpi(start), dpi(top), dpi(end), dpi(bottom))
    return lp
}

fun Context.flp(
    w: Int = MP,
    h: Int = WC,
    gravity: Int = Gravity.CENTER,
    top: Int = 0,
    bottom: Int = 0,
    start: Int = 0,
    end: Int = 0,
): FrameLayout.LayoutParams {
    val lp = FrameLayout.LayoutParams(w, h, gravity)
    lp.setMargins(dpi(start), dpi(top), dpi(end), dpi(bottom))
    return lp
}

fun Context.selectableBackground(): Drawable? {
    val out = TypedValue()
    return if (theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)) {
        getDrawable(out.resourceId)
    } else {
        null
    }
}

/** Neumorphic container. Raised cards inset their visible surface by [shadowDp]; inset fields do not. */
open class NeuBox(
    context: Context,
    fillColor: Int,
    lightColor: Int,
    darkColor: Int,
    radiusDp: Float,
    val shadowDp: Float = 4f,
    val isInset: Boolean = false,
    strokeColor: Int = 0,
    strokeDp: Float = 0f,
    pressOverlay: Boolean = false,
    gradientEndColor: Int? = null,
    insetDarkColor: Int? = null,
    insetLightColor: Int? = null,
) : FrameLayout(context) {

    private val bg = NeuDrawable(
        context, fillColor, lightColor, darkColor, radiusDp, shadowDp, isInset,
        strokeColor, strokeDp, pressOverlay, gradientEndColor, insetDarkColor, insetLightColor,
    )

    init {
        setWillNotDraw(false)
        bg.setCallback(this)
        if (pressOverlay) {
            isClickable = true
            isFocusable = true
        }
    }

    fun setContentPadding(hDp: Int, vDp: Int) = setContentPadding(hDp, vDp, hDp, vDp)

    fun setContentPadding(lDp: Int, tDp: Int, rDp: Int, bDp: Int) {
        val s = if (isInset) 0f else shadowDp
        setPadding(
            context.dpi(lDp + s), context.dpi(tDp + s),
            context.dpi(rDp + s), context.dpi(bDp + s),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        bg.setBounds(0, 0, width, height)
        bg.draw(canvas)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        bg.state = drawableState
        invalidate()
    }

    override fun verifyDrawable(who: Drawable): Boolean = who === bg || super.verifyDrawable(who)
}

enum class BtnStyle { PRIMARY, SECONDARY, DANGER, GHOST }

class NeuButton(
    context: Context,
    text: CharSequence,
    pal: Palette,
    style: BtnStyle = BtnStyle.PRIMARY,
    heightDp: Int = 54,
    radiusDp: Float = 20f,
    iconRes: Int? = null,
    textScale: Float = 1f,
    onClick: () -> Unit,
) : FrameLayout(context) {

    private val shadowDp = if (style == BtnStyle.GHOST) 0f else 4f
    private val fill: Int
    private val light: Int
    private val dark: Int
    private val fg: Int
    private val grad: Int?
    private val bg: NeuDrawable
    private val label: TextView
    private val spinner: ProgressBar
    private val normalText: CharSequence = text

    init {
        when (style) {
            BtnStyle.PRIMARY -> {
                fill = pal.accent; grad = pal.accentBright; fg = pal.accentInk
                light = Color.WHITE; dark = pal.accentShadow
            }
            BtnStyle.SECONDARY -> {
                fill = pal.bgSurface; grad = null; fg = pal.ink
                light = pal.neuLight; dark = pal.neuDark
            }
            BtnStyle.DANGER -> {
                fill = pal.dangerSoft; grad = null; fg = pal.danger
                light = pal.neuLight; dark = pal.neuDark
            }
            BtnStyle.GHOST -> {
                fill = Color.TRANSPARENT; grad = null; fg = pal.accentText
                light = Color.TRANSPARENT; dark = Color.TRANSPARENT
            }
        }
        bg = NeuDrawable(
            context, fill, light, dark, radiusDp, shadowDp,
            pressedOverlay = style != BtnStyle.GHOST, gradientEndColor = grad,
        )
        bg.setCallback(this)
        setWillNotDraw(false)
        isClickable = true
        isFocusable = true
        minimumHeight = context.dpi(heightDp)
        val pad = context.dpi((shadowDp + 6f).toInt())
        setPadding(pad, context.dpi(4), pad, context.dpi(4))

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        spinner = ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
            indeterminateTintList = ColorStateList.valueOf(fg)
            visibility = GONE
        }
        row.addView(spinner, LinearLayout.LayoutParams(context.dpi(18), context.dpi(18)).apply {
            gravity = Gravity.CENTER_VERTICAL
            marginEnd = context.dpi(8)
        })
        if (iconRes != null) {
            val iv = context.mkIcon(iconRes, 20, fg)
            row.addView(iv, LinearLayout.LayoutParams(context.dpi(20), context.dpi(20)).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginEnd = context.dpi(8)
            })
        }
        label = context.mkText(text, 15f * textScale, fg, sansMedium).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        row.addView(label, LinearLayout.LayoutParams(WC, WC).apply { gravity = Gravity.CENTER_VERTICAL })
        addView(row, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))
        setOnClickListener { if (isEnabled) onClick() }
    }

    fun setLabel(text: CharSequence) {
        label.text = text
    }

    fun setLoading(loading: Boolean, busyText: CharSequence? = null) {
        spinner.visibility = if (loading) VISIBLE else GONE
        label.text = if (loading && busyText != null) busyText else normalText
        isEnabled = !loading
        if (loading) alpha = 1f
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.45f
        isClickable = enabled
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        bg.setBounds(0, 0, width, height)
        bg.draw(canvas)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        bg.state = drawableState
        invalidate()
    }

    override fun verifyDrawable(who: Drawable): Boolean = who === bg || super.verifyDrawable(who)
}

class NeuIconButton(
    context: Context,
    pal: Palette,
    iconRes: Int,
    contentDesc: String,
    sizeDp: Int = 44,
    iconDp: Int = 20,
    fill: Int = pal.bgSurface,
    tint: Int = pal.ink,
    inset: Boolean = false,
    shadowDp: Float = 3.5f,
    onClick: () -> Unit,
) : FrameLayout(context) {

    private val bg: NeuDrawable
    private val icon: ImageView

    init {
        bg = NeuDrawable(
            context, fill, pal.neuLight, pal.neuDark, -1f, shadowDp,
            inset = inset, pressedOverlay = !inset,
        )
        bg.setCallback(this)
        setWillNotDraw(false)
        isClickable = true
        isFocusable = true
        contentDescription = contentDesc
        layoutParams = ViewGroup.LayoutParams(context.dpi(sizeDp), context.dpi(sizeDp))
        icon = context.mkIcon(iconRes, iconDp, tint)
        addView(icon, FrameLayout.LayoutParams(context.dpi(iconDp), context.dpi(iconDp), Gravity.CENTER))
        setOnClickListener { onClick() }
    }

    fun setIcon(iconRes: Int, desc: String, tint: Int) {
        icon.setImageResource(iconRes)
        icon.tint(tint)
        contentDescription = desc
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        bg.setBounds(0, 0, width, height)
        bg.draw(canvas)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        bg.state = drawableState
        invalidate()
    }

    override fun verifyDrawable(who: Drawable): Boolean = who === bg || super.verifyDrawable(who)
}

/** Thin neumorphic progress bar. */
class BarView(
    context: Context,
    private val pal: Palette,
    fraction: Float,
    private val startColor: Int,
    private val endColor: Int,
) : View(context) {

    private val f = fraction.coerceIn(0f, 1f)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val trackRect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, resolveSize(context.dpi(12), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        trackPaint.color = if (pal.dark) Color.parseColor("#0B0D10") else Color.parseColor("#DCE0E8")
        trackRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(trackRect, r, r, trackPaint)
        if (f <= 0f) return
        val fw = (w * f).coerceAtLeast(h)
        rect.set(0f, 0f, fw, h)
        fillPaint.shader = LinearGradient(0f, 0f, fw, 0f, startColor, endColor, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, r, r, fillPaint)
        fillPaint.shader = null
    }
}

/** Segmented neumorphic selector. */
fun segmented(
    context: Context,
    options: List<String>,
    selected: Int,
    pal: Palette,
    scale: Float = 1f,
    onSelect: (Int) -> Unit,
): View {
    val box = NeuBox(context, pal.bgSurface, pal.neuLight, pal.neuDark, -1f, 2.5f, isInset = true)
    box.setContentPadding(3, 3, 3, 3)
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    box.addView(row, FrameLayout.LayoutParams(MP, MP))
    var sel = selected
    fun refresh() {
        row.removeAllViews()
        options.forEachIndexed { i, opt ->
            val isSel = i == sel
            val cell = FrameLayout(context)
            cell.isClickable = true
            cell.isFocusable = true
            cell.contentDescription = opt
            if (isSel) {
                cell.background = NeuDrawable(
                    context, pal.accent, Color.WHITE, pal.accentShadow, -1f, 2.5f,
                    pressedOverlay = false, gradientEndColor = pal.accentBright,
                )
            } else {
                cell.background = context.selectableBackground()
            }
            val tv = context.mkText(
                opt, 12f * scale,
                if (isSel) pal.accentInk else pal.inkSecondary,
                if (isSel) sansBold else sansMedium,
            )
            tv.gravity = Gravity.CENTER
            tv.maxLines = 1
            cell.addView(tv, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))
            cell.setOnClickListener {
                if (sel != i) {
                    sel = i
                    refresh()
                    onSelect(i)
                }
            }
            row.addView(cell, LinearLayout.LayoutParams(0, MP, 1f).apply {
                val m = context.dpi(1.5f)
                setMargins(m, m, m, m)
            })
        }
    }
    refresh()
    return box
}

fun Context.mkEditText(
    hint: String,
    pal: Palette,
    inputType: Int,
    textSizeSp: Float = 14f,
    mono: Boolean = false,
    multiline: Boolean = false,
): EditText {
    val et = EditText(this)
    et.background = null
    et.setPadding(0, 0, 0, 0)
    et.hint = hint
    et.setTextColor(pal.ink)
    et.setHintTextColor(pal.inkMuted)
    et.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
    et.typeface = if (mono) monoNormal else sansNormal
    et.includeFontPadding = false
    et.gravity = if (multiline) Gravity.TOP or Gravity.START else Gravity.CENTER_VERTICAL or Gravity.START
    if (multiline) {
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        et.isSingleLine = false
        et.maxLines = 4
    } else {
        et.inputType = inputType
        et.isSingleLine = true
        et.maxLines = 1
    }
    return et
}


/**
 * Wraps an address card with swipe actions (neumorphic row surface):
 * swipe right reveals the left action ("Pin"/"Unpin"), swipe left reveals the right action
 * ("Remove"). Vertical scrolling is left to the parent; actions fire only past a threshold.
 */
class SwipeActionRow(
    context: Context,
    private val pal: Palette,
    card: View,
    private val leftLabel: String,
    private val rightLabel: String,
    labelSp: Float,
    private val reducedMotion: Boolean,
    private val onSwipeRight: () -> Unit,
    private val onSwipeLeft: () -> Unit,
) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val maxReveal = context.dp(110).toFloat()
    private val threshold = maxReveal * 0.52f
    private val cardView = card
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, labelSp, resources.displayMetrics)
        typeface = sansBold
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val corner = context.dp(20).toFloat()
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    init {
        setWillNotDraw(false)
        addView(card, FrameLayout.LayoutParams(MP, WC))
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                dragging = false
                cardView.animate().cancel()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (!dragging && abs(dx) > slop && abs(dx) > abs(dy) * 1.25f) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                dragging = false
                cardView.animate().cancel()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (!dragging && abs(dx) > slop && abs(dx) > abs(dy) * 1.25f) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    cardView.translationX = dx.coerceIn(-maxReveal, maxReveal)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val off = cardView.translationX
                dragging = false
                animateBack()
                if (off >= threshold) onSwipeRight() else if (off <= -threshold) onSwipeLeft()
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                animateBack()
            }
        }
        return true
    }

    fun resetSwipe() {
        cardView.animate().cancel()
        cardView.translationX = 0f
        invalidate()
    }

    private fun animateBack() {
        if (reducedMotion) {
            cardView.translationX = 0f
            invalidate()
        } else {
            cardView.animate().translationX(0f).setDuration(150).start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val off = cardView.translationX
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || off == 0f) return
        if (off > 0f) {
            val reveal = off.coerceAtMost(w)
            canvas.save()
            canvas.clipRect(0f, 0f, reveal, h)
            bgPaint.color = pal.accentSoft
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, corner, corner, bgPaint)
            textPaint.color = pal.accentText
            drawLabel(canvas, leftLabel, reveal / 2f, h)
            canvas.restore()
        } else {
            val reveal = (-off).coerceAtMost(w)
            canvas.save()
            canvas.clipRect(w - reveal, 0f, w, h)
            bgPaint.color = pal.dangerSoft
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, corner, corner, bgPaint)
            textPaint.color = pal.danger
            drawLabel(canvas, rightLabel, w - reveal / 2f, h)
            canvas.restore()
        }
    }

    private fun drawLabel(canvas: Canvas, label: String, cx: Float, h: Float) {
        val fm = textPaint.fontMetrics
        val baseline = h / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, cx, baseline, textPaint)
    }
}
