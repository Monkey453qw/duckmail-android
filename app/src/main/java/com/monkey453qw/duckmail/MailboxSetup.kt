package com.monkey453qw.duckmail

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar

private const val SETUP_STEP_COUNT = 7

private val SETUP_TITLES = listOf(
    "Welcome to Mailbox",
    "Choose Provider",
    "Server Details",
    "Test Connection",
    "Aliases & Folders",
    "Retention & Privacy",
    "Ready to Sync",
)

private fun MailboxActivity.setupLabel(text: String): View =
    t(text, 11.5f, palette.inkMuted, sansBold).apply { letterSpacing = 0.06f }

private fun MailboxActivity.setupBody(text: String, top: Int = 8): View =
    t(text, 13.5f, palette.inkSecondary).apply {
        setLineSpacing(dpi(2.5).toFloat(), 1f)
    }.also { it.setPadding(0, dpi(top), 0, 0) }

internal fun MailboxActivity.startSetup(step: Int) {
    if (screen != "setup") setupReturnScreen = screen
    config = runCatching { graph.mailStore.loadConfig(poolId) }.getOrDefault(config)
    if (config.knownAliases.isEmpty() && config.selectedAliases.isEmpty() && !config.wizardDone) {
        val addresses = runCatching { graph.store.loadEntries(poolId) }
            .getOrNull().orEmpty().map { it.address }.distinct()
        if (addresses.isNotEmpty()) config = config.copy(selectedAliases = addresses)
    }
    val prov = mailProvider(config.provider)
    setupProvider = config.provider
    draftHost = config.host.ifBlank { prov.host }
    draftPort = (if (config.host.isBlank()) prov.port else config.port).toString()
    draftSecurity = if (config.host.isBlank()) prov.security else config.security
    draftProxy = prefs.httpProxy
    draftUsername = config.username
    draftPassword = runCatching { graph.mailCredentials.load(poolId)?.password }.getOrNull().orEmpty()
    setupShowPass = false
    setupError = ""
    setupTestResult = null
    testingSetup = false
    setupTestSeq++
    setupStep = step.coerceIn(1, SETUP_STEP_COUNT)
    screen = "setup"
    render()
}

internal fun MailboxActivity.closeSetup() {
    setupTestSeq++
    testingSetup = false
    setupError = ""
    setupTestResult = null
    reloadData()
    screen = if (setupReturnScreen == "settings") "settings" else "mailbox"
    render()
}

internal fun MailboxActivity.setupBack() {
    if (testingSetup) {
        setupTestSeq++
        testingSetup = false
    }
    setupError = ""
    if (setupStep > 1) {
        setupStep -= 1
        render()
    } else {
        closeSetup()
    }
}

internal fun MailboxActivity.setupNext() {
    setupError = ""
    when (setupStep) {
        1 -> { setupStep = 2; render() }
        2 -> { setupStep = 3; render() }
        3 -> {
            val err = validateSetupDraft()
            if (err != null) {
                setupError = err
            } else {
                setupStep = 4
            }
            render()
        }
        4 -> {
            setupStep = 5
            render()
        }
        5 -> {
            val err = validateSetupSelection()
            if (err != null) {
                setupError = err
                render()
            } else {
                setupStep = 6
                render()
            }
        }
        6 -> saveSetupAndSync()
        7 -> finishSetupOpenMailbox()
    }
}

private fun MailboxActivity.validateSetupDraft(): String? {
    val host = draftHost.trim()
    if (host.isEmpty()) return "Enter your IMAP host name."
    if (host.any { it.isWhitespace() || it == '\r' || it == '\n' }) {
        return "IMAP host must not contain spaces."
    }
    val port = draftPort.trim().toIntOrNull()
    if (port == null || port !in 1..65535) return "Enter a valid port (993 for TLS or 143 for STARTTLS)."
    if (draftSecurity != "TLS" && draftSecurity != "STARTTLS") return "Choose TLS or STARTTLS."
    if (draftProxy.trim().isNotEmpty() && NetProxyConfig.parse(draftProxy) == null) {
        return "Enter the HTTP proxy as host:port, for example 192.168.49.1:8282."
    }
    if (draftUsername.trim().isEmpty()) return "Enter your inbox username or email."
    if (draftPassword.isEmpty()) return "Enter your app password."
    return null
}

private fun MailboxActivity.validateSetupSelection(): String? {
    val addresses = runCatching { graph.store.loadEntries(poolId) }
        .getOrNull().orEmpty().map { it.address }.toSet()
    if (config.selectedAliases.none { it in addresses }) {
        return "Select at least one @duck.com alias to capture mail for."
    }
    if (config.folders.isEmpty()) return "Choose at least one folder to scan."
    if ("Custom" in config.folders && config.customFolder.trim().isEmpty()) {
        return "Enter the custom IMAP folder name."
    }
    return null
}

