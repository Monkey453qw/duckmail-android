package com.monkey453qw.duckmail

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.view.Window
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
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
        thumbOn = p.accentInk,
        trackBorder = p.borderSubtle,
    )
}

internal fun MainActivity.showMenu() {
    val p = palette
    val col = dialogColumn()
    var dlg: Dialog? = null
    fun item(label: String, iconRes: Int, style: BtnStyle = BtnStyle.SECONDARY, action: () -> Unit) {
        val b = NeuButton(this, label, p, style, 48, 16f, iconRes = iconRes, textScale = prefs.textScale) {
            dlg?.dismiss()
            main.post { action() }
        }
        col.addView(b, llp(MP, dpi(48), top = 8))
    }
    col.addView(dTitle("Menu"))
    item("Mailbox", R.drawable.ic_envelope) { openMailbox() }
    item("Settings", R.drawable.ic_tag) { showSettings() }
    item(if (token == null) "Add token" else "Change token", R.drawable.ic_shield) { showTokenDialog() }
    item("About & updates", R.drawable.ic_brand_duck) { showAboutDialog() }
    if (entries.isNotEmpty()) {
        item("Clear history…", R.drawable.ic_trash, BtnStyle.DANGER) { requestClearHistory() }
    }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.GHOST, 44, 15f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    col.addView(cancel, llp(MP, dpi(44), top = 6))
    dlg = showPanel(dialogPanel(col))
}

// ------------------------------------------------------------------ address actions

internal fun MainActivity.showEntryActions(entry: AliasEntry) {
    val p = palette
    val col = dialogColumn()
    var dlg: Dialog? = null
    col.addView(dTitle("Address actions"))
    col.addView(
        t(entry.address, 13f, p.inkSecondary, monoNormal).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        },
        llp(MP, WC, top = 6),
    )
    fun item(label: String, style: BtnStyle = BtnStyle.SECONDARY, action: () -> Unit) {
        val b = NeuButton(this, label, p, style, 48, 16f, textScale = prefs.textScale) {
            dlg?.dismiss()
            main.post { action() }
        }
        col.addView(b, llp(MP, dpi(48), top = 8))
    }
    item("Copy address") { copyEntry(entry) }
    item("View mail for this address") { openMailbox(entry.address) }
    item(if (entry.note.isBlank()) "Add note" else "Edit note") { showNoteDialog(entry) }
    item(if (entry.pinned) "Unpin" else "Pin to top") { togglePin(entry.id) }
    item("Remove from history…", BtnStyle.DANGER) { requestDelete(entry) }
    val cancel = NeuButton(this, "Cancel", p, BtnStyle.GHOST, 44, 15f, textScale = prefs.textScale) {
        dlg?.dismiss()
    }
    col.addView(cancel, llp(MP, dpi(44), top = 6))
    dlg = showPanel(dialogPanel(col))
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

// ------------------------------------------------------------------ sign in

