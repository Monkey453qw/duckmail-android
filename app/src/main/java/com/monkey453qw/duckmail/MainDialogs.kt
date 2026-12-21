package com.monkey453qw.duckmail

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.view.Window
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

internal fun MainActivity.dialogColumn(): LinearLayout =
    LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun MainActivity.dialogPanel(content: View): View {
    val p = palette
    val panel = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 26f, shadowDp = 6f)
    panel.setContentPadding(20, 20, 20, 20)
    panel.addView(content, FrameLayout.LayoutParams(MP, WC))
    return panel
}

internal fun MainActivity.showPanel(content: View, cancellable: Boolean = true): Dialog {
    val dialog = Dialog(this)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val wrap = FrameLayout(this)
    wrap.setPadding(dpi(14), dpi(18), dpi(14), dpi(18))
    wrap.addView(content, FrameLayout.LayoutParams(MP, WC, Gravity.CENTER))
    dialog.setContentView(wrap)
    dialog.setCancelable(cancellable)
    dialog.setCanceledOnTouchOutside(cancellable)
    dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    dialog.show()
    dialog.window?.setLayout(MP, WC)
    dialog.window?.setDimAmount(0.55f)
    return dialog
}

private fun MainActivity.dTitle(text: String): TextView = t(text, 18.5f, palette.ink, sansBold)

private fun MainActivity.dBody(text: String, top: Int = 10): TextView =
    t(text, 14f, palette.inkSecondary).apply {
        setLineSpacing(dpi(2).toFloat(), 1f)
    }

internal fun MainActivity.switchColors(): NeuSwitch.SwitchColors {
    val p = palette
    return NeuSwitch.SwitchColors(
        fillOff = if (p.dark) Color.parseColor("#0E1014") else Color.parseColor("#E3E6EC"),
        fillOn = p.accent,
        light = p.neuLight,
        dark = p.neuDark,
        thumbOff = if (p.dark) Color.parseColor("#7C8699") else Color.WHITE,
        thumbOn = Color.WHITE,
        trackBorder = p.borderSubtle,
    )
}

internal fun MainActivity.showMenu(anchor: View) {
    val popup = PopupMenu(this, anchor)
    popup.menu.add(0, 1, 0, "Settings")
    popup.menu.add(0, 2, 1, if (token == null) "Add token" else "Change token")
    popup.menu.add(0, 3, 2, "How it works")
    if (entries.isNotEmpty()) popup.menu.add(0, 4, 3, "Clear history")
    popup.setOnMenuItemClickListener { item ->
        when (item.itemId) {
            1 -> {
                showSettings()
                true
            }
            2 -> {
                showTokenDialog()
                true
            }
            3 -> {
                showAboutDialog()
                true
            }
            4 -> {
                requestClearHistory()
                true
            }
            else -> false
        }
    }
    popup.show()
}

// ------------------------------------------------------------------ create

internal fun MainActivity.showCreateConfirm(force: Boolean) {
    val p = palette
    val count = todayCount()
    val cap = prefs.dailyCap
    val left = (cap - count).coerceAtLeast(0)
    val col = dialogColumn()
    col.addView(dTitle("Create a new address?"))
    col.addView(
        dBody(
            "DuckDuckGo will generate one new random @duck.com address for your account.\n\n" +
                "Today: $count of $cap used — $left left before your self-cap.",
        ),
        llp(MP, WC, top = 10),
    )
    val swRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val sw = NeuSwitch(
        this,
        switchColors(),
        false,
        prefs.reducedMotion,
    ) { checked -> prefs.confirmCreate = !checked }
    swRow.addView(sw, LinearLayout.LayoutParams(dpi(50), dpi(28)))
    swRow.addView(
        t("Don't ask again", 13.5f, p.inkSecondary),
        LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(10) },
    )
    col.addView(swRow, llp(MP, WC, top = 14))

    var dlg: Dialog? = null
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.SECONDARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    val confirmLabel = if (force) "Create anyway" else "Create"
    val confirm = NeuButton(this, confirmLabel, p, BtnStyle.PRIMARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
        performCreate(force)
    }
    row.addView(cancel, LinearLayout.LayoutParams(0, dpi(52), 1f))
    row.addView(confirm, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(8) })
    col.addView(row, llp(MP, WC, top = 18))
    dlg = showPanel(dialogPanel(col))
}