internal fun MailboxActivity.runSetupTest() {
    val err = validateSetupDraft()
    if (err != null) {
        setupError = err
        setupTestResult = null
        render()
        return
    }
    testingSetup = true
    setupError = ""
    setupTestResult = null
    val seq = ++setupTestSeq
    val creds = MailCredentials(
        host = draftHost.trim(),
        port = draftPort.trim().toIntOrNull() ?: 993,
        security = draftSecurity,
        username = draftUsername.trim(),
        password = draftPassword,
    )
    render()
    graph.mailbox.testConnection(poolId, creds, draftProxy.trim()) { res ->
        if (seq != setupTestSeq) return@testConnection
        testingSetup = false
        setupTestResult = res
        setupError = if (res.ok) "" else res.message
        if (alive && screen == "setup") render()
    }
}

private fun MailboxActivity.saveSetupAndSync() {
    val err = validateSetupDraft() ?: validateSetupSelection()
    if (err != null) {
        setupError = err
        render()
        return
    }
    val addresses = runCatching { graph.store.loadEntries(poolId) }
        .getOrNull().orEmpty().map { it.address }.distinct()
    val selected = config.selectedAliases.filter { it in addresses }.distinct()
    val port = draftPort.trim().toIntOrNull() ?: 993
    val cfg = config.copy(
        provider = setupProvider,
        host = draftHost.trim(),
        port = port,
        security = draftSecurity,
        username = draftUsername.trim(),
        selectedAliases = selected,
        knownAliases = addresses,
        folders = config.folders.ifEmpty { listOf("INBOX") },
        customFolder = config.customFolder.trim(),
        wizardDone = true,
    )
    val creds = MailCredentials(
        host = cfg.host,
        port = cfg.port,
        security = cfg.security,
        username = cfg.username,
        password = draftPassword,
    )
    prefs.httpProxy = draftProxy.trim()
    if (!runCatching { graph.mailCredentials.save(poolId, creds) }.getOrDefault(false)) {
        setupError = "Couldn't store the app password securely in Android Keystore. Try again."
        render()
        return
    }
    if (!runCatching { graph.mailStore.saveConfig(poolId, cfg) }.getOrDefault(false)) {
        setupError = "Couldn't save mail settings on this phone. Try again."
        render()
        return
    }
    config = cfg
    setupError = ""
    setupTestResult = null
    setupTestSeq++
    testingSetup = false
    setupStep = 7
    val canSync = cfg.enabled
    if (canSync && !graph.mailbox.syncing) {
        syncState = MailSyncState.Syncing
        graph.mailbox.sync(poolId)
    }
    render()
}

internal fun MailboxActivity.startInitialSync() {
    if (!config.enabled) {
        toast("Enable mail capture in Mail settings first")
        return
    }
    if (graph.mailbox.syncing) return
    setupError = ""
    syncState = MailSyncState.Syncing
    graph.mailbox.sync(poolId)
    if (alive && screen == "setup") render()
}

internal fun MailboxActivity.finishSetupOpenMailbox() {
    config = runCatching { graph.mailStore.loadConfig(poolId) }.getOrDefault(config)
    refreshMailsOnly()
    activeMailId = null
    setupError = ""
    screen = "mailbox"
    render()
}

// ---------------------------------------------------------------- setup UI

private fun MailboxActivity.buildSetupTopBar(): View {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val back = NeuIconButton(
        this, p, R.drawable.ic_back, "Back in setup", 42, 19,
        fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3.5f,
    ) { setupBack() }
    row.addView(back, LinearLayout.LayoutParams(dpi(42), dpi(42)))
    val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val title = SETUP_TITLES.getOrElse(setupStep - 1) { "Mailbox Setup" }
    titles.addView(t(title, 17.5f, p.ink, sansBold))
    titles.addView(
        t("Step $setupStep of $SETUP_STEP_COUNT · Read-only IMAP", 11.5f, p.inkMuted),
        llp(MP, WC, top = 2),
    )
    row.addView(
        titles,
        LinearLayout.LayoutParams(0, WC, 1f).apply {
            marginStart = dpi(10)
            marginEnd = dpi(6)
        },
    )
    row.addView(
        plainPill("Read-only", p.accentText, p.accentSoft, p.accentBorder),
        LinearLayout.LayoutParams(WC, WC),
    )
    return row
}

private fun MailboxActivity.setupStepDots(): View {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    for (i in 1..SETUP_STEP_COUNT) {
        val done = i < setupStep
        val current = i == setupStep
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    when {
                        current -> p.accent
                        done -> p.accentBright
                        else -> p.neuDark
                    },
                )
            }
            contentDescription = "Step $i"
        }
        row.addView(
            dot,
            LinearLayout.LayoutParams(0, dpi(if (current) 7 else 5), 1f).apply {
                marginEnd = if (i < SETUP_STEP_COUNT) dpi(4) else 0
            },
        )
    }
    return row
}

