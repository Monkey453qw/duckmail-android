package com.monkey453qw.duckmail

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.text.Html
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

// ================================================================== READER

internal fun MailboxActivity.renderReader(col: LinearLayout) {
    val p = palette
    val now = System.currentTimeMillis()
    val m = activeMailId?.let { id -> mails.firstOrNull { it.id == id } }

    col.addView(buildReaderTopBar(m), llp(MP, WC))

    if (m == null) {
        col.addView(readerNoticeCard(
            "This cached copy is no longer available",
            "It may have expired or been removed from local storage. Your original inbox was not changed.",
            "Return to Mailbox",
        ) { backToMailbox() }, llp(MP, WC, top = 16))
        return
    }
    val state = mailExpiryState(m, config, now)
    if (state == MailExpiry.EXPIRED) {
        col.addView(readerNoticeCard(
            "Message expired",
            "This cached copy exceeded the retention window and was removed from local storage. Your original forwarding inbox was never touched.",
            "Return to Mailbox",
        ) { backToMailbox() }, llp(MP, WC, top = 16))
        return
    }

    val otp = OtpExtractor.extractOtp(m.subject, m.body)
    if (otp != null) {
        col.addView(buildReaderOtpCard(otp), llp(MP, WC, top = 12))
    }

    val expiryTone: Tone
    val expiryText: String
    when (state) {
        MailExpiry.GRACE -> {
            expiryTone = Tone.WARN
            expiryText = "${mailExpiryLabel(m, config, now)} — keep this copy to stop auto-deletion."
        }
        MailExpiry.KEPT -> {
            expiryTone = Tone.OK
            expiryText = "Kept indefinitely — exempt from auto-expiry."
        }
        else -> {
            expiryTone = Tone.INFO
            expiryText = "${mailExpiryLabel(m, config, now)} · ${config.cooldownHours}h grace period"
        }
    }
    val bannerAction: (() -> Unit)? = if (state == MailExpiry.GRACE) {
        { showKeepDialog(m.id) }
    } else {
        null
    }
    col.addView(
        mailBanner(
            Banner(
                expiryText, expiryTone,
                actionLabel = if (bannerAction != null) "Keep" else null,
                action = bannerAction,
                autoDismiss = false,
            ),
        ),
        llp(MP, WC, top = 12),
    )

    // Header card.
    val av = MAIL_AVATAR_COLORS[Math.floorMod(m.colorIndex, MAIL_AVATAR_COLORS.size)]
    val headCard = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 22f, shadowDp = 4f)
    headCard.setContentPadding(16, 15, 16, 15)
    val hc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    headCard.addView(hc, FrameLayout.LayoutParams(MP, WC))
    val subject = t(m.subject, 17f, p.ink, sansBold).apply {
        setLineSpacing(dpi(2).toFloat(), 1f)
    }
    hc.addView(subject, llp(MP, WC))
    val senderRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    senderRow.addView(
        avatarView(m.senderName.ifBlank { m.senderEmail }, m.colorIndex),
        LinearLayout.LayoutParams(dpi(34), dpi(34)).apply { marginEnd = dpi(9) },
    )
    val senderTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    senderTexts.addView(uMax(t(m.senderName.ifBlank { m.senderEmail }, 13.5f, p.ink, sansBold), 1))
    senderTexts.addView(uMax(t(m.senderEmail, 11.5f, p.inkMuted, monoNormal), 1), llp(MP, WC, top = 2))
    senderRow.addView(senderTexts, LinearLayout.LayoutParams(0, WC, 1f))
    hc.addView(senderRow, llp(MP, WC, top = 11))

    val metaRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    metaRow.addView(plainPill("To: ${m.alias}", p.accentText, p.accentSoft))
    val timeText = formatFullTime(m.receivedAt) +
        if (m.attachments.isNotEmpty()) " · ${m.attachments.size} attachment(s)" else ""
    metaRow.addView(
        t(timeText, 11f, p.inkMuted).apply { gravity = Gravity.END },
        LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(8) },
    )
    hc.addView(metaRow, llp(MP, WC, top = 10))
    col.addView(headCard, llp(MP, WC, top = 12))

    if (m.remoteImages) {
        col.addView(
            mailBanner(
                Banner(
                    "Remote images blocked to prevent tracking pixels. DuckMail never loads remote media.",
                    Tone.WARN, autoDismiss = false,
                ),
            ),
            llp(MP, WC, top = 10),
        )
    }

    // Body card.
    val bodyCard = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 22f, shadowDp = 4f)
    bodyCard.setContentPadding(16, 16, 16, 16)
    val bodyTv = t("", 14.5f, p.ink).apply {
        setLineSpacing(dpi(3).toFloat(), 1f)
    }
    if (m.bodyIsHtml) {
        val safe = ReaderSanitizer.sanitizeHtml(m.body)
        val source = if (safe.isBlank()) "<p>This message has no displayable text content.</p>" else safe
        bodyTv.text = Html.fromHtml(source, Html.FROM_HTML_MODE_LEGACY)
        bodyTv.isClickable = false
        bodyTv.linksClickable = false
        bodyTv.movementMethod = null
    } else {
        bodyTv.text = m.body.ifBlank { "This message has no displayable text content." }
        bodyTv.setTextIsSelectable(true)
    }
    bodyCard.addView(bodyTv, FrameLayout.LayoutParams(MP, WC))
    col.addView(bodyCard, llp(MP, WC, top = 12))

    // Attachments (metadata only; the app never mutates the server).
    if (m.attachments.isNotEmpty()) {
        col.addView(mailSectionLabel("Attachments (${m.attachments.size})"), llp(MP, WC, top = 16))
        m.attachments.forEach { a ->
            val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 16f, shadowDp = 2.5f, isInset = true)
            card.setContentPadding(13, 10, 13, 10)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            card.addView(row, FrameLayout.LayoutParams(MP, WC))
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(uMax(t(a.name, 13f, p.ink, sansBold), 1))
            texts.addView(
                uMax(t("${a.mime} · ${formatBytes(a.sizeBytes)}", 11.5f, p.inkMuted, monoNormal), 1),
                llp(MP, WC, top = 2),
            )
            row.addView(texts, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(8) })
            row.addView(plainPill("On server", p.inkSecondary, p.bgBase))
            col.addView(card, llp(MP, WC, top = 8))
        }
        col.addView(
            t(
                "Files stay on the server. DuckMail is read-only and does not download attachments.",
                11.5f, p.inkMuted,
            ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
            llp(MP, WC, top = 6),
        )
    }

    // Message details.
    col.addView(mailSectionLabel("Message details"), llp(MP, WC, top = 16))
    val detailCard = NeuBox(this, p.bgBase, p.neuLight, p.neuDark, 16f, shadowDp = 2.5f, isInset = true)
    detailCard.setContentPadding(13, 10, 13, 10)
    val dc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    detailCard.addView(dc, FrameLayout.LayoutParams(MP, WC))
    dc.addView(detailRow("Folder", m.folder))
    dc.addView(detailRow("Alias", m.alias), llp(MP, WC, top = 5))
    dc.addView(detailRow("Received", formatFullTime(m.receivedAt)), llp(MP, WC, top = 5))
    dc.addView(detailRow("Message-ID", m.messageId.ifBlank { "—" }), llp(MP, WC, top = 5))
    col.addView(detailCard, llp(MP, WC, top = 8))

    val foot = t(
        "Read-only message · Replies, forwarding, compose and drafts are disabled",
        11.5f, p.inkMuted,
    ).apply {
        gravity = Gravity.CENTER
        setLineSpacing(dpi(2).toFloat(), 1f)
    }
    col.addView(foot, llp(MP, WC, top = 16))
}