internal fun MainActivity.showSignInDialog(initialAddress: String = "") {
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    var dlg: Dialog? = null
    var username = DuckApi.normalizeDuckUsername(initialAddress)
    lateinit var renderStep1: () -> Unit
    lateinit var renderStep2: () -> Unit

    fun swap(v: View) {
        holder.removeAllViews()
        holder.addView(v, LinearLayout.LayoutParams(MP, WC))
        holder.requestLayout()
    }

    fun failText(view: TextView, message: String) {
        view.setTextColor(palette.danger)
        view.text = message
        view.visibility = View.VISIBLE
    }

    renderStep1 = {
        val p = palette
        val col = dialogColumn()
        col.addView(dTitle("Sign in with Duck Address"))
        col.addView(
            dBody(
                "Enter your personal @duck.com address. DuckDuckGo will email a one-time passphrase " +
                    "to the inbox it forwards to.",
            ),
            llp(MP, WC, top = 8),
        )
        val et = mkEditText(
            "yourname@duck.com", p,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, tsp(14.5f),
        )
        et.setText(if (username.isNotEmpty()) "$username@duck.com" else "")
        et.setSelection(et.text.length)
        col.addView(field(et, 54, 14, 0), llp(MP, dpi(54), top = 12))
        val msg = t("", 12f, p.danger).apply {
            visibility = View.GONE
            setLineSpacing(dpi(2).toFloat(), 1f)
        }
        col.addView(msg, llp(MP, WC, top = 6))

        lateinit var send: NeuButton
        send = NeuButton(
            this, "Email me a passphrase", p, BtnStyle.PRIMARY, 54, 18f,
            iconRes = R.drawable.ic_envelope, textScale = prefs.textScale,
        ) {
            val u = DuckApi.normalizeDuckUsername(et.text.toString())
            if (!DuckApi.isValidDuckUsername(u)) {
                failText(msg, "Enter your full personal Duck Address, like yourname@duck.com.")
            } else {
                username = u
                msg.visibility = View.GONE
                send.setLoading(true, "Sending…")
                io.execute {
                    val res = DuckApi.requestLoginEmail(u)
                    main.post {
                        if (isFinishing || isDestroyed || dlg?.isShowing != true) return@post
                        when (res) {
                            AuthResult.EmailSent -> renderStep2()
                            AuthResult.InvalidUsername -> {
                                send.setLoading(false)
                                failText(
                                    msg,
                                    "DuckDuckGo doesn't recognize that Duck Address. Use your personal @duck.com " +
                                        "address — not a private address generated for a website.",
                                )
                            }
                            AuthResult.RateLimited -> {
                                send.setLoading(false)
                                failText(msg, "DuckDuckGo is rate-limiting right now. Wait a minute and try again.")
                            }
                            AuthResult.ExtraVerification -> {
                                send.setLoading(false)
                                failText(
                                    msg,
                                    "DuckDuckGo asked for extra verification. Try again in a few minutes, " +
                                        "or paste a token manually.",
                                )
                            }
                            AuthResult.NetworkError -> {
                                send.setLoading(false)
                                failText(msg, "Network error — check your connection and try again.")
                            }
                            is AuthResult.HttpError -> {
                                send.setLoading(false)
                                failText(msg, "DuckDuckGo returned HTTP ${res.code}. Try again in a moment.")
                            }
                            else -> {
                                send.setLoading(false)
                                failText(msg, "Unexpected response from DuckDuckGo. Try again.")
                            }
                        }
                    }
                }
            }
        }
        col.addView(send, llp(MP, dpi(54), top = 6))

        col.addView(
            t(
                "No personal @duck.com address yet? Create one free in the DuckDuckGo Browser app: " +
                    "menu → Settings → Email Protection.",
                12f, p.inkSecondary,
            ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
            llp(MP, WC, top = 12),
        )
        val ddg = NeuButton(
            this, "Get DuckDuckGo Browser", p, BtnStyle.SECONDARY, 46, 14.5f,
            iconRes = R.drawable.ic_shield, textScale = prefs.textScale,
        ) { openDuckDuckGoForSignup() }
        col.addView(ddg, llp(MP, dpi(46), top = 6))
        val cancel = NeuButton(this, "Cancel", p, BtnStyle.GHOST, 42, 15f, textScale = prefs.textScale) {
            dlg?.dismiss()
        }
        col.addView(cancel, llp(MP, dpi(42), top = 2))
        col.addView(
            t(
                "Your passphrase goes only to quack.duckduckgo.com. Nothing is sent to any other service.",
                11.5f, p.inkMuted,
            ).apply {
                setLineSpacing(dpi(2).toFloat(), 1f)
                gravity = Gravity.CENTER
            },
            llp(MP, WC, top = 4),
        )
        swap(col)
    }

    renderStep2 = {
        val p = palette
        val col = dialogColumn()
        col.addView(dTitle("Check your email"))
        col.addView(
            dBody(
                "DuckDuckGo emailed a sign-in message to the inbox that forwards to $username@duck.com. " +
                    "Paste the one-time passphrase (four words) or the whole sign-in link from that email. " +
                    "Didn't get it? Check that the Duck Address is right, look in spam, or resend it below.",
            ),
            llp(MP, WC, top = 8),
        )
        val et = mkEditText(
            "word-word-word-word or paste the link", p,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, tsp(14f),
        )
        col.addView(field(et, 54, 14, 0), llp(MP, dpi(54), top = 12))
        val msg = t("", 12f, p.danger).apply {
            visibility = View.GONE
            setLineSpacing(dpi(2).toFloat(), 1f)
        }
        col.addView(msg, llp(MP, WC, top = 6))

        lateinit var signIn: NeuButton
        signIn = NeuButton(
            this, "Sign in", p, BtnStyle.PRIMARY, 54, 18f,
            iconRes = R.drawable.ic_shield, textScale = prefs.textScale,
        ) {
            val input = DuckApi.parseLoginInput(et.text.toString(), username)
            if (input == null) {
                failText(
                    msg,
                    "Paste the passphrase from the email (like four-words-like-this) or the full sign-in link.",
                )
            } else {
                username = input.username
                msg.visibility = View.GONE
                signIn.setLoading(true, "Signing in…")
                io.execute {
                    val res = DuckApi.loginWithPassphrase(input.username, input.passphrase)
                    main.post {
                        if (isFinishing || isDestroyed || dlg?.isShowing != true) return@post
                        when (res) {
                            is AuthResult.Success -> {
                                dlg?.dismiss()
                                saveTokenAndCheck(res.token)
                            }
                            AuthResult.InvalidPassphrase -> {
                                signIn.setLoading(false)
                                failText(
                                    msg,
                                    "DuckDuckGo didn't accept that passphrase, or the Duck Address doesn't exist. " +
                                        "Check the address and use the newest email (passphrases expire), or resend it.",
                                )
                            }
                            AuthResult.InvalidUsername -> {
                                signIn.setLoading(false)
                                failText(
                                    msg,
                                    "That Duck Address wasn't recognized. Go back and check your personal " +
                                        "@duck.com address.",
                                )
                            }
                            AuthResult.RateLimited -> {
                                signIn.setLoading(false)
                                failText(msg, "DuckDuckGo is rate-limiting right now. Wait a minute and try again.")
                            }
                            AuthResult.ExtraVerification -> {
                                signIn.setLoading(false)
                                failText(
                                    msg,
                                    "DuckDuckGo wants extra verification. Try again in a few minutes or on " +
                                        "another connection, or paste a token manually.",
                                )
                            }
                            AuthResult.NetworkError -> {
                                signIn.setLoading(false)
                                failText(msg, "Network error — check your connection and try again.")
                            }
                            is AuthResult.HttpError -> {
                                signIn.setLoading(false)
                                failText(msg, "DuckDuckGo returned HTTP ${res.code}. Try again in a moment.")
                            }
                            else -> {
                                signIn.setLoading(false)
                                failText(msg, "Unexpected response from DuckDuckGo. Try again.")
                            }
                        }
                    }
                }
            }
        }
        col.addView(signIn, llp(MP, dpi(54), top = 6))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val openMail = NeuButton(
            this, "Open email app", p, BtnStyle.SECONDARY, 46, 14f, textScale = prefs.textScale,
        ) { openEmailApp() }
        lateinit var resend: NeuButton
        resend = NeuButton(
            this, "Resend email", p, BtnStyle.SECONDARY, 46, 14f, textScale = prefs.textScale,
        ) {
            msg.visibility = View.GONE
            resend.setLoading(true, "Sending…")
            io.execute {
                val res = DuckApi.requestLoginEmail(username)
                main.post {
                    if (isFinishing || isDestroyed || dlg?.isShowing != true) return@post
                    resend.setLoading(false)
                    when (res) {
                        AuthResult.EmailSent -> {
                            msg.setTextColor(p.ok)
                            msg.text = "Another sign-in email was sent. Check your inbox and spam folder."
                            msg.visibility = View.VISIBLE
                        }
                        AuthResult.RateLimited -> failText(msg, "DuckDuckGo is rate-limiting right now. Wait a minute before resending.")
                        AuthResult.NetworkError -> failText(msg, "Network error — check your connection and try again.")
                        is AuthResult.HttpError -> failText(msg, "DuckDuckGo returned HTTP ${res.code}. Try again in a moment.")
                        else -> failText(msg, "Couldn't resend the email right now. Try again in a moment.")
                    }
                }
            }
        }
        row.addView(openMail, LinearLayout.LayoutParams(0, dpi(46), 1f))
        row.addView(resend, LinearLayout.LayoutParams(0, dpi(46), 1f).apply { marginStart = dpi(8) })
        col.addView(row, llp(MP, WC, top = 8))

        val ghostRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val different = NeuButton(
            this, "Different address", p, BtnStyle.GHOST, 42, 14f, textScale = prefs.textScale,
        ) { renderStep1() }
        val cancel = NeuButton(this, "Cancel", p, BtnStyle.GHOST, 42, 14f, textScale = prefs.textScale) {
            dlg?.dismiss()
        }
        ghostRow.addView(different, LinearLayout.LayoutParams(0, dpi(42), 1f))
        ghostRow.addView(cancel, LinearLayout.LayoutParams(0, dpi(42), 1f))
        col.addView(ghostRow, llp(MP, WC, top = 2))
        swap(col)
    }

    renderStep1()
    dlg = showPanel(dialogPanel(holder))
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
        if (tokenStore.clear()) {
            token = null
            poolId = null
            entries.clear()
            searchQuery = ""
            showBannerAndRender(Banner("Token removed from this phone.", Tone.OK))
        } else {
            showBannerAndRender(
                Banner("Couldn't remove the token from secure storage. Try again.", Tone.ERROR, autoDismiss = false),
            )
        }
    }
    row.addView(cancel, LinearLayout.LayoutParams(0, dpi(52), 1f))
    row.addView(remove, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginStart = dpi(8) })
    col.addView(row, llp(MP, WC, top = 18))
    dlg = showPanel(dialogPanel(col))
}