internal fun MainActivity.showSelfCapDialog(count: Int, cap: Int) {
    val p = palette
    val col = dialogColumn()
    col.addView(dTitle("Self-cap reached"))
    col.addView(
        dBody("You've created $count of your $cap self-cap today. DuckDuckGo still allows up to 30 per day."),
        llp(MP, WC, top = 10),
    )
    var dlg: Dialog? = null
    val anyway = NeuButton(
        this, "Create anyway", p, BtnStyle.PRIMARY, 52, 18f,
        iconRes = R.drawable.ic_plus, textScale = prefs.textScale,
    ) {
        dlg?.dismiss()
        if (prefs.confirmCreate) showCreateConfirm(true) else performCreate(true)
    }
    val raise = NeuButton(this, "Raise self-cap in Settings", p, BtnStyle.SECONDARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
        main.post { showSettings() }
    }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.GHOST, 48, 16f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    col.addView(anyway, llp(MP, dpi(52), top = 16))
    col.addView(raise, llp(MP, dpi(52), top = 8))
    col.addView(cancel, llp(MP, dpi(48), top = 6))
    dlg = showPanel(dialogPanel(col))
}

// ------------------------------------------------------------------ history

internal fun MainActivity.showDeleteConfirm(entry: AliasEntry) {
    val p = palette
    val col = dialogColumn()
    col.addView(dTitle("Remove from history?"))
    col.addView(
        dBody("This removes ${entry.address} from the list on this phone. It stays active at DuckDuckGo."),
        llp(MP, WC, top = 10),
    )
    var dlg: Dialog? = null
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.SECONDARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    val remove = NeuButton(this, "Remove", p, BtnStyle.DANGER, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
        deleteEntry(entry.id)
    }
    row.addView(cancel, LinearLayout.LayoutParams(0, dpi(52), 1f))
    row.addView(remove, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(8) })
    col.addView(row, llp(MP, WC, top = 18))
    dlg = showPanel(dialogPanel(col))
}

internal fun MainActivity.showClearHistoryDialog() {
    if (entries.isEmpty()) return
    val p = palette
    val col = dialogColumn()
    col.addView(dTitle("Clear history?"))
    col.addView(
        dBody(
            "This removes all ${entries.size} addresses from the list on this phone. " +
                "The addresses stay active at DuckDuckGo — only local history is cleared. " +
                "Today's usage count is kept.",
        ),
        llp(MP, WC, top = 10),
    )
    var dlg: Dialog? = null
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.SECONDARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    val clear = NeuButton(this, "Clear", p, BtnStyle.DANGER, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
        doClearHistory()
    }
    row.addView(cancel, LinearLayout.LayoutParams(0, dpi(52), 1f))
    row.addView(clear, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(8) })
    col.addView(row, llp(MP, WC, top = 18))
    dlg = showPanel(dialogPanel(col))
}

internal fun MainActivity.showNoteDialog(entry: AliasEntry) {
    val p = palette
    val col = dialogColumn()
    col.addView(dTitle("Note"))
    col.addView(t(entry.address, 13f, p.inkSecondary, monoNormal), llp(MP, WC, top = 6))
    val et = mkEditText("e.g. shopping, newsletters…", p, InputType.TYPE_CLASS_TEXT, tsp(14f), multiline = true)
    et.setText(entry.note)
    et.setSelection(et.text.length)
    col.addView(field(et, 96, 14, 10), llp(MP, WC, top = 12))
    col.addView(t("Saved on this phone only · up to 80 characters", 11.5f, p.inkMuted), llp(MP, WC, top = 6))
    var dlg: Dialog? = null
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.SECONDARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    val save = NeuButton(this, "Save note", p, BtnStyle.PRIMARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
        saveNote(entry.id, et.text.toString())
    }
    row.addView(cancel, LinearLayout.LayoutParams(0, dpi(52), 1f))
    row.addView(save, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(8) })
    col.addView(row, llp(MP, WC, top = 16))
    dlg = showPanel(dialogPanel(col))
}

// ------------------------------------------------------------------ token

internal fun MainActivity.showRemoveTokenConfirm() {
    val p = palette
    val col = dialogColumn()
    col.addView(dTitle("Remove token?"))
    col.addView(
        dBody(
            "The token is erased from this phone. Your address history and today's usage for this account " +
                "stay stored here and come back if you add the same token again. " +
                "Addresses at DuckDuckGo are not affected.",
        ),
        llp(MP, WC, top = 10),
    )
    var dlg: Dialog? = null
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.SECONDARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    val remove = NeuButton(this, "Remove", p, BtnStyle.DANGER, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
        tokenStore.clear()
        token = null
        poolId = null
        entries.clear()
        searchQuery = ""
        inFlight = false
        showBannerAndRender(Banner("Token removed from this phone.", Tone.OK))
    }
    row.addView(cancel, LinearLayout.LayoutParams(0, dpi(52), 1f))
    row.addView(remove, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(8) })
    col.addView(row, llp(MP, WC, top = 18))
    dlg = showPanel(dialogPanel(col))
}