private fun MailboxActivity.buildReaderTopBar(m: MailMessage?): View {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val back = NeuIconButton(
        this, p, R.drawable.ic_back, "Back to Mailbox", 40, 19,
        fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3.5f,
    ) { backToMailbox() }
    row.addView(back, LinearLayout.LayoutParams(dpi(40), dpi(40)))
    row.addView(
        plainPill("Read-only", p.accentText, p.accentSoft, p.accentBorder),
        LinearLayout.LayoutParams(WC, WC).apply { marginStart = dpi(9) },
    )
    row.addView(View(this), LinearLayout.LayoutParams(0, dpi(1), 1f))
    if (m != null) {
        val readBtn = NeuIconButton(
            this, p, R.drawable.ic_envelope,
            if (m.unread) "Mark as read" else "Mark as unread", 38, 18,
            fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3f,
        ) { toggleUnread(m.id) }
        row.addView(readBtn, LinearLayout.LayoutParams(dpi(38), dpi(38)).apply { marginStart = dpi(4) })
        val keepBtn = NeuIconButton(
            this, p, R.drawable.ic_keep, "Keep or extend retention", 38, 18,
            fill = p.bgSurface, tint = p.accentText, shadowDp = 3f,
        ) { showKeepDialog(m.id) }
        row.addView(keepBtn, LinearLayout.LayoutParams(dpi(38), dpi(38)).apply { marginStart = dpi(4) })
        val delBtn = NeuIconButton(
            this, p, R.drawable.ic_trash, "Delete cached copy", 38, 18,
            fill = p.dangerSoft, tint = p.danger, shadowDp = 3f,
        ) { requestDelete(m.id) }
        row.addView(delBtn, LinearLayout.LayoutParams(dpi(38), dpi(38)).apply { marginStart = dpi(4) })
        val moreBtn = NeuIconButton(
            this, p, R.drawable.ic_dots, "More actions", 38, 18,
            fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3f,
        ) { showMailActions(m.id) }
        row.addView(moreBtn, LinearLayout.LayoutParams(dpi(38), dpi(38)).apply { marginStart = dpi(4) })
    }
    return row
}