internal fun MainActivity.showTokenDialog() {
    val p = palette
    val col = dialogColumn()
    var dlg: Dialog? = null
    col.addView(dTitle(if (token == null) "Add token manually" else "DuckDuckGo token"))
    col.addView(
        dBody(
            "Only needed if you already have a token from desktop browser developer tools " +
                "(Network tab → POST to quack.duckduckgo.com/api/email/addresses → Authorization: Bearer eyJ…). " +
                "On a phone you can skip this and sign in with your Duck Address. " +
                "A pasted token is verified first; a rejected token is never saved over your current connection.",
        ),
        llp(MP, WC, top = 8),
    )
    val signIn = NeuButton(
        this, "Sign in with Duck Address instead", p, BtnStyle.SECONDARY, 48, 15.5f,
        iconRes = R.drawable.ic_envelope, textScale = prefs.textScale,
    ) {
        dlg?.dismiss()
        main.post { showSignInDialog() }
    }
    col.addView(signIn, llp(MP, dpi(48), top = 12))
    val (fieldView, et) = tokenField("Bearer eyJ… or just the token", token ?: "")
    col.addView(fieldView, llp(MP, dpi(54), top = 12))
    val err = t("", 12f, p.danger).apply { visibility = View.GONE }
    col.addView(err, llp(MP, WC, top = 6))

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
    val dlgRef = arrayOfNulls<Dialog>(1)
    var installNote: String? = null

    val head = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    head.addView(mkIcon(R.drawable.ic_brand_duck, 28, p.accent))
    val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    heading.addView(t("About DuckMail", 20f, p.ink, sansBold))
    heading.addView(
        t("Made by Vishesh (@${AppInfo.GITHUB_USER}) · v${AppInfo.VERSION} (build ${AppInfo.VERSION_CODE})", 12f, p.inkMuted),
        llp(MP, WC, top = 2),
    )
    head.addView(heading, LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(10) })
    col.addView(head)

    val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun para(
        text: String,
        top: Int = 10,
        face: Typeface = sansNormal,
        color: Int = p.inkSecondary,
        size: Float = 13f,
    ) {
        body.addView(
            t(text, size, color, face).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
            llp(MP, WC, top = top),
        )
    }
    fun bodyButton(label: String, iconRes: Int? = null, style: BtnStyle = BtnStyle.SECONDARY, marginTop: Int = 8): NeuButton {
        val b = NeuButton(
            this, label, p, style, 46, 15f, iconRes = iconRes, textScale = prefs.textScale,
        ) {}
        body.addView(b, llp(MP, dpi(46), top = marginTop))
        return b
    }
    fun openExternal(url: String) {
        dlgRef[0]?.dismiss()
        main.post { openUrl(url) }
    }

    // --- Updates (driven by the app-scoped Updater; nothing runs automatically)
    para("App updates", top = 14, face = sansBold, color = p.ink, size = 14f)
    val updateHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    body.addView(updateHost, llp(MP, WC, top = 2))

    fun renderUpdate(st: UpdateState) {
        if (st !is UpdateState.Ready) installNote = null
        updateHost.removeAllViews()
        fun add(v: View, top: Int = 8) {
            updateHost.addView(v, llp(MP, WC, top = top))
        }
        fun message(text: String, color: Int = p.inkSecondary) {
            add(
                t(text, 13f, color).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
                top = 8,
            )
        }
        fun action(label: String, style: BtnStyle = BtnStyle.PRIMARY, loading: Boolean = false, onClick: () -> Unit): NeuButton {
            val b = NeuButton(this, label, p, style, 46, 16f, textScale = prefs.textScale, onClick = onClick)
            if (loading) b.setLoading(true, label)
            return b
        }
        when (st) {
            UpdateState.Idle -> {
                message(
                    "Check GitHub for the latest DuckMail release. Updates download over HTTPS, " +
                        "are verified against the published SHA-256 checksum, then Android asks you to confirm the install.",
                )
                add(action("Check for updates") { graph.updater.check() })
            }
            UpdateState.Checking -> {
                message("Checking GitHub for the latest release…")
                add(action("Checking…", loading = true) {})
            }
            is UpdateState.UpToDate -> {
                message("You're up to date on DuckMail ${st.currentVersion}.")
                add(action("Check again", BtnStyle.SECONDARY) { graph.updater.check() })
            }
            is UpdateState.Available -> {
                message("DuckMail ${st.version} is available on GitHub. You're on ${AppInfo.VERSION}.")
                add(action("Download update") { graph.updater.download() })
            }
            is UpdateState.Downloading -> {
                message("Downloading DuckMail ${st.version}… ${st.percent}%")
                add(BarView(this, p, st.percent / 100f, p.accent, p.accentBright), top = 8)
            }
            is UpdateState.Ready -> {
                message(
                    "DuckMail ${st.version} is downloaded and its SHA-256 checksum matched. " +
                        "Android will ask you to confirm the install.",
                )
                add(action("Install update") {
                    when (val r = graph.updater.install(this@showAboutDialog)) {
                        InstallResult.Started -> {
                            installNote = "Opening Android's installer…"
                            main.post { renderUpdate(graph.updater.state) }
                        }
                        InstallResult.NeedsPermission -> {
                            installNote = "Allow “Install unknown apps” for DuckMail, then return here and tap Install update again."
                            main.post { renderUpdate(graph.updater.state) }
                        }
                        is InstallResult.Failed -> {
                            installNote = r.message
                            main.post { renderUpdate(graph.updater.state) }
                        }
                    }
                })
            }
            is UpdateState.Failed -> {
                message(st.message, p.danger)
                val label = if (st.canRetryDownload) "Try download again" else "Try again"
                add(action(label) { graph.updater.retry() })
            }
        }
        installNote?.let { note ->
            add(
                t(note, 12.5f, p.inkSecondary).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
                top = 8,
            )
        }
    }
    renderUpdate(graph.updater.state)

    // --- Developer & repository
    para("Developer & repository", top = 16, face = sansBold, color = p.ink, size = 14f)
    para(
        "Vishesh (@${AppInfo.GITHUB_USER}) designs, develops and maintains DuckMail. The app is " +
            "open source on GitHub under the MIT License, and every release is built by GitHub Actions.",
    )
    para(
        "Developer: Vishesh (@${AppInfo.GITHUB_USER})\n" +
            "Repository: github.com/${AppInfo.REPO}\n" +
            "Releases: github.com/${AppInfo.REPO}/releases\n" +
            "License: ${AppInfo.LICENSE}\n" +
            "Package: ${AppInfo.PACKAGE}\n" +
            "Installed: ${AppInfo.VERSION} (build ${AppInfo.VERSION_CODE})",
        top = 8, color = p.inkSecondary, size = 12.5f,
    )
    bodyButton("Repository on GitHub", R.drawable.ic_tag).setOnClickListener { openExternal(AppInfo.REPO_URL) }
    bodyButton("Vishesh's GitHub profile", R.drawable.ic_brand_duck).setOnClickListener { openExternal(AppInfo.DEVELOPER_URL) }
    val links = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val releases = NeuButton(this, "Releases", p, BtnStyle.SECONDARY, 44, 14.5f, textScale = prefs.textScale) {
        openExternal(AppInfo.RELEASES_URL)
    }
    val issues = NeuButton(this, "Report an issue", p, BtnStyle.SECONDARY, 44, 14.5f, textScale = prefs.textScale) {
        openExternal(AppInfo.ISSUES_URL)
    }
    links.addView(releases, LinearLayout.LayoutParams(0, dpi(44), 1f))
    links.addView(issues, LinearLayout.LayoutParams(0, dpi(44), 1f).apply { marginStart = dpi(8) })
    body.addView(links, llp(MP, WC, top = 8))

    para(
        "DuckMail creates private @duck.com addresses using your own DuckDuckGo Email Protection account. " +
            "Everything — token, history and usage count — stays on this phone. Sign-in and address calls go " +
            "only to DuckDuckGo over HTTPS.",
        top = 16,
    )
    para("How creating works", top = 14, face = sansBold, color = p.ink, size = 14f)
    para(
        "• Tap the floating + New button to ask DuckDuckGo for one new random @duck.com address. " +
            "You can't pick the prefix — DuckDuckGo only offers a custom username once, at signup.\n" +
            "• DuckDuckGo limits accounts to 30 new addresses per day. DuckMail counts your successes, " +
            "warns when you're low, locks after a server limit response, and stops at your self-cap (default 30).\n" +
            "• Tap an address to copy it, swipe right to pin it to the top, swipe left to remove it from " +
            "history, or long-press for all actions including notes. Clearing history never deletes " +
            "addresses at DuckDuckGo.\n" +
            "• A creation request keeps running if the screen is rotated or recreated, and its result " +
            "is saved to the right account history.\n" +
            "• History and daily usage are stored separately for each token you add.",
    )
    para("Getting your token", top = 14, face = sansBold, color = p.ink, size = 14f)
    para(
        "Phone (no computer needed):\n" +
            "1. On the setup card, tap Sign in with Duck Address and enter your personal @duck.com address.\n" +
            "2. Open the sign-in email from DuckDuckGo and paste its one-time passphrase (or the whole link) into DuckMail.\n" +
            "3. DuckMail exchanges it for your access token and stores it encrypted on this phone.\n" +
            "No personal @duck.com address yet? Create one free in the DuckDuckGo Browser app: menu → Settings → Email Protection.",
    )
    para(
        "Computer (alternative):\n" +
            "1. Sign in at duckduckgo.com/email and open DevTools (F12) → Network.\n" +
            "2. Click “Generate Private Duck Address”.\n" +
            "3. Open the POST request to quack.duckduckgo.com/api/email/addresses.\n" +
            "4. Copy the Authorization header value (Bearer eyJ…) and paste it via Paste token manually.",
        top = 8,
    )
    para("Privacy & security", top = 14, face = sansBold, color = p.ink, size = 14f)
    para(
        "The token is encrypted with Android Keystore (AES-256-GCM) and never logged. " +
            "No telemetry, no analytics, no cloud backup. Network calls go directly to " +
            "quack.duckduckgo.com over HTTPS. Updates are checked only when you ask, come from this " +
            "public repository's latest GitHub release, and are checksum-verified before install. " +
            "DuckMail uses no third-party runtime libraries.",
    )
    para(
        "DuckMail ${AppInfo.VERSION} · Made by Vishesh (@${AppInfo.GITHUB_USER}) · ${AppInfo.LICENSE} · " +
            "Not affiliated with DuckDuckGo. quack.duckduckgo.com is an internal endpoint and may change or " +
            "rate-limit without notice.",
        top = 14, color = p.inkMuted, size = 11.5f,
    )

    val scrollH = (resources.displayMetrics.heightPixels * 0.56f).toInt()
    val sv = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        clipToPadding = false
    }
    sv.addView(body, FrameLayout.LayoutParams(MP, WC))
    col.addView(sv, LinearLayout.LayoutParams(MP, scrollH).apply { topMargin = dpi(6) })

    val ok = NeuButton(this, "Close", p, BtnStyle.PRIMARY, 54, 18f, textScale = prefs.textScale) {
        dlgRef[0]?.dismiss()
    }
    col.addView(ok, llp(MP, dpi(54), top = 10))

    val listener: (UpdateState) -> Unit = { st ->
        if (alive && !isDestroyed && dlgRef[0]?.isShowing == true) renderUpdate(st)
    }
    val dlg = showPanel(dialogPanel(col))
    dlgRef[0] = dlg
    dlg.setOnDismissListener {
        graph.updater.detach(listener)
        if (aboutUpdaterListener === listener) aboutUpdaterListener = null
    }
    aboutUpdaterListener = listener
    graph.updater.attach(listener)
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
    bodyAdd(
        t("On the main screen: swipe an address right to pin or unpin it, swipe left to remove it from history, or long-press for all actions.", 12f, p.inkMuted).apply {
            setLineSpacing(dpi(2).toFloat(), 1f)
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
            "DuckMail ${AppInfo.VERSION} · Local-only history. No telemetry, no logs. Not affiliated with DuckDuckGo.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        top = 12,
    )

    bodyAdd(divider())

    // --- About & updates
    bodyAdd(sectionLabel("About"))
    val aboutBtn = NeuButton(
        this, "About DuckMail & updates", p, BtnStyle.SECONDARY, 48, 16f,
        iconRes = R.drawable.ic_brand_duck, textScale = prefs.textScale,
    ) {
        val old = dlgRef[0]
        dlgRef[0] = null
        old?.dismiss()
        main.post { showAboutDialog() }
    }
    bodyAdd(aboutBtn, top = 8, height = dpi(48))
    bodyAdd(
        t(
            "Made by Vishesh (@${AppInfo.GITHUB_USER}) · ${AppInfo.LICENSE}\n" +
                "github.com/${AppInfo.REPO}",
            12f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        top = 8,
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