internal fun MailboxActivity.renderSetup(col: LinearLayout) {
    col.addView(buildSetupTopBar(), llp(MP, WC))
    col.addView(setupStepDots(), llp(MP, WC, top = 12))

    when (setupStep) {
        1 -> renderSetupWelcome(col)
        2 -> renderSetupProvider(col)
        3 -> renderSetupServer(col)
        4 -> renderSetupTest(col)
        5 -> renderSetupAliasesFolders(col)
        6 -> renderSetupRetention(col)
        else -> renderSetupReady(col)
    }

    if (setupError.isNotBlank()) {
        col.addView(
            mailBanner(
                Banner(setupError, Tone.ERROR, autoDismiss = false),
            ),
            llp(MP, WC, top = 12),
        )
    }

    col.addView(buildSetupFooter(), llp(MP, WC, top = 18))
}

private fun MailboxActivity.buildSetupFooter(): View {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    if (setupStep > 1) {
        val back = NeuButton(
            this, "Back", p, BtnStyle.SECONDARY, 52, 16f,
            textScale = prefs.textScale,
        ) { setupBack() }
        row.addView(back, LinearLayout.LayoutParams(0, dpi(52), 1f).apply { marginEnd = dpi(8) })
    }
    val label = when (setupStep) {
        1 -> "Continue"
        6 -> "Save & Start Sync"
        7 -> "Open Mailbox"
        else -> "Next"
    }
    val next = NeuButton(
        this, label, p, BtnStyle.PRIMARY, 52, 16f,
        textScale = prefs.textScale,
    ) { setupNext() }
    row.addView(next, LinearLayout.LayoutParams(0, dpi(52), 1f))
    return row
}

private fun MailboxActivity.setupCard(content: LinearLayout): NeuBox {
    val p = palette
    val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 20f, shadowDp = 3.5f)
    card.setContentPadding(16, 14, 16, 14)
    card.addView(content, android.widget.FrameLayout.LayoutParams(MP, WC))
    return card
}

private fun MailboxActivity.setupIntroCard(
    pill: String?,
    title: String,
    body: String,
    tone: Tone = Tone.INFO,
): NeuBox {
    val p = palette
    val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (pill != null) {
        val fg: Int
        val bg: Int
        when (tone) {
            Tone.OK -> { fg = p.ok; bg = p.okSoft }
            Tone.WARN -> { fg = p.warn; bg = p.warnSoft }
            Tone.ERROR -> { fg = p.danger; bg = p.dangerSoft }
            Tone.INFO -> { fg = p.accentText; bg = p.accentSoft }
        }
        c.addView(
            plainPill(pill, fg, bg, if (tone == Tone.INFO) p.accentBorder else 0),
            LinearLayout.LayoutParams(WC, WC),
        )
    }
    c.addView(
        t(title, 16f, p.ink, sansBold),
        llp(MP, WC, top = if (pill != null) 9 else 0),
    )
    c.addView(setupBody(body, 5), llp(MP, WC))
    return setupCard(c)
}

private fun MailboxActivity.renderSetupWelcome(col: LinearLayout) {
    val p = palette
    col.addView(
        setupIntroCard(
            "Read-only · Local-first",
            "Read forwarded @duck.com mail right inside DuckMail",
            "Connect your forwarding inbox over encrypted IMAP to capture messages sent to your " +
                "private Duck addresses. Each user connects their own inbox with their own app password.",
        ),
        llp(MP, WC, top = 14),
    )
    col.addView(
        setupIntroCard(
            null,
            "Strict read-only promise",
            "No Reply, Reply All, Forward, Compose, Send or Drafts. No action in DuckMail deletes, " +
                "moves, flags or marks messages on your IMAP server. DuckMail only reads mail and " +
                "organizes a copy stored on this phone.",
        ),
        llp(MP, WC, top = 10),
    )
    col.addView(
        setupIntroCard(
            null,
            "On-device privacy",
            "Your app password is encrypted with an Android Keystore key. Cached mail never leaves " +
                "this phone and auto-expires on your schedule. Nothing is sent to DuckMail or any third party.",
        ),
        llp(MP, WC, top = 10),
    )
    col.addView(
        setupIntroCard(
            null,
            "What you'll need",
            "Your forwarding inbox IMAP host, username and an app-specific password. Gmail, iCloud, " +
                "Outlook and Fastmail are supported, plus any standard IMAP server.",
        ),
        llp(MP, WC, top = 10),
    )
}