private fun MailboxActivity.buildReaderOtpCard(otp: OtpResult): View {
    val p = palette
    val card = NeuBox(
        this, p.accentSoft, p.neuLight, p.neuDark, 20f, shadowDp = 4f,
        strokeColor = p.accentBorder, strokeDp = 1.4f,
    )
    card.setContentPadding(15, 13, 13, 13)
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    card.addView(row, FrameLayout.LayoutParams(MP, WC))
    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(
        t("VERIFICATION CODE (OTP)", 10.5f, p.accentText, sansBold).apply { letterSpacing = 0.07f },
    )
    texts.addView(t(otp.display, 23f, p.accentText, monoBold), llp(MP, WC, top = 3))
    if (otp.alternatives > 0) {
        texts.addView(
            t("Multiple codes found — showing the most likely one.", 11f, p.inkSecondary),
            llp(MP, WC, top = 3),
        )
    }
    row.addView(texts, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(10) })
    val copy = NeuButton(
        this, "Copy", p, BtnStyle.PRIMARY, 40, 14f,
        textScale = prefs.textScale,
    ) { copyOtpResult(otp) }
    row.addView(copy, LinearLayout.LayoutParams(dpi(82), dpi(40)))
    return card
}

private fun MailboxActivity.readerNoticeCard(
    title: String,
    body: String,
    buttonLabel: String,
    onClick: () -> Unit,
): View {
    val p = palette
    val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 22f, shadowDp = 3f, isInset = true)
    card.setContentPadding(18, 26, 18, 26)
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
    }
    card.addView(col, FrameLayout.LayoutParams(MP, WC))
    col.addView(plainPill("Unavailable", p.danger, p.dangerSoft))
    col.addView(t(title, 16f, p.ink, sansBold), llp(MP, WC, top = 10))
    col.addView(
        t(body, 13f, p.inkSecondary).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dpi(2).toFloat(), 1f)
        },
        llp(MP, WC, top = 6),
    )
    val btn = NeuButton(this, buttonLabel, p, BtnStyle.PRIMARY, 46, 15f, textScale = prefs.textScale) { onClick() }
    col.addView(btn, llp(MP, WC, top = 16).apply { width = dpi(200) })
    return card
}

private fun MailboxActivity.detailRow(label: String, value: String): View {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.TOP
    }
    row.addView(t(label, 12f, p.inkMuted), LinearLayout.LayoutParams(dpi(84), WC))
    row.addView(
        t(value, 11.5f, p.inkSecondary, monoNormal).apply {
            setLineSpacing(dpi(2).toFloat(), 1f)
        },
        LinearLayout.LayoutParams(0, WC, 1f),
    )
    return row
}

// ================================================================== SETTINGS

private fun MailboxActivity.settingsCard(): Pair<NeuBox, LinearLayout> {
    val p = palette
    val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 20f, shadowDp = 3.5f)
    card.setContentPadding(16, 14, 16, 14)
    val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    card.addView(c, FrameLayout.LayoutParams(MP, WC))
    return card to c
}

