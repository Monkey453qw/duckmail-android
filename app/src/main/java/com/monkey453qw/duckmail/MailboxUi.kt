package com.monkey453qw.duckmail

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

internal fun MailboxActivity.t(text: CharSequence, sizeSp: Float, color: Int, face: Typeface = sansNormal): TextView =
    mkText(text, sizeSp * prefs.textScale, color, face).apply { includeFontPadding = false }

internal fun MailboxActivity.toast(msg: String) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}

internal fun MailboxActivity.copyPlain(label: String, value: String, toastMsg: String? = null) {
    if (value.isEmpty()) return
    val cm = getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("DuckMail $label", value))
    toast(toastMsg ?: "Copied $label")
}

internal fun MailboxActivity.copyOtpResult(otp: OtpResult) {
    val cm = getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("DuckMail OTP", otp.digits))
    toast(if (otp.alternatives > 0) "OTP copied · multiple codes found" else "OTP copied")
}

internal fun MailboxActivity.mailSwitchColors(): NeuSwitch.SwitchColors {
    val p = palette
    return NeuSwitch.SwitchColors(
        fillOff = if (p.dark) Color.parseColor("#0E1014") else Color.parseColor("#E3E6EC"),
        fillOn = p.accent,
        light = p.neuLight,
        dark = p.neuDark,
        thumbOff = if (p.dark) Color.parseColor("#7C8699") else Color.WHITE,
        thumbOn = p.accentInk,
        trackBorder = p.borderSubtle,
    )
}

internal fun MailboxActivity.uMax(tv: TextView, lines: Int): TextView = tv.apply {
    maxLines = lines
    ellipsize = TextUtils.TruncateAt.END
}

internal fun MailboxActivity.plainPill(text: String, fg: Int, bg: Int, stroke: Int = 0): TextView =
    t(text, 10.5f, fg, sansBold).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dpi(8), dpi(3), dpi(8), dpi(3))
        background = NeuDrawable(
            this@plainPill, bg, Color.WHITE, palette.neuDark, -1f, 0f,
            strokeColor = stroke, strokeDp = if (stroke != 0) 1f else 0f,
        )
    }

internal fun MailboxActivity.unreadBadgeView(n: Int): TextView =
    t(if (n > 99) "99+" else n.toString(), 10f, palette.accentInk, sansBold).apply {
        gravity = Gravity.CENTER
        includeFontPadding = false
        minWidth = dpi(19)
        setPadding(dpi(5), dpi(2), dpi(5), dpi(2))
        background = NeuDrawable(
            this@unreadBadgeView, palette.accent, Color.WHITE, palette.accentShadow, -1f, 0f,
            gradientEndColor = palette.accentBright,
        )
    }

internal fun MailboxActivity.chipView(
    label: String,
    selected: Boolean,
    desc: String = label,
    onClick: () -> Unit,
): TextView {
    val p = palette
    return t(
        label, 12f,
        if (selected) p.accentText else p.inkSecondary,
        if (selected) sansBold else sansMedium,
    ).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dpi(13), dpi(8), dpi(13), dpi(8))
        minHeight = dpi(34)
        background = if (selected) {
            NeuDrawable(
                this@chipView, p.accentSoft, p.neuLight, p.neuDark, -1f, 0f,
                strokeColor = p.accentBorder, strokeDp = 1.1f, pressedOverlay = true,
            )
        } else {
            NeuDrawable(
                this@chipView, p.bgSurface, p.neuLight, p.neuDark, -1f, 2.5f,
                pressedOverlay = true,
            )
        }
        isClickable = true
        isFocusable = true
        contentDescription = desc
        setOnClickListener { onClick() }
    }
}

internal fun MailboxActivity.hScrollRow(child: View): View {
    val hs = android.widget.HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        addView(child, FrameLayout.LayoutParams(WC, WC))
    }
    return hs
}

internal fun MailboxActivity.avatarView(name: String, colorIndex: Int): TextView {
    val colors = MAIL_AVATAR_COLORS
    val color = colors[Math.floorMod(colorIndex, colors.size)]
    val size = 34
    return t(mailInitials(name), 12f, Color.WHITE, sansBold).apply {
        gravity = Gravity.CENTER
        background = NeuDrawable(
            this@avatarView, color, Color.WHITE, palette.neuDark, -1f, 0f,
        )
        layoutParams = LinearLayout.LayoutParams(dpi(size), dpi(size))
    }
}

internal fun MailboxActivity.mailSectionLabel(text: String, top: Int = 12): TextView =
    t(text.uppercase(java.util.Locale.getDefault()), 11f, palette.inkMuted, sansBold).apply {
        letterSpacing = 0.08f
    }

internal fun MailboxActivity.mailField(child: View, heightDp: Int = 52, padH: Int = 14, padV: Int = 6): NeuBox {
    val p = palette
    val box = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 16f, shadowDp = 3f, isInset = true)
    box.setContentPadding(padH, padV, padH, padV)
    box.minimumHeight = dpi(heightDp)
    box.addView(child, FrameLayout.LayoutParams(MP, dpi(heightDp)))
    return box
}