private fun MailboxActivity.providerCard(prov: MailboxProvider, selected: Boolean): View {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(t(prov.name, 14.5f, if (selected) p.accentText else p.ink, sansBold))
    val hostLine = if (prov.host.isBlank()) "Manual IMAP server" else "${prov.host}:${prov.port} · ${prov.security}"
    texts.addView(
        t(hostLine, 11.5f, if (selected) p.accentText else p.inkMuted, monoNormal),
        llp(MP, WC, top = 2),
    )
    row.addView(
        texts,
        LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(8) },
    )
    row.addView(
        plainPill(
            if (selected) "Selected" else "Choose",
            if (selected) p.accentText else p.inkSecondary,
            if (selected) p.bgSurface else p.bgBase,
            if (selected) p.accentBorder else 0,
        ),
        LinearLayout.LayoutParams(WC, WC),
    )
    val card = NeuBox(
        this,
        if (selected) p.accentSoft else p.bgSurface,
        p.neuLight, p.neuDark, 18f, shadowDp = 2.5f,
        isInset = true,
        strokeColor = if (selected) p.accentBorder else 0,
        strokeDp = if (selected) 1.2f else 0f,
        pressOverlay = true,
    )
    card.setContentPadding(14, 12, 14, 12)
    card.addView(row, android.widget.FrameLayout.LayoutParams(MP, WC))
    card.contentDescription = "Provider ${prov.name}"
    card.setOnClickListener {
        val changed = setupProvider != prov.id
        setupProvider = prov.id
        if (changed || draftHost.isBlank()) {
            draftHost = prov.host
            draftPort = prov.port.toString()
            draftSecurity = prov.security
        }
        setupTestResult = null
        setupTestSeq++
        testingSetup = false
        setupError = ""
        render()
    }
    return card
}

private fun MailboxActivity.renderSetupProvider(col: LinearLayout) {
    val p = palette
    col.addView(
        setupBody(
            "Select the inbox where DuckDuckGo forwards your @duck.com messages. " +
                "DuckMail connects directly to it read-only.",
            10,
        ),
        llp(MP, WC),
    )
    for (prov in MAILBOX_PROVIDERS) {
        col.addView(
            providerCard(prov, setupProvider == prov.id),
            llp(MP, WC, top = 10),
        )
    }
    val info = mailProvider(setupProvider)
    col.addView(
        mailBanner(Banner("${info.name} tip: ${info.tip}", Tone.INFO, autoDismiss = false)),
        llp(MP, WC, top = 12),
    )
    col.addView(
        t("Nothing is sent to DuckMail or any third party.", 11.5f, p.inkMuted),
        llp(MP, WC, top = 8),
    )
}

private fun MailboxActivity.onDraftChanged() {
    setupTestResult = null
    setupTestSeq++
    testingSetup = false
    setupError = ""
}

private fun MailboxActivity.bindDraft(et: EditText, onChange: (String) -> Unit) {
    et.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            onChange(s?.toString() ?: "")
            onDraftChanged()
        }
    })
}

private fun MailboxActivity.setupField(label: String, child: View, top: Int = 12): View {
    val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    c.addView(setupLabel(label), llp(MP, WC))
    c.addView(child, llp(MP, WC, top = 5))
    return c
}

private fun MailboxActivity.insetInputRow(child: View, heightDp: Int = 52, padH: Int = 13): View {
    val p = palette
    val box = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 16f, shadowDp = 3f, isInset = true)
    box.setContentPadding(padH, 3, padH, 3)
    box.minimumHeight = dpi(heightDp)
    box.addView(child, android.widget.FrameLayout.LayoutParams(MP, dpi(heightDp)))
    return box
}

private fun MailboxActivity.bindInput(
    hint: String,
    value: String,
    inputType: Int,
    mono: Boolean = false,
    onChange: (String) -> Unit,
): EditText {
    val et = mkEditText(hint, palette, inputType, 14f * prefs.textScale, mono = mono)
    et.setText(value)
    et.setSelection(et.text.length)
    bindDraft(et) { onChange(it) }
    return et
}

