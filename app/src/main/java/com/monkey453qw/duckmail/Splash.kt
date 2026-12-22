package com.monkey453qw.duckmail

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * First-launch-only entrance splash. Uses framework animators only and respects the
 * "Reduce motion" setting by showing the static card briefly without movement.
 */
class SplashOverlay(
    context: Context,
    pal: Palette,
    private val reducedMotion: Boolean,
    private val onFinished: () -> Unit,
) : FrameLayout(context) {

    private val logo: View
    private val title: TextView
    private val tagline: TextView
    private val credit: TextView
    private val intro = AnimatorSet()
    private var outro: AnimatorSet? = null
    private val pending = ArrayList<Runnable>()
    private var finished = false

    init {
        setBackgroundColor(pal.bgBase)
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = "DuckMail. Made by Vishesh."

        val center = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val badge = NeuBox(
            context, pal.accent, Color.WHITE, pal.accentShadow, 34f, shadowDp = 8f,
            gradientEndColor = pal.accentBright,
        )
        badge.addView(
            context.mkIcon(R.drawable.ic_brand_duck, 52, pal.accentInk),
            FrameLayout.LayoutParams(context.dpi(52), context.dpi(52), Gravity.CENTER),
        )
        logo = badge
        center.addView(badge, LinearLayout.LayoutParams(context.dpi(112), context.dpi(112)))

        title = context.mkText("DuckMail", 31f, pal.ink, sansBold).apply { gravity = Gravity.CENTER }
        center.addView(
            title,
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dpi(22) },
        )
        tagline = context.mkText("Private @duck.com addresses", 14f, pal.inkSecondary, sansMedium).apply {
            gravity = Gravity.CENTER
        }
        center.addView(
            tagline,
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dpi(6) },
        )
        addView(center, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))

        credit = context.mkText("Made by Vishesh", 13f, pal.accentText, sansBold).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.05f
        }
        addView(
            credit,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = context.dpi(56)
            },
        )

        if (!reducedMotion) {
            logo.alpha = 0f
            logo.scaleX = 0.72f
            logo.scaleY = 0.72f
            title.alpha = 0f
            title.translationY = context.dp(12f)
            tagline.alpha = 0f
            tagline.translationY = context.dp(10f)
            credit.alpha = 0f
            credit.translationY = context.dp(12f)
        }
    }

    fun start() {
        if (finished) return
        if (reducedMotion) {
            schedule(900L) { finishNow() }
            return
        }
        val animators = mutableListOf<Animator>()
        fun appear(v: View, dy: Float, delay: Long, duration: Long) {
            animators += ObjectAnimator.ofFloat(v, "alpha", 0f, 1f).apply {
                this.duration = duration
                startDelay = delay
            }
            animators += ObjectAnimator.ofFloat(v, "translationY", dy, 0f).apply {
                this.duration = duration
                startDelay = delay
            }
        }
        animators += ObjectAnimator.ofFloat(logo, "alpha", 0f, 1f).apply { duration = 420 }
        animators += ObjectAnimator.ofFloat(logo, "scaleX", 0.72f, 1f).apply { duration = 420 }
        animators += ObjectAnimator.ofFloat(logo, "scaleY", 0.72f, 1f).apply { duration = 420 }
        appear(title, context.dp(12f), 140L, 360L)
        appear(tagline, context.dp(10f), 220L, 340L)
        appear(credit, context.dp(12f), 320L, 360L)

        intro.playTogether(animators)
        intro.interpolator = AccelerateDecelerateInterpolator()
        intro.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (!finished) schedule(900L) { fadeOut() }
            }
        })
        intro.start()
    }

    private fun fadeOut() {
        if (finished) return
        val set = AnimatorSet()
        set.playTogether(
            ObjectAnimator.ofFloat(this, "alpha", alpha, 0f).apply { duration = 260 },
            ObjectAnimator.ofFloat(logo, "scaleX", logo.scaleX, 1.04f).apply { duration = 260 },
            ObjectAnimator.ofFloat(logo, "scaleY", logo.scaleY, 1.04f).apply { duration = 260 },
        )
        set.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                finishNow()
            }
        })
        outro = set
        set.start()
    }

    private fun schedule(delayMs: Long, action: () -> Unit) {
        val r = Runnable { if (!finished) action() }
        pending += r
        postDelayed(r, delayMs)
    }

    private fun finishNow() {
        if (finished) return
        finished = true
        onFinished()
    }

    override fun onDetachedFromWindow() {
        finished = true
        intro.cancel()
        outro?.cancel()
        pending.forEach { removeCallbacks(it) }
        pending.clear()
        super.onDetachedFromWindow()
    }
}