internal fun MainActivity.showTokenDialog() {
    val p = palette
    val col = dialogColumn()
    col.addView(dTitle(if (token == null) "Add token" else "DuckDuckGo token"))
    col.addView(
        dBody(
            "Paste the Authorization header value from the Network tab (or just the part after Bearer). " +
                "It is encrypted on this phone with Android Keystore.",
        ),
        llp(MP, WC, top = 8),
    )
    val (fieldView, et) = tokenField("Bearer eyJ… or just the token", token ?: "")
    col.addView(fieldView, llp(MP, dpi(54), top = 14))
    val err = t("", 12f, p.danger).apply { visibility = View.GONE }
    col.addView(err, llp(MP, WC, top = 6))

    var dlg: Dialog? = null
    if (token != null) {
        val remove = NeuButton(
            this, "Remove token from this phone", p, BtnStyle.DANGER, 48, 16f,
            textScale = prefs.textScale,
        ) {
            dlg?.dismiss()
            main.post { showRemoveTokenConfirm() }
        }
        col.addView(remove, llp(MP, dpi(48), top = 12))
    }
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.SECONDARY, 52, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    val save = NeuButton(this, "Save", p, BtnStyle.PRIMARY, 52, 18f, textScale = prefs.textScale) {
        val tok = DuckApi.normalizeToken(et.text.toString())
        if (tok.length < 10 || tok.any { it.isWhitespace() }) {
            err.text = "That doesn't look like a token. Paste the full Authorization value."
            err.visibility = View.VISIBLE
        } else {
            dlg?.dismiss()
            saveTokenAndCheck(tok)
        }
    }
    row.addView(cancel, LinearLayout.LayoutParams(0, dpi(52), 1f))
    row.addView(save, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(8) })
    col.addView(row, llp(MP, WC, top = 12))
    dlg = showPanel(dialogPanel(col))
}

// ------------------------------------------------------------------ about

internal fun MainActivity.showAboutDialog() {
    val p = palette
    val col = dialogColumn()
    val head = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    head.addView(mkIcon(R.drawable.ic_brand_duck, 28, p.accent))
    head.addView(
        t("DuckMail", 20f, p.ink, sansBold),
        LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(10) },
    )
    col.addView(head)

    val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun para(text: String, top: Int = 10, face: Typeface = sansNormal, color: Int = p.inkSecondary, size: Float = 13f) {
        body.addView(
            t(text, size, color, face).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
            llp(MP, WC, top = top),
        )
    }
    para(
        "DuckMail creates private @duck.com addresses using your own DuckDuckGo Email Protection token. " +
            "Everything — token, history and usage count — stays on this phone.",
        top = 12,
    )
    para("How creating works", top = 14, face = sansBold, color = p.ink, size = 14f)
    para(
        "• Each tap asks DuckDuckGo for one new random @duck.com address. You can't pick the prefix — " +
            "DuckDuckGo only offers a custom username once, at signup on duckduckgo.com/email/choose-address.\n" +
            "• DuckDuckGo limits accounts to 30 new addresses per day. DuckMail counts your successes, " +
            "warns when you're low, locks after a server limit response, and stops at your self-cap (default 30).\n" +
            "• Tap an address to copy it, long-press to add a note, pin or remove rows, or clear local history. " +
            "Clearing history never deletes addresses at DuckDuckGo.\n" +
            "• History and daily usage are stored separately for each token you add.",
    )
    para("Getting your token", top = 14, face = sansBold, color = p.ink, size = 14f)
    para(
        "1. Sign in at duckduckgo.com/email on a computer (Email Protection must be active).\n" +
            "2. Open DevTools (F12) → Network.\n" +
            "3. Click “Generate Private Duck Address”.\n" +
            "4. Open the POST request to quack.duckduckgo.com/api/email/addresses.\n" +
            "5. Copy the Authorization header value (Bearer eyJ…).",
    )
    para("Privacy & security", top = 14, face = sansBold, color = p.ink, size = 14f)
    para(
        "The token is encrypted with Android Keystore (AES-256-GCM) and never logged. " +
            "No telemetry, no analytics, no cloud backup. Network calls go directly to " +
            "quack.duckduckgo.com over HTTPS.",
    )
    para(
        "DuckMail 1.0.0 · Not affiliated with DuckDuckGo. quack.duckduckgo.com is an internal endpoint " +
            "and may change or rate-limit without notice.",
        top = 14, color = p.inkMuted, size = 11.5f,
    )

    val scrollH = (resources.displayMetrics.heightPixels * 0.56f).toInt()
    val sv = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        clipToPadding = false
    }
    sv.addView(body, FrameLayout.LayoutParams(MP, WC))
    col.addView(sv, LinearLayout.LayoutParams(MP, scrollH).apply { topMargin = dpi(6) })

    var dlg: Dialog? = null
    val ok = NeuButton(this, "Got it", p, BtnStyle.PRIMARY, 54, 18f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    col.addView(ok, llp(MP, dpi(54), top = 10))
    dlg = showPanel(dialogPanel(col))
}