internal fun MailboxActivity.mailBanner(b: Banner): View {
    val p = palette
    val fill: Int
    val fg: Int
    when (b.tone) {
        Tone.OK -> { fill = p.okSoft; fg = p.ok }
        Tone.WARN -> { fill = p.warnSoft; fg = p.warn }
        Tone.ERROR -> { fill = p.dangerSoft; fg = p.danger }
        Tone.INFO -> { fill = p.accentSoft; fg = p.accentText }
    }
    val card = NeuBox(this, fill, p.neuLight, p.neuDark, 18f, shadowDp = 2.5f)
    card.setContentPadding(13, 11, 10, 11)
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    card.addView(row, FrameLayout.LayoutParams(MP, WC))
    val iconRes = when (b.tone) {
        Tone.ERROR -> R.drawable.ic_alert_circle
        Tone.WARN -> R.drawable.ic_alert_triangle
        Tone.OK -> R.drawable.ic_shield
        Tone.INFO -> R.drawable.ic_alert_circle
    }
    row.addView(
        mkIcon(iconRes, 17, fg),
        LinearLayout.LayoutParams(dpi(17), dpi(17)).apply { gravity = Gravity.CENTER_VERTICAL },
    )
    val tv = t(b.text, 12.5f, fg, sansMedium).apply {
        setLineSpacing(dpi(2).toFloat(), 1f)
    }
    row.addView(tv, LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(9) })
    val label = b.actionLabel
    val action = b.action
    if (label != null && action != null) {
        val act = t(label, 12.5f, fg, sansBold).apply {
            setPadding(dpi(8), dpi(7), dpi(8), dpi(7))
            background = selectableBackground()
            isClickable = true
            isFocusable = true
            setOnClickListener {
                action.invoke()
            }
        }
        row.addView(act, LinearLayout.LayoutParams(WC, WC).apply { marginStart = dpi(4) })
    }
    return card
}

internal fun MailboxActivity.showMailDialog(
    title: String,
    cancellable: Boolean = true,
    build: (LinearLayout, Dialog) -> Unit,
): Dialog {
    val p = palette
    val dlg = Dialog(this)
    dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(t(title, 18.5f, p.ink, sansBold))
    build(col, dlg)
    val panel = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 26f, shadowDp = 6f)
    panel.setContentPadding(20, 20, 20, 20)
    panel.addView(col, FrameLayout.LayoutParams(MP, WC))
    val wrap = FrameLayout(this)
    wrap.setPadding(dpi(14), dpi(18), dpi(14), dpi(18))
    wrap.addView(panel, FrameLayout.LayoutParams(MP, WC, Gravity.CENTER))
    dlg.setContentView(wrap)
    dlg.setCancelable(cancellable)
    dlg.setCanceledOnTouchOutside(cancellable)
    dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    dlg.show()
    dlg.window?.setLayout(MP, WC)
    dlg.window?.setDimAmount(0.55f)
    return dlg
}

internal fun MailboxActivity.addDialogBody(col: LinearLayout, text: String, top: Int = 10) {
    col.addView(
        t(text, 14f, palette.inkSecondary).apply {
            setLineSpacing(dpi(2).toFloat(), 1f)
        },
        llp(MP, WC, top = top),
    )
}

internal fun MailboxActivity.addDialogActionButtons(
    col: LinearLayout,
    dlg: Dialog,
    confirmLabel: String,
    danger: Boolean = false,
    cancelLabel: String = "Cancel",
    onConfirm: () -> Unit,
) {
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val cancel = NeuButton(this, cancelLabel, palette, BtnStyle.SECONDARY, 50, 17f, textScale = prefs.textScale) {
        dlg.dismiss()
    }
    val confirm = NeuButton(
        this, confirmLabel, palette,
        if (danger) BtnStyle.DANGER else BtnStyle.PRIMARY, 50, 17f,
        textScale = prefs.textScale,
    ) {
        dlg.dismiss()
        onConfirm()
    }
    row.addView(cancel, LinearLayout.LayoutParams(0, dpi(50), 1f))
    row.addView(confirm, LinearLayout.LayoutParams(0, dpi(50), 1f).apply { marginStart = dpi(8) })
    col.addView(row, llp(MP, WC, top = 18))
}

internal fun MailboxActivity.addDialogOption(
    col: LinearLayout,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val b = NeuButton(
        this, label, palette,
        if (danger) BtnStyle.DANGER else BtnStyle.SECONDARY, 48, 15.5f,
        textScale = prefs.textScale,
    ) { onClick() }
    col.addView(b, llp(MP, dpi(48), top = 8))
}

internal fun MailboxActivity.dpHeight(v: Int): Int = dpi(v)