private fun MailboxActivity.renderSetupServer(col: LinearLayout) {
    val p = palette
    val info = mailProvider(setupProvider)
    col.addView(
        mailBanner(
            Banner(
                "Credentials stay encrypted in Android Keystore on this phone. Use an app-specific " +
                    "password, not your main account password.",
                Tone.INFO,
                autoDismiss = false,
            ),
        ),
        llp(MP, WC, top = 12),
    )

    val host = bindInput(
        "imap.example.com", draftHost, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
        mono = true,
    ) {
        draftHost = it
    }
    col.addView(
        setupField("IMAP host · ${info.name}", insetInputRow(host), top = 14),
        llp(MP, WC),
    )

    val port = bindInput(
        "993", draftPort, InputType.TYPE_CLASS_NUMBER, mono = true,
    ) {
        draftPort = it.filter { ch -> ch.isDigit() }.take(5)
    }
    port.filters = arrayOf(InputFilter.LengthFilter(5))
    val portRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    portRow.addView(setupLabel("Port"), llp(MP, WC))
    portRow.addView(insetInputRow(port, 48), llp(MP, WC, top = 5))

    val secCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    secCol.addView(setupLabel("Security"), llp(MP, WC))
    val seg = segmented(
        this,
        listOf("TLS", "STARTTLS"),
        if (draftSecurity == "STARTTLS") 1 else 0,
        p,
        prefs.textScale,
    ) { idx ->
        draftSecurity = if (idx == 0) "TLS" else "STARTTLS"
        if (draftSecurity == "TLS" && draftPort == "143") draftPort = "993"
        if (draftSecurity == "STARTTLS" && draftPort == "993") draftPort = "143"
        onDraftChanged()
        render()
    }
    secCol.addView(insetInputRow(seg, 48, 4), llp(MP, WC, top = 5))

    val pr = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.TOP
    }
    pr.addView(portRow, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(8) })
    pr.addView(secCol, LinearLayout.LayoutParams(0, WC, 1f))
    col.addView(pr, llp(MP, WC, top = 10))

    val proxy = bindInput(
        "192.168.49.1:8282", draftProxy, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
        mono = true,
    ) {
        draftProxy = it
    }
    col.addView(
        setupField("HTTP proxy (optional)", insetInputRow(proxy), top = 10),
        llp(MP, WC),
    )
    val detectedProxy = NetProxyConfig.system()
    col.addView(
        t(
            "Leave empty to use the proxy set in Android Wi-Fi settings" +
                (if (detectedProxy != null) " (now ${detectedProxy.label}). " else ". ") +
                "For NetShare use 192.168.49.1:8282.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 6),
    )

    val user = bindInput(
        "you@example.com", draftUsername, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
    ) {
        draftUsername = it
    }
    col.addView(
        setupField("Username / email", insetInputRow(user), top = 10),
        llp(MP, WC),
    )

    val passInputType = if (setupShowPass) {
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
    } else {
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }
    val pass = bindInput(
        "App password", draftPassword, passInputType, mono = true,
    ) {
        draftPassword = it
    }
    val passRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    passRow.addView(pass, LinearLayout.LayoutParams(0, MP, 1f))
    val eye = NeuIconButton(
        this, p, if (setupShowPass) R.drawable.ic_eye_off else R.drawable.ic_eye,
        if (setupShowPass) "Hide app password" else "Show app password", 38, 18,
        fill = p.bgBase, tint = p.inkSecondary, shadowDp = 2f,
    ) {
        setupShowPass = !setupShowPass
        setupError = ""
        render()
    }
    passRow.addView(eye, LinearLayout.LayoutParams(dpi(38), dpi(38)).apply { marginStart = dpi(4) })
    col.addView(
        setupField("App password", insetInputRow(passRow, 52, 8), top = 10),
        llp(MP, WC),
    )

    col.addView(
        t(
            "You can test the connection on the next step. Back keeps everything you've typed here.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 12),
    )
}

private fun MailboxActivity.renderSetupTest(col: LinearLayout) {
    val p = palette
    val host = draftHost.trim()
    val port = draftPort.trim()
    val sec = draftSecurity
    val user = draftUsername.trim()
    val credsReady = host.isNotEmpty() && user.isNotEmpty() && draftPassword.isNotEmpty()

    col.addView(
        setupBody(
            "DuckMail signs in over ${if (sec == "TLS") "TLS" else "STARTTLS"} and opens INBOX read-only " +
                "with EXAMINE. It never changes your mailbox.",
            12,
        ),
        llp(MP, WC),
    )

    // Connection details summary.
    val detailCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    detailCol.addView(t("Connection details", 14f, p.ink, sansBold))
    detailCol.addView(
        t("$host:$port · $sec", 12.5f, p.inkSecondary, monoNormal),
        llp(MP, WC, top = 5),
    )
    detailCol.addView(
        t("User: ${user.ifEmpty { "—" }}", 12f, p.inkMuted, monoNormal),
        llp(MP, WC, top = 3),
    )
    detailCol.addView(
        t("Proxy: ${NetProxyConfig.resolve(draftProxy)?.label ?: "Direct"}", 12f, p.inkMuted, monoNormal),
        llp(MP, WC, top = 3),
    )
    col.addView(setupCard(detailCol), llp(MP, WC, top = 12))

    when {
        testingSetup -> {
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val spin = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
                indeterminateTintList = android.content.res.ColorStateList.valueOf(p.accentText)
            }
            c.addView(spin, LinearLayout.LayoutParams(dpi(20), dpi(20)).apply { marginEnd = dpi(10) })
            c.addView(
                t("Testing connection…", 13.5f, p.inkSecondary, sansMedium),
                LinearLayout.LayoutParams(0, WC, 1f),
            )
            col.addView(setupCard(c), llp(MP, WC, top = 10))
        }
        setupTestResult?.ok == true -> {
            col.addView(
                mailBanner(
                    Banner(setupTestResult?.message ?: "Connected read-only.", Tone.OK, autoDismiss = false),
                ),
                llp(MP, WC, top = 10),
            )
        }
        setupTestResult != null -> {
            col.addView(
                mailBanner(
                    Banner(setupTestResult?.message ?: "Connection failed.", Tone.ERROR, autoDismiss = false),
                ),
                llp(MP, WC, top = 10),
            )
        }
        else -> {
            col.addView(
                mailBanner(
                    Banner(
                        "Not tested yet. Run a connection test now, or continue and test later in Mail settings.",
                        Tone.INFO,
                        autoDismiss = false,
                    ),
                ),
                llp(MP, WC, top = 10),
            )
        }
    }

    val testBtn = NeuButton(
        this,
        if (testingSetup) "Testing…" else "Run Connection Test",
        p, BtnStyle.PRIMARY, 50, 15.5f,
        iconRes = R.drawable.ic_shield,
        textScale = prefs.textScale,
    ) { runSetupTest() }
    testBtn.isEnabled = !testingSetup && credsReady
    col.addView(testBtn, llp(MP, dpi(50), top = 14))

    col.addView(
        t(
            "The test only checks that your server accepts the sign-in and read-only INBOX access. " +
                "It does not download mail or modify anything.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 10),
    )
}

private fun MailboxActivity.selectableRow(
    selected: Boolean,
    title: String,
    desc: String,
    titleMono: Boolean = false,
    onClick: () -> Unit,
): View {
    val p = palette
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    row.addView(
        plainPill(
            if (selected) "✓" else "○",
            if (selected) p.accentText else p.inkMuted,
            if (selected) p.bgSurface else p.bgBase,
            if (selected) p.accentBorder else 0,
        ),
        LinearLayout.LayoutParams(dpi(34), dpi(34)).apply { marginEnd = dpi(10) },
    )
    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    texts.addView(
        t(title, 13.5f, p.ink, if (titleMono) monoBold else sansBold).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        },
    )
    if (desc.isNotBlank()) {
        texts.addView(
            t(desc, 11.5f, p.inkMuted).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dpi(1.5).toFloat(), 1f)
            },
            llp(MP, WC, top = 2),
        )
    }
    row.addView(texts, LinearLayout.LayoutParams(0, WC, 1f))
    val card = NeuBox(
        this,
        if (selected) p.accentSoft else p.bgSurface,
        p.neuLight, p.neuDark, 18f, shadowDp = 2.5f,
        isInset = true,
        strokeColor = if (selected) p.accentBorder else 0,
        strokeDp = if (selected) 1.2f else 0f,
        pressOverlay = true,
    )
    card.setContentPadding(12, 10, 12, 10)
    card.addView(row, android.widget.FrameLayout.LayoutParams(MP, WC))
    card.isClickable = true
    card.isFocusable = true
    card.contentDescription = (if (selected) "Selected " else "Unselected ") + title
    card.setOnClickListener { onClick() }
    return card
}