// ------------------------------------------------------------------ settings

private fun MainActivity.settingRow(
    title: String,
    subtitle: String?,
    trailing: View? = null,
    onClick: (() -> Unit)? = null,
): LinearLayout {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dpi(50)
    }
    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(t(title, 14.5f, p.ink, sansMedium))
    if (subtitle != null) {
        texts.addView(t(subtitle, 12f, p.inkMuted), llp(MP, WC, top = 2))
    }
    row.addView(texts, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(10) })
    if (trailing != null) row.addView(trailing, LinearLayout.LayoutParams(WC, WC))
    if (onClick != null) {
        row.background = selectableBackground()
        row.isClickable = true
        row.isFocusable = true
        row.setOnClickListener { onClick() }
    }
    return row
}

internal fun MainActivity.showSettings() {
    val p = palette
    val dlgRef = arrayOfNulls<Dialog>(1)

    fun reopenAfterChange() {
        val old = dlgRef[0]
        dlgRef[0] = null
        old?.dismiss()
        applyPalette()
        render()
        main.post { showSettings() }
    }

    fun switchRow(title: String, subtitle: String?, initial: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        lateinit var sw: NeuSwitch
        sw = NeuSwitch(this, switchColors(), initial, prefs.reducedMotion) { checked -> onChange(checked) }
        return settingRow(title, subtitle, sw) { sw.toggle() }
    }

    fun divider(): View {
        val v = View(this)
        v.setBackgroundColor(p.borderSubtle)
        val lp = LinearLayout.LayoutParams(MP, dpi(1))
        lp.setMargins(0, dpi(14), 0, dpi(2))
        v.layoutParams = lp
        return v
    }

    val col = dialogColumn()
    col.addView(dTitle("Settings"))

    val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun bodyAdd(v: View, top: Int = 0, height: Int = WC) {
        body.addView(v, llp(MP, height, top = top))
    }

    // --- Appearance
    bodyAdd(sectionLabel("Appearance"), top = 4)
    bodyAdd(t("Theme", 14.5f, p.ink, sansMedium), top = 10)
    bodyAdd(
        segmented(this, listOf("Light", "Dark"), if (p.dark) 1 else 0, p, prefs.textScale) { i ->
            prefs.theme = if (i == 1) "dark" else "light"
            reopenAfterChange()
        },
        top = 6, height = dpi(40),
    )
    bodyAdd(
        switchRow("High contrast", "Stronger borders for readability", prefs.highContrast) { checked ->
            prefs.highContrast = checked
            reopenAfterChange()
        },
        top = 10,
    )
    bodyAdd(
        switchRow("Reduce motion", "Skip switch animations", prefs.reducedMotion) { checked ->
            prefs.reducedMotion = checked
        },
        top = 6,
    )
    bodyAdd(t("Text size", 14.5f, p.ink, sansMedium), top = 12)
    val sizes = listOf(0.9f, 1.0f, 1.2f)
    val sizeLabels = listOf("Compact", "Default", "Large")
    val sizeSel = sizes.indexOfFirst { abs(it - prefs.textScale) < 0.01f }.let { if (it < 0) 1 else it }
    bodyAdd(
        segmented(this, sizeLabels, sizeSel, p, prefs.textScale) { i ->
            prefs.textScale = sizes[i]
            reopenAfterChange()
        },
        top = 6, height = dpi(40),
    )

    bodyAdd(divider())

    // --- Creating
    bodyAdd(sectionLabel("Creating addresses"))
    bodyAdd(
        switchRow("Confirm before creating", "Ask before each new address", prefs.confirmCreate) { checked ->
            prefs.confirmCreate = checked
        },
        top = 6,
    )
    bodyAdd(
        switchRow("Auto-copy new address", "Copy to clipboard after creation", prefs.autoCopy) { checked ->
            prefs.autoCopy = checked
        },
        top = 6,
    )
    bodyAdd(t("Clear clipboard after", 14.5f, p.ink, sansMedium), top = 12)
    bodyAdd(t("Applies to addresses copied by DuckMail", 12f, p.inkMuted), top = 2)
    val timerValues = listOf("off", "30", "120")
    val timerSel = timerValues.indexOf(prefs.clipTimer).let { if (it < 0) 0 else it }
    bodyAdd(
        segmented(this, listOf("Never", "30 s", "2 min"), timerSel, p, prefs.textScale) { i ->
            prefs.clipTimer = timerValues[i]
        },
        top = 6, height = dpi(40),
    )
    val stepper = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val minus = NeuIconButton(
        this, p, R.drawable.ic_minus, "Decrease self-cap", 36, 16,
        fill = p.bgSurface, tint = p.ink, shadowDp = 2.5f,
    ) {}
    val plus = NeuIconButton(
        this, p, R.drawable.ic_plus, "Increase self-cap", 36, 16,
        fill = p.bgSurface, tint = p.ink, shadowDp = 2.5f,
    ) {}
    val capTv = t("${prefs.dailyCap}", 15f, p.ink, sansBold).apply { gravity = Gravity.CENTER }
    minus.setOnClickListener {
        val next = (prefs.dailyCap - 1).coerceIn(1, 30)
        if (next != prefs.dailyCap) {
            prefs.dailyCap = next
            capTv.text = "$next"
            render()
        }
    }
    plus.setOnClickListener {
        val next = (prefs.dailyCap + 1).coerceIn(1, 30)
        if (next != prefs.dailyCap) {
            prefs.dailyCap = next
            capTv.text = "$next"
            render()
        }
    }
    stepper.addView(minus, LinearLayout.LayoutParams(dpi(36), dpi(36)))
    stepper.addView(capTv, LinearLayout.LayoutParams(dpi(34), WC))
    stepper.addView(plus, LinearLayout.LayoutParams(dpi(36), dpi(36)))
    bodyAdd(
        settingRow("Daily self-cap", "DuckDuckGo allows 30 per day. DuckMail stops at your cap.", stepper),
        top = 12,
    )

    bodyAdd(divider())

    // --- History
    bodyAdd(sectionLabel("History"))
    bodyAdd(
        switchRow("Confirm before deleting", "Ask before removing a single address", prefs.confirmDelete) { checked ->
            prefs.confirmDelete = checked
        },
        top = 6,
    )
    val clearBtn = NeuButton(
        this, "Clear history…", p, BtnStyle.DANGER, 48, 16f,
        iconRes = R.drawable.ic_trash, textScale = prefs.textScale,
    ) {
        val old = dlgRef[0]
        dlgRef[0] = null
        old?.dismiss()
        main.post { showClearHistoryDialog() }
    }
    clearBtn.isEnabled = entries.isNotEmpty()
    bodyAdd(clearBtn, top = 10, height = dpi(48))

    bodyAdd(divider())

    // --- Account
    bodyAdd(sectionLabel("Account"))
    val changeBtn = NeuButton(
        this, if (token == null) "Add token…" else "Change token…", p, BtnStyle.SECONDARY, 48, 16f,
        iconRes = R.drawable.ic_shield, textScale = prefs.textScale,
    ) {
        val old = dlgRef[0]
        dlgRef[0] = null
        old?.dismiss()
        main.post { showTokenDialog() }
    }
    bodyAdd(changeBtn, top = 8, height = dpi(48))
    bodyAdd(
        t(
            "DuckMail 1.0.0 · Local-only history. No telemetry, no logs. Not affiliated with DuckDuckGo.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        top = 12,
    )

    val scrollH = (resources.displayMetrics.heightPixels * 0.54f).toInt()
    val sv = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        clipToPadding = false
    }
    sv.addView(body, FrameLayout.LayoutParams(MP, WC))
    col.addView(sv, LinearLayout.LayoutParams(MP, scrollH).apply { topMargin = dpi(6) })
    val done = NeuButton(this, "Done", p, BtnStyle.PRIMARY, 54, 18f, textScale = prefs.textScale) {
        dlgRef[0]?.dismiss()
    }
    col.addView(done, llp(MP, dpi(54), top = 12))
    dlgRef[0] = showPanel(dialogPanel(col))
}