internal fun MailboxActivity.switchCard(
    title: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
): View {
    val p = palette
    val (card, c) = settingsCard()
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    c.addView(row, FrameLayout.LayoutParams(MP, WC))
    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(t(title, 14f, p.ink, sansBold))
    texts.addView(
        t(desc, 12f, p.inkMuted).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 3),
    )
    row.addView(texts, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(10) })
    val sw = NeuSwitch(this, mailSwitchColors(), checked, prefs.reducedMotion) { v -> onChange(v) }
    row.addView(sw, LinearLayout.LayoutParams(dpi(50), dpi(28)))
    return card
}

internal fun MailboxActivity.stepperRow(
    title: String,
    desc: String,
    valueText: String,
    decDesc: String,
    incDesc: String,
    onDec: () -> Unit,
    onInc: () -> Unit,
): View {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(t(title, 13.5f, p.ink, sansBold))
    texts.addView(t(desc, 11.5f, p.inkMuted), llp(MP, WC, top = 2))
    row.addView(texts, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(8) })
    val dec = t("−", 20f, p.ink, sansBold).apply {
        gravity = Gravity.CENTER
        setPadding(dpi(8), dpi(4), dpi(8), dpi(4))
        background = selectableBackground()
        isClickable = true
        isFocusable = true
        contentDescription = decDesc
        setOnClickListener { onDec() }
    }
    val inc = t("+", 20f, p.ink, sansBold).apply {
        gravity = Gravity.CENTER
        setPadding(dpi(8), dpi(4), dpi(8), dpi(4))
        background = selectableBackground()
        isClickable = true
        isFocusable = true
        contentDescription = incDesc
        setOnClickListener { onInc() }
    }
    row.addView(dec, LinearLayout.LayoutParams(dpi(36), dpi(36)))
    row.addView(
        t(valueText, 13f, p.ink, monoBold).apply {
            gravity = Gravity.CENTER
            minWidth = dpi(50)
        },
        LinearLayout.LayoutParams(WC, WC),
    )
    row.addView(inc, LinearLayout.LayoutParams(dpi(36), dpi(36)))
    return row
}