private fun MailboxActivity.renderSetupAliasesFolders(col: LinearLayout) {
    val p = palette
    val entries = runCatching { graph.store.loadEntries(poolId) }.getOrNull().orEmpty()
    val addresses = entries.map { it.address }.distinct()
    val selectedSet = config.selectedAliases.toSet()

    col.addView(t("Capture mail sent to", 13.5f, p.ink, sansBold), llp(MP, WC, top = 14))
    col.addView(
        t(
            "Pick the @duck.com aliases DuckMail should look for in your forwarding inbox.",
            12f, p.inkMuted,
        ),
        llp(MP, WC, top = 3),
    )

    if (addresses.isEmpty()) {
        col.addView(
            mailBanner(
                Banner(
                    "No @duck.com aliases yet. Go back and create one on the main screen first.",
                    Tone.WARN, autoDismiss = false,
                ),
            ),
            llp(MP, WC, top = 10),
        )
    } else {
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        chipRow.addView(
            chipView("Select all", false, "Select all aliases") {
                config = config.copy(selectedAliases = addresses)
                setupError = ""
                render()
            },
            LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dpi(7) },
        )
        chipRow.addView(
            chipView("None", false, "Select no aliases") {
                config = config.copy(selectedAliases = emptyList())
                setupError = ""
                render()
            },
            LinearLayout.LayoutParams(WC, WC),
        )
        col.addView(chipRow, llp(MP, WC, top = 10))

        addresses.forEach { addr ->
            val note = entries.firstOrNull { it.address == addr }?.note.orEmpty()
            val selected = addr in selectedSet
            col.addView(
                selectableRow(
                    selected, addr,
                    if (note.isBlank()) "Tap to toggle capture" else note,
                    titleMono = true,
                ) {
                    val next = config.selectedAliases.toMutableSet()
                    if (!next.add(addr)) next.remove(addr)
                    config = config.copy(selectedAliases = next.toList())
                    setupError = ""
                    render()
                },
                llp(MP, WC, top = 8),
            )
        }
    }

    col.addView(
        switchCard(
            "Auto-capture new aliases",
            "Include newly created @duck.com addresses automatically the next time you refresh.",
            config.autoCaptureAliases,
        ) { v ->
            config = config.copy(autoCaptureAliases = v)
            render()
        },
        llp(MP, WC, top = 12),
    )

    col.addView(
        t("Folders to scan (read-only)", 13.5f, p.ink, sansBold),
        llp(MP, WC, top = 16),
    )
    col.addView(
        mailBanner(
            Banner(
                "Scanning both INBOX and All Mail can find the same message twice; DuckMail " +
                    "deduplicates copies that share a Message-ID.",
                Tone.WARN, autoDismiss = false,
            ),
        ),
        llp(MP, WC, top = 10),
    )
    val folderOptions = listOf(
        "INBOX" to "Primary incoming mail",
        "Spam" to "Check the junk folder for false positives",
        "All Mail" to "Also includes archived messages",
        "Custom" to "Specify a custom IMAP folder or label",
    )
    folderOptions.forEach { (key, desc) ->
        val selected = key in config.folders
        col.addView(
            selectableRow(selected, key, desc) {
                val next = config.folders.toMutableList()
                if (key in next) next.remove(key) else next.add(key)
                config = config.copy(folders = next)
                setupError = ""
                render()
            },
            llp(MP, WC, top = 8),
        )
    }
    if ("Custom" in config.folders) {
        val custom = bindInput(
            "Folder name e.g. DuckMail", config.customFolder,
            InputType.TYPE_CLASS_TEXT,
        ) {
            config = config.copy(customFolder = it)
        }
        col.addView(
            setupField("Custom folder name", insetInputRow(custom), top = 10),
            llp(MP, WC),
        )
    }
    col.addView(
        t(
            "Folders are opened with EXAMINE only. DuckMail never moves, deletes or marks messages in them.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 10),
    )
}

