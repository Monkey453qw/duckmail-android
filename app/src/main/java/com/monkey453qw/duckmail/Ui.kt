package com.monkey453qw.duckmail

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.roundToInt

val sansNormal: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
val sansMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
val sansBold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
val monoNormal: Typeface = Typeface.create("monospace", Typeface.NORMAL)
val monoBold: Typeface = Typeface.create("monospace", Typeface.BOLD)

fun Context.dp(v: Number): Float = v.toFloat() * resources.displayMetrics.density
fun Context.dpi(v: Number): Int = dp(v).roundToInt()

fun Context.mkText(
    text: CharSequence,
    sizeSp: Float,
    color: Int,
    face: Typeface = sansNormal,
): TextView {
    val tv = TextView(this)
    tv.text = text
    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    tv.setTextColor(color)
    tv.typeface = face
    tv.includeFontPadding = false
    return tv
}

fun Context.mkIcon(resId: Int, sizeDp: Int, tint: Int): ImageView {
    val iv = ImageView(this)
    iv.setImageResource(resId)
    iv.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
    iv.layoutParams = android.view.ViewGroup.LayoutParams(dpi(sizeDp), dpi(sizeDp))
    iv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    return iv
}

fun ImageView.tint(color: Int) {
    setColorFilter(color, PorterDuff.Mode.SRC_IN)
}