internal fun MailboxActivity.renderSettings(col: LinearLayout) {
    val p = palette
    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val back = NeuIconButton(
        this, p, R.drawable.ic_back, "Back to Mailbox", 42, 19,
        fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3.5f,
    ) {
        screen = "mailbox"
        render()
    }
    top.addView(back, LinearLayout.LayoutParams(dpi(42), dpi(42)))
    top.addView(
        t("Mail settings", 19f, p.ink, sansBold),
        LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(10) },
    )
    top.addView(
        chipView("Setup", false, "Open setup wizard") {
            startSetup(if (config.host.isBlank()) 1 else 3)
        },
        LinearLayout.LayoutParams(WC, WC),
    )
    col.addView(top, llp(MP, WC))
    col.addView(
        t("Read-only IMAP capture · all data stays on this phone", 11.5f, p.inkMuted),
        llp(MP, WC, top = 4),
    )

    col.addView(
        switchCard(
            "Enable mail capture",
            "Read-only IMAP capture for @duck.com aliases",
            config.enabled,
        ) { v ->
            config = config.copy(enabled = v)
            if (persistConfig()) {
                toast(if (v) "Mail capture enabled" else "Mail capture paused")
                render()
            }
        },
        llp(MP, WC, top = 12),
    )
    col.addView(
        switchCard(
            "Show OTP codes in mail list",
            "Extracted on-device from sender, subject and body; nothing is sent anywhere.",
            config.showOtpInList,
        ) { v ->
            config = config.copy(showOtpInList = v)
            if (persistConfig()) {
                toast(if (v) "OTP codes shown in mail list" else "OTP codes hidden from mail list")
                render()
            }
        },
        llp(MP, WC, top = 10),
    )

    // Connected inbox card.
    val provider = mailProvider(config.provider)
    val hasServer = config.host.isNotBlank() && config.username.isNotBlank()
    val creds = runCatching { graph.mailCredentials.load(poolId) }.getOrNull()
    val (connCard, cc) = settingsCard()
    val connRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val connTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    connTexts.addView(t("Connected inbox · ${provider.name}", 14f, p.ink, sansBold))
    connTexts.addView(
        uMax(t(config.username.ifBlank { "Not configured" }, 11.5f, p.inkMuted, monoNormal), 1),
        llp(MP, WC, top = 2),
    )
    connTexts.addView(
        uMax(t(if (hasServer) "${config.host}:${config.port} (${config.security})" else "No server configured", 11f, p.inkMuted, monoNormal), 1),
        llp(MP, WC, top = 2),
    )
    connTexts.addView(
        uMax(t("Proxy: ${NetProxyConfig.active()?.label ?: "Direct"}", 11f, p.inkMuted, monoNormal), 1),
        llp(MP, WC, top = 2),
    )
    connRow.addView(connTexts, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(8) })
    val statusPill = when {
        !hasServer -> plainPill("Not set up", p.warn, p.warnSoft)
        creds != null -> plainPill("Saved securely", p.ok, p.okSoft)
        else -> plainPill("Password needed", p.warn, p.warnSoft)
    }
    connRow.addView(statusPill, LinearLayout.LayoutParams(WC, WC))
    cc.addView(connRow)
    val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val testBtn = NeuButton(
        this, if (testingSettings) "Testing…" else "Test", p, BtnStyle.SECONDARY, 42, 12.5f,
        textScale = prefs.textScale,
    ) { runSettingsTest() }
    testBtn.isEnabled = !testingSettings && creds != null && hasServer
    val editBtn = NeuButton(this, "Edit", p, BtnStyle.SECONDARY, 42, 12.5f, textScale = prefs.textScale) {
        startSetup(3)
    }
    val removeBtn = NeuButton(this, "Remove", p, BtnStyle.DANGER, 42, 12.5f, textScale = prefs.textScale) {
        showRemoveCaptureDialog()
    }
    btnRow.addView(testBtn, LinearLayout.LayoutParams(0, dpi(42), 1f))
    btnRow.addView(editBtn, LinearLayout.LayoutParams(0, dpi(42), 1f).apply { marginStart = dpi(6) })
    btnRow.addView(removeBtn, LinearLayout.LayoutParams(0, dpi(42), 1f).apply { marginStart = dpi(6) })
    cc.addView(btnRow, llp(MP, WC, top = 12))
    col.addView(connCard, llp(MP, WC, top = 10))

    // Aliases & folders.
    val (afCard, afc) = settingsCard()
    val afRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val afTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    afTexts.addView(t("Aliases & folders", 14f, p.ink, sansBold))
    val aliasSummary = if (config.selectedAliases.isEmpty()) {
        "No aliases selected"
    } else {
        config.selectedAliases.joinToString(", ") { it.substringBefore('@') }
    }
    afTexts.addView(
        uMax(t(aliasSummary, 12f, p.inkSecondary), 2),
        llp(MP, WC, top = 2),
    )
    afTexts.addView(
        uMax(t("Folders: ${config.resolvedFolders().joinToString(", ")}", 11.5f, p.inkMuted), 2),
        llp(MP, WC, top = 2),
    )
    afRow.addView(afTexts, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(8) })
    afRow.addView(chipView("Edit", false, "Edit aliases and folders") { startSetup(5) }, LinearLayout.LayoutParams(WC, WC))
    afc.addView(afRow)
    col.addView(afCard, llp(MP, WC, top = 10))

    // Retention & deletion.
    val (retCard, rc) = settingsCard()
    rc.addView(
        stepperRow(
            "Retention days",
            "Auto-expire cached mail after (1–90 days)",
            "${config.retentionDays} d",
            "Decrease retention days",
            "Increase retention days",
            {
                val next = (config.retentionDays - 1).coerceIn(1, 90)
                if (next != config.retentionDays) {
                    config = config.copy(retentionDays = next)
                    if (persistConfig()) render()
                }
            },
            {
                val next = (config.retentionDays + 1).coerceIn(1, 90)
                if (next != config.retentionDays) {
                    config = config.copy(retentionDays = next)
                    if (persistConfig()) render()
                }
            },
        ),
    )
    rc.addView(
        stepperRow(
            "Grace cooldown",
            "Hours before a cached copy is wiped (1–72 h)",
            "${config.cooldownHours} h",
            "Decrease grace cooldown",
            "Increase grace cooldown",
            {
                val next = if (config.cooldownHours <= 1) 1 else (config.cooldownHours - 6).coerceAtLeast(1)
                if (next != config.cooldownHours) {
                    config = config.copy(cooldownHours = next)
                    if (persistConfig()) render()
                }
            },
            {
                val next = (config.cooldownHours + 6).coerceAtMost(72)
                if (next != config.cooldownHours) {
                    config = config.copy(cooldownHours = next)
                    if (persistConfig()) render()
                }
            },
        ),
        llp(MP, WC, top = 10),
    )
    rc.addView(
        t(
            "Delete scope: stored copy only. DuckMail never deletes, moves, flags or marks messages on your IMAP server.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 12),
    )
    col.addView(retCard, llp(MP, WC, top = 10))

    // Local storage.
    val (stCard, sc) = settingsCard()
    sc.addView(t("Local storage", 14f, p.ink, sansBold))
    val estimated = mails.sumOf { (it.body.length + it.subject.length + it.preview.length).toLong() * 2L }
    val storageSummary = "${mails.size} cached ${if (mails.size == 1) "message" else "messages"} · ~${formatBytes(estimated.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())}"
    sc.addView(t(storageSummary, 12f, p.inkSecondary, monoNormal), llp(MP, WC, top = 4))
    sc.addView(
        t(
            "Cached messages expire after ${config.retentionDays} days plus a ${config.cooldownHours}h grace period. Kept messages stay until you delete them.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 6),
    )
    val storeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val clearBtn = NeuButton(this, "Clear cached mail", p, BtnStyle.SECONDARY, 42, 12.5f, textScale = prefs.textScale) {
        showClearCacheDialog()
    }
    val resetBtn = NeuButton(this, "Reset sync state", p, BtnStyle.SECONDARY, 42, 12.5f, textScale = prefs.textScale) {
        graph.mailStore.clearScanState(poolId)
        toast("Sync cursors reset — next refresh rescans recent mail")
    }
    storeRow.addView(clearBtn, LinearLayout.LayoutParams(0, dpi(42), 1f))
    storeRow.addView(resetBtn, LinearLayout.LayoutParams(0, dpi(42), 1f).apply { marginStart = dpi(6) })
    sc.addView(storeRow, llp(MP, WC, top = 10))
    col.addView(stCard, llp(MP, WC, top = 10))

    // Sync & privacy.
    val (infoCard, ic) = settingsCard()
    ic.addView(t("Sync & privacy", 14f, p.ink, sansBold))
    val lastStatus = graph.mailStore.lastSyncStatus(poolId)
    ic.addView(
        t(
            "Last sync: ${relativeTime(graph.mailStore.lastSyncAt(poolId))}" +
                if (lastStatus.isNotBlank()) "\n$lastStatus" else "",
            12f, p.inkSecondary,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 4),
    )
    ic.addView(
        t(
            "Sync runs only when you open Mailbox or tap Refresh. There is no background worker and no notification service. Mail is fetched read-only with EXAMINE and BODY.PEEK; replies, forwarding, compose and drafts are disabled.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 8),
    )
    col.addView(infoCard, llp(MP, WC, top = 10))
}

internal fun MailboxActivity.runSettingsTest() {
    if (testingSettings) return
    val creds = runCatching { graph.mailCredentials.load(poolId) }.getOrNull()
    if (creds == null) {
        toast("Add an app password in Setup first")
        return
    }
    testingSettings = true
    render()
    graph.mailbox.testConnection(poolId, creds, prefs.httpProxy) { res ->
        testingSettings = false
        if (!alive) return@testConnection
        if (screen == "settings") render()
        showMailDialog("Connection test") { c, dlg ->
            c.addView(
                plainPill(
                    if (res.ok) "Connected" else "Failed",
                    if (res.ok) palette.ok else palette.danger,
                    if (res.ok) palette.okSoft else palette.dangerSoft,
                ),
                llp(MP, WC, top = 10),
            )
            addDialogBody(c, res.message)
            val ok = NeuButton(this, "OK", palette, BtnStyle.PRIMARY, 48, 16f, textScale = prefs.textScale) {
                dlg.dismiss()
            }
            c.addView(ok, llp(MP, dpi(48), top = 16))
        }
    }
}