private fun MailboxActivity.renderSetupRetention(col: LinearLayout) {
    val p = palette
    col.addView(
        setupBody(
            "Choose how long cached copies stay on this phone. These limits apply only to local " +
                "storage; your real inbox is never touched.",
            12,
        ),
        llp(MP, WC),
    )

    val stepCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    stepCard.addView(
        stepperRow(
            "Retention days",
            "Auto-expire cached mail after 1–90 days",
            "${config.retentionDays} d",
            "Decrease retention days",
            "Increase retention days",
            {
                val next = (config.retentionDays - 1).coerceIn(1, 90)
                if (next != config.retentionDays) {
                    config = config.copy(retentionDays = next)
                    render()
                }
            },
            {
                val next = (config.retentionDays + 1).coerceIn(1, 90)
                if (next != config.retentionDays) {
                    config = config.copy(retentionDays = next)
                    render()
                }
            },
        ),
    )
    stepCard.addView(
        stepperRow(
            "Grace cooldown",
            "Extra hours at the end of an expiry warning (1–72 h)",
            "${config.cooldownHours} h",
            "Decrease grace cooldown",
            "Increase grace cooldown",
            {
                val next = if (config.cooldownHours <= 1) 1 else (config.cooldownHours - 6).coerceAtLeast(1)
                if (next != config.cooldownHours) {
                    config = config.copy(cooldownHours = next)
                    render()
                }
            },
            {
                val next = (config.cooldownHours + 6).coerceAtMost(72)
                if (next != config.cooldownHours) {
                    config = config.copy(cooldownHours = next)
                    render()
                }
            },
        ),
        llp(MP, WC, top = 12),
    )
    col.addView(setupCard(stepCard), llp(MP, WC, top = 14))

    col.addView(
        mailBanner(
            Banner(
                "Delete scope is stored copy only. DuckMail has no option to delete, move, flag or " +
                    "expire messages on your IMAP server.",
                Tone.INFO, autoDismiss = false,
            ),
        ),
        llp(MP, WC, top = 12),
    )

    col.addView(
        switchCard(
            "Enable mail capture",
            "Read-only IMAP capture for your selected @duck.com aliases",
            config.enabled,
        ) { v ->
            config = config.copy(enabled = v)
            render()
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
            render()
        },
        llp(MP, WC, top = 10),
    )

    val note = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    note.addView(t("Sync & privacy", 13.5f, p.ink, sansBold))
    note.addView(
        setupBody(
            "Sync runs only when you open Mailbox or tap Refresh. There is no background worker and " +
                "no notification service. Mail is read with EXAMINE and BODY.PEEK; replies, forwarding, " +
                "compose, send and drafts are disabled.",
            5,
        ),
    )
    col.addView(setupCard(note), llp(MP, WC, top = 12))
}

private fun MailboxActivity.renderSetupReady(col: LinearLayout) {
    val p = palette
    val prov = mailProvider(config.provider)
    val syncing = graph.mailbox.syncing || syncState is MailSyncState.Syncing

    col.addView(
        setupIntroCard(
            if (config.enabled) "Setup complete" else "Setup complete · capture paused",
            "Your read-only Mailbox is ready",
            "Mail is fetched directly from your inbox over encrypted IMAP and cached on this phone only. " +
                "You can open Mailbox now; initial sync continues in the background while the app is open.",
            tone = Tone.OK,
        ),
        llp(MP, WC, top = 14),
    )

    // Setup summary.
    val summary = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    summary.addView(t("Summary", 13.5f, p.ink, sansBold))
    fun row(label: String, value: String) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        r.addView(t(label, 12f, p.inkMuted), LinearLayout.LayoutParams(dpi(96), WC))
        r.addView(
            t(value, 12f, p.inkSecondary, monoNormal).apply {
                setLineSpacing(dpi(1.5).toFloat(), 1f)
            },
            LinearLayout.LayoutParams(0, WC, 1f),
        )
        summary.addView(r, llp(MP, WC, top = 7))
    }
    row("Provider", prov.name)
    row("Server", "${config.host}:${config.port} · ${config.security}")
    row("Username", config.username)
    row("Aliases", config.selectedAliases.joinToString(", ") { it.substringBefore('@') }.ifBlank { "None" })
    row("Folders", config.resolvedFolders().joinToString(", "))
    row("Retention", "${config.retentionDays} days + ${config.cooldownHours}h grace")
    row("Capture", if (config.enabled) "Enabled" else "Paused")
    col.addView(setupCard(summary), llp(MP, WC, top = 12))

    when {
        !config.enabled -> {
            col.addView(
                mailBanner(
                    Banner(
                        "Mail capture is paused. Enable it in Mail settings whenever you want to sync.",
                        Tone.INFO, autoDismiss = false,
                    ),
                ),
                llp(MP, WC, top = 12),
            )
        }
        syncing -> {
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val spin = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
                indeterminateTintList = android.content.res.ColorStateList.valueOf(p.accentText)
            }
            c.addView(spin, LinearLayout.LayoutParams(dpi(20), dpi(20)).apply { marginEnd = dpi(10) })
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(t("Scanning selected folders read-only…", 13f, p.ink, sansMedium))
            texts.addView(
                t("Fetching headers first, then full messages only for your selected aliases.", 11.5f, p.inkMuted),
                llp(MP, WC, top = 2),
            )
            c.addView(texts, LinearLayout.LayoutParams(0, WC, 1f))
            col.addView(setupCard(c), llp(MP, WC, top = 12))
        }
        syncState is MailSyncState.Success -> {
            val s = syncState as MailSyncState.Success
            val warn = if (s.warnings.isNotEmpty()) {
                "\nWarnings: ${s.warnings.joinToString("; ")}"
            } else {
                ""
            }
            col.addView(
                mailBanner(
                    Banner(
                        "Initial sync complete · ${s.newCount} new · ${s.total} cached$warn",
                        if (s.warnings.isEmpty()) Tone.OK else Tone.WARN,
                        autoDismiss = false,
                    ),
                ),
                llp(MP, WC, top = 12),
            )
        }
        syncState is MailSyncState.Error -> {
            col.addView(
                mailBanner(
                    Banner(
                        (syncState as MailSyncState.Error).message,
                        Tone.ERROR,
                        autoDismiss = false,
                    ),
                ),
                llp(MP, WC, top = 12),
            )
        }
        else -> {
            col.addView(
                mailBanner(
                    Banner("Initial sync hasn't run yet.", Tone.INFO, autoDismiss = false),
                ),
                llp(MP, WC, top = 12),
            )
        }
    }

    if (config.enabled && !syncing) {
        val retry = NeuButton(
            this, "Retry initial sync", p, BtnStyle.SECONDARY, 48, 15f,
            iconRes = R.drawable.ic_refresh, textScale = prefs.textScale,
        ) { startInitialSync() }
        col.addView(retry, llp(MP, dpi(48), top = 12))
    }
    col.addView(
        t(
            "Nothing is deleted, moved, flagged or marked on your IMAP server. You can change " +
                "servers, folders or retention any time in Mail settings.",
            11.5f, p.inkMuted,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
        llp(MP, WC, top = 12),
    )
}
