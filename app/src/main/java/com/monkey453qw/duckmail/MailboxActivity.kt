package com.monkey453qw.duckmail

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.view.WindowInsetsController
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/**
 * Native read-only mailbox UI. Strictly read-only: there are no reply, reply-all, forward,
 * compose, send or draft actions, and no action ever deletes, flags, moves or marks mail on
 * the IMAP server. Everything here operates on the local on-device cache only.
 */
class MailboxActivity : Activity() {

    internal lateinit var graph: AppGraph
    internal lateinit var prefs: Prefs
    internal lateinit var palette: Palette
    internal lateinit var poolId: String

    private var root: FrameLayout? = null
    private var contentLayer: FrameLayout? = null
    internal var scroll: ScrollView? = null
    internal var alive: Boolean = false

    internal var config: MailboxConfig = MailboxConfig()
    internal var mails: MutableList<MailMessage> = mutableListOf()
    internal var screen: String = "mailbox"
    internal var aliasFilter: String = "all"
    internal var tabFilter: String = "all"
    internal var searchQuery: String = ""
    internal var activeMailId: String? = null
    internal var listHost: LinearLayout? = null
    internal var syncState: MailSyncState = MailSyncState.Idle
    internal var suppressClickUntil: Long = 0L

    internal var banner: Banner? = null
    internal var bannerCounter: Int = 0

    internal var setupStep: Int = 1
    internal var setupReturnScreen: String = "mailbox"
    internal var setupProvider: String = "gmail"
    internal var draftHost: String = ""
    internal var draftPort: String = "993"
    internal var draftSecurity: String = "TLS"
    internal var draftProxy: String = ""
    internal var draftUsername: String = ""
    internal var draftPassword: String = ""
    internal var setupShowPass: Boolean = false
    internal var setupError: String = ""
    internal var testingSetup: Boolean = false
    internal var setupTestResult: ConnectionTestResult? = null
    internal var testingSettings: Boolean = false
    internal var setupTestSeq: Int = 0

    private var syncListener: ((MailSyncState) -> Unit)? = null
    private val bannerDismissRunnable = Runnable {
        val b = banner ?: return@Runnable
        if (b.autoDismiss) {
            banner = null
            if (alive && screen == "mailbox") render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DuckMailApp
        graph = app.graph
        prefs = graph.prefs
        palette = Palette.of(prefs.theme == "dark", prefs.highContrast)
        poolId = intent.getStringExtra(EXTRA_POOL_ID)?.takeIf { it.isNotBlank() }
            ?: prefs.lastPoolId?.takeIf { it.isNotBlank() }
            ?: "local"
        aliasFilter = intent.getStringExtra(EXTRA_ALIAS)?.takeIf { it.isNotBlank() } ?: "all"
        if (savedInstanceState != null) {
            screen = savedInstanceState.getString(KEY_SCREEN, "mailbox")
            activeMailId = savedInstanceState.getString(KEY_ACTIVE)
            aliasFilter = savedInstanceState.getString(KEY_ALIAS, aliasFilter) ?: aliasFilter
            tabFilter = savedInstanceState.getString(KEY_TAB, "all") ?: "all"
            searchQuery = savedInstanceState.getString(KEY_QUERY, "") ?: ""
            setupStep = savedInstanceState.getInt(KEY_STEP, 1)
        }
        alive = true
        root = FrameLayout(this)
        contentLayer = FrameLayout(this)
        root?.addView(contentLayer, FrameLayout.LayoutParams(MP, MP))
        setContentView(root)
        applyPalette()
        reloadData()
        if (screen == "reader" && mails.none { it.id == activeMailId }) {
            screen = "mailbox"
            activeMailId = null
        }
        render()
        val listener: (MailSyncState) -> Unit = { state ->
            if (alive && !isFinishing && !isDestroyed) onSyncState(state)
        }
        syncListener = listener
        graph.mailbox.attach(listener)
        if (savedInstanceState == null && screen == "mailbox") {
            if (!config.wizardDone && config.host.isBlank()) {
                startSetup(1)
            } else {
                maybeAutoSync()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        alive = true
        if (::prefs.isInitialized) {
            val fresh = Palette.of(prefs.theme == "dark", prefs.highContrast)
            if (fresh != palette) {
                palette = fresh
                applyPalette()
                render()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SCREEN, screen)
        outState.putString(KEY_ACTIVE, activeMailId)
        outState.putString(KEY_ALIAS, aliasFilter)
        outState.putString(KEY_TAB, tabFilter)
        outState.putString(KEY_QUERY, searchQuery)
        outState.putInt(KEY_STEP, setupStep)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when (screen) {
            "reader" -> backToMailbox()
            "settings" -> { screen = "mailbox"; render() }
            "setup" -> setupBack()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        alive = false
        syncListener?.let { graph.mailbox.detach(it) }
        syncListener = null
        graph.main.removeCallbacks(bannerDismissRunnable)
        super.onDestroy()
    }

    internal fun applyPalette() {
        window.statusBarColor = palette.bgBase
        window.navigationBarColor = palette.bgBase
        val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        val c = window.decorView.windowInsetsController
        if (c != null) {
            if (!palette.dark) c.setSystemBarsAppearance(light, light) else c.setSystemBarsAppearance(0, light)
        }
        root?.setBackgroundColor(palette.bgBase)
        contentLayer?.setBackgroundColor(palette.bgBase)
    }

    internal fun reloadData() {
        config = runCatching { graph.mailStore.loadConfig(poolId) }.getOrDefault(MailboxConfig())
        mails = runCatching { graph.mailStore.loadMails(poolId) }
            .getOrNull().orEmpty()
            .sortedByDescending { it.receivedAt }
            .toMutableList()
    }

    internal fun refreshMailsOnly() {
        mails = runCatching { graph.mailStore.loadMails(poolId) }
            .getOrNull().orEmpty()
            .sortedByDescending { it.receivedAt }
            .toMutableList()
    }

    internal fun persistConfig(): Boolean {
        val ok = runCatching { graph.mailStore.saveConfig(poolId, config) }.getOrDefault(false)
        if (!ok) toast("Couldn't save mail settings")
        return ok
    }

    internal fun saveMailsOrToast(rollback: () -> Unit): Boolean {
        val ok = runCatching { graph.mailStore.saveMails(poolId, mails) }.getOrDefault(false)
        if (!ok) {
            rollback()
            toast("Couldn't save the change to this phone")
        }
        return ok
    }

    // ---------------------------------------------------------------- render

    internal fun render() {
        val r = contentLayer ?: return
        r.removeAllViews()
        listHost = null
        val sv = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setBackgroundColor(palette.bgBase)
        }
        r.addView(sv, FrameLayout.LayoutParams(MP, MP))
        scroll = sv
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(col, FrameLayout.LayoutParams(MP, WC))
        col.setPadding(dpi(18), dpi(8), dpi(18), dpi(32))
        when (screen) {
            "reader" -> renderReader(col)
            "settings" -> renderSettings(col)
            "setup" -> renderSetup(col)
            else -> {
                screen = "mailbox"
                renderMailbox(col)
            }
        }
    }

    // ---------------------------------------------------------------- mailbox

    internal fun unreadCount(alias: String? = null): Int {
        val now = System.currentTimeMillis()
        return mails.count {
            it.unread && (alias == null || it.alias == alias) &&
                mailExpiryState(it, config, now) != MailExpiry.EXPIRED
        }
    }

    private fun buildMailboxTopBar(): View {
        val p = palette
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = NeuIconButton(
            this, p, R.drawable.ic_back, "Back to addresses", 42, 19,
            fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3.5f,
        ) { finish() }
        row.addView(back, LinearLayout.LayoutParams(dpi(42), dpi(42)))

        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(t("Mailbox", 19f, p.ink, sansBold))
        val unread = unreadCount()
        if (unread > 0) {
            titleRow.addView(
                unreadBadgeView(unread),
                LinearLayout.LayoutParams(WC, WC).apply { marginStart = dpi(8) },
            )
        }
        titles.addView(titleRow)
        titles.addView(t("Read-only inbox · cached on this phone", 11.5f, p.inkMuted), llp(MP, WC, top = 2))
        row.addView(
            titles,
            LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(10); marginEnd = dpi(6) },
        )

        val settings = NeuIconButton(
            this, p, R.drawable.ic_dots, "Mail settings", 42, 19,
            fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3.5f,
        ) {
            screen = "settings"
            render()
        }
        row.addView(settings, LinearLayout.LayoutParams(dpi(42), dpi(42)))
        return row
    }

    private fun renderMailbox(col: LinearLayout) {
        val p = palette
        col.addView(buildMailboxTopBar(), llp(MP, WC))

        // Sync status bar.
        val syncing = graph.mailbox.syncing || syncState is MailSyncState.Syncing
        val bar = NeuBox(this, p.bgBase, p.neuLight, p.neuDark, 16f, shadowDp = 2.5f, isInset = true)
        bar.setContentPadding(12, 9, 8, 9)
        val barRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bar.addView(barRow, FrameLayout.LayoutParams(MP, WC))
        if (syncing) {
            val spin = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
                indeterminateTintList = android.content.res.ColorStateList.valueOf(p.accentText)
            }
            barRow.addView(
                spin,
                LinearLayout.LayoutParams(dpi(16), dpi(16)).apply { marginEnd = dpi(7) },
            )
        }
        val statusText = if (syncing) "Refreshing inbox…" else "Last checked ${relativeTime(graph.mailStore.lastSyncAt(poolId))}"
        barRow.addView(
            t(statusText, 12f, p.inkSecondary, sansMedium),
            LinearLayout.LayoutParams(0, WC, 1f),
        )
        val refresh = t("Refresh", 12f, p.accentText, sansBold).apply {
            setPadding(dpi(10), dpi(7), dpi(10), dpi(7))
            background = NeuDrawable(
                this@MailboxActivity, p.accentSoft, Color.WHITE, p.neuDark, -1f, 0f,
                strokeColor = p.accentBorder, strokeDp = 1f, pressedOverlay = true,
            )
            isClickable = true
            isFocusable = true
            contentDescription = "Refresh mailbox"
            setOnClickListener { syncNow() }
        }
        barRow.addView(refresh, LinearLayout.LayoutParams(WC, WC))
        col.addView(bar, llp(MP, WC, top = 12))

        banner?.let { b ->
            col.addView(mailBanner(b), llp(MP, WC, top = 10))
        }

        // Search field.
        val et = mkEditText(
            "Search sender, subject, alias or OTP", p,
            InputType.TYPE_CLASS_TEXT, 13.5f * prefs.textScale,
        )
        et.setText(searchQuery)
        et.setSelection(et.text.length)
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        searchRow.addView(
            mkIcon(R.drawable.ic_search, 18, p.inkMuted),
            LinearLayout.LayoutParams(dpi(18), dpi(18)).apply { marginEnd = dpi(9) },
        )
        searchRow.addView(et, LinearLayout.LayoutParams(0, MP, 1f))
        val clear = t("✕", 14f, p.inkMuted, sansBold).apply {
            gravity = Gravity.CENTER
            setPadding(dpi(9), dpi(9), dpi(9), dpi(9))
            background = selectableBackground()
            isClickable = true
            isFocusable = true
            contentDescription = "Clear search"
            visibility = if (searchQuery.isEmpty()) View.GONE else View.VISIBLE
            setOnClickListener {
                searchQuery = ""
                et.setText("")
                visibility = View.GONE
                updateMailboxList()
            }
        }
        searchRow.addView(clear, LinearLayout.LayoutParams(dpi(34), dpi(34)))
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString() ?: ""
                if (q != searchQuery) {
                    searchQuery = q
                    clear.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                    updateMailboxList()
                }
            }
        })
        col.addView(mailField(searchRow, 52, 14, 4), llp(MP, WC, top = 12))

        // Alias filter chips.
        val aliasSet = LinkedHashSet<String>()
        runCatching { graph.store.loadEntries(poolId) }.getOrNull().orEmpty()
            .forEach { aliasSet.add(it.address) }
        aliasSet.addAll(config.selectedAliases)
        mails.forEach { aliasSet.add(it.alias) }
        if (aliasFilter != "all") aliasSet.add(aliasFilter)
        aliasSet.remove("")
        aliasSet.removeAll { it.isBlank() }

        val aliasRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val totalUnread = unreadCount()
        val allLabel = if (totalUnread > 0) "All aliases · $totalUnread" else "All aliases"
        aliasRow.addView(
            chipView(allLabel, aliasFilter == "all", "Show all aliases") {
                aliasFilter = "all"
                render()
            },
            LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dpi(7) },
        )
        for (alias in aliasSet) {
            val u = unreadCount(alias)
            val label = alias.substringBefore('@') + if (u > 0) " · $u" else ""
            aliasRow.addView(
                chipView(label, aliasFilter == alias, "Filter by $alias") {
                    aliasFilter = alias
                    render()
                },
                LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dpi(7) },
            )
        }
        col.addView(hScrollRow(aliasRow), llp(MP, WC, top = 6))

        // State filter tabs.
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabs = listOf(
            "all" to "All",
            "unread" to "Unread",
            "expiring" to "Expiring",
            "grace" to "In grace period",
            "attachments" to "Attachments",
        )
        tabs.forEach { (key, label) ->
            tabRow.addView(
                chipView(label, tabFilter == key, "Show $label messages") {
                    tabFilter = key
                    render()
                },
                LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dpi(7) },
            )
        }
        col.addView(hScrollRow(tabRow), llp(MP, WC, top = 0))

        val host = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listHost = host
        col.addView(host, llp(MP, WC, top = 4))
        updateMailboxList()
    }

    internal fun filteredMails(): List<MailMessage> {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val now = System.currentTimeMillis()
        val qDigits = q.replace(Regex("[\\s-]"), "")
        val numericQuery = q.matches(Regex("[\\d\\s-]+")) && qDigits.isNotEmpty()
        return mails.asSequence()
            .filter { m ->
                if (aliasFilter != "all" && m.alias != aliasFilter) return@filter false
                val state = mailExpiryState(m, config, now)
                when (tabFilter) {
                    "unread" -> if (!m.unread) return@filter false
                    "expiring" -> {
                        val near = state == MailExpiry.GRACE ||
                            (state == MailExpiry.NORMAL && (mailDaysLeft(m, now) ?: 99) <= 2)
                        if (!near) return@filter false
                    }
                    "grace" -> if (state != MailExpiry.GRACE) return@filter false
                    "attachments" -> if (m.attachments.isEmpty()) return@filter false
                }
                if (q.isNotEmpty()) {
                    val otp = OtpExtractor.extractOtp(m.subject, m.body)
                    val hay = listOf(
                        m.senderName, m.senderEmail, m.subject, m.preview, m.alias,
                        otp?.digits ?: "", otp?.display ?: "",
                    ).joinToString(" ").lowercase(Locale.ROOT)
                    val otpMatch = numericQuery && otp != null && otp.digits.contains(qDigits)
                    if (!hay.contains(q) && !otpMatch) return@filter false
                }
                true
            }
            .sortedByDescending { it.receivedAt }
            .toList()
    }

    internal fun updateMailboxList() {
        val host = listHost ?: return
        host.removeAllViews()
        val p = palette
        val now = System.currentTimeMillis()

        if (mails.isEmpty()) {
            val configured = config.host.isNotBlank() && config.username.isNotBlank() && config.wizardDone
            val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 22f, shadowDp = 3f, isInset = true)
            card.setContentPadding(18, 24, 18, 24)
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            card.addView(col, FrameLayout.LayoutParams(MP, WC))
            col.addView(mkIcon(R.drawable.ic_envelope, 34, p.inkMuted))
            col.addView(t("No captured mail yet", 16f, p.ink, sansBold), llp(MP, WC, top = 10))
            val body = if (configured) {
                "Messages sent to your monitored @duck.com aliases will appear here. Tap Refresh to check now."
            } else {
                "Connect your forwarding inbox over read-only IMAP to capture messages sent to your @duck.com aliases."
            }
            col.addView(
                t(body, 13f, p.inkSecondary).apply {
                    gravity = Gravity.CENTER
                    setLineSpacing(dpi(2).toFloat(), 1f)
                },
                llp(MP, WC, top = 6),
            )
            val btn = NeuButton(
                this,
                if (configured) "Refresh now" else "Set up Mailbox",
                p, BtnStyle.PRIMARY, 48, 15f,
                iconRes = if (configured) R.drawable.ic_refresh else R.drawable.ic_settings,
                textScale = prefs.textScale,
            ) {
                if (configured) syncNow() else startSetup(1)
            }
            col.addView(btn, llp(MP, dpi(48), top = 16).apply { width = dpi(200) })
            host.addView(card, llp(MP, WC, top = 8))
            return
        }

        val filtered = filteredMails()
        if (filtered.isEmpty()) {
            val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 22f, shadowDp = 3f, isInset = true)
            card.setContentPadding(18, 24, 18, 24)
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            card.addView(col, FrameLayout.LayoutParams(MP, WC))
            col.addView(mkIcon(R.drawable.ic_search, 30, p.inkMuted))
            col.addView(t("No results found", 15.5f, p.ink, sansBold), llp(MP, WC, top = 10))
            col.addView(
                t("Try clearing your search or switching filter tabs.", 13f, p.inkSecondary).apply {
                    gravity = Gravity.CENTER
                },
                llp(MP, WC, top = 5),
            )
            val reset = NeuButton(this, "Reset filters", p, BtnStyle.SECONDARY, 44, 14f, textScale = prefs.textScale) {
                searchQuery = ""
                aliasFilter = "all"
                tabFilter = "all"
                render()
            }
            col.addView(reset, llp(MP, dpi(44), top = 14).apply { width = dpi(180) })
            host.addView(card, llp(MP, WC, top = 8))
            return
        }

        val groups = listOf("Today", "Yesterday", "Earlier")
        for (group in groups) {
            val items = filtered.filter { dateGroup(it.receivedAt) == group }
            if (items.isEmpty()) continue
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(
                mailSectionLabel(group),
                LinearLayout.LayoutParams(0, WC, 1f),
            )
            head.addView(t(items.size.toString(), 11f, p.inkMuted, sansMedium))
            host.addView(head, llp(MP, WC, top = 12, bottom = 6))
            for (m in items) {
                host.addView(buildMailRow(m, now), llp(MP, WC, bottom = 11))
            }
        }

        val foot = t(
            "Cached on this phone only · Read-only: no reply, forward, compose or server changes",
            11.5f, p.inkMuted,
        ).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dpi(2).toFloat(), 1f)
        }
        host.addView(foot, llp(MP, WC, top = 8, bottom = 4))
    }

    internal fun buildMailRow(m: MailMessage, now: Long = System.currentTimeMillis()): View {
        val p = palette
        val state = mailExpiryState(m, config, now)
        val otp = if (config.showOtpInList && state != MailExpiry.EXPIRED) {
            OtpExtractor.extractOtp(m.subject, m.body)
        } else {
            null
        }

        val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 20f, shadowDp = 4f, pressOverlay = true)
        card.setContentPadding(13, 12, 13, 11)
        card.contentDescription = "Message from ${m.senderName}: ${m.subject}. Tap to read, long-press for actions."
        val rootCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(rootCol, FrameLayout.LayoutParams(MP, WC))

        val mainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        rootCol.addView(mainRow, FrameLayout.LayoutParams(MP, WC))

        val left = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        left.addView(
            avatarView(m.senderName.ifBlank { m.senderEmail }, m.colorIndex),
            LinearLayout.LayoutParams(dpi(34), dpi(34)).apply { marginEnd = dpi(9) },
        )
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val senderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (m.unread) {
            senderRow.addView(
                t("●", 9f, p.accent, sansBold).apply { includeFontPadding = false },
                LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dpi(4) },
            )
        }
        senderRow.addView(
            uMax(
                t(m.senderName.ifBlank { m.senderEmail }, 13.5f, if (m.unread) p.ink else p.inkSecondary, if (m.unread) sansBold else sansMedium),
                1,
            ),
            LinearLayout.LayoutParams(0, WC, 1f),
        )
        texts.addView(senderRow, llp(MP, WC))
        texts.addView(
            uMax(t(m.subject, 13.5f, if (m.unread) p.ink else p.inkSecondary, if (m.unread) sansBold else sansMedium), 1),
            llp(MP, WC, top = 2),
        )
        texts.addView(
            uMax(t(m.preview.ifBlank { "No preview available" }, 12.5f, p.inkMuted), 2),
            llp(MP, WC, top = 2),
        )
        left.addView(texts, LinearLayout.LayoutParams(0, WC, 1f))
        mainRow.addView(left, LinearLayout.LayoutParams(0, WC, 1f).apply { marginEnd = dpi(8) })

        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        val rightWidth = dpi(114)
        right.addView(
            uMax(t(m.senderEmail, 11.5f, p.inkMuted, monoNormal), 1).apply { gravity = Gravity.END },
            LinearLayout.LayoutParams(rightWidth, WC),
        )
        right.addView(
            t(shortTime(m.receivedAt), 11f, p.inkMuted).apply { gravity = Gravity.END },
            LinearLayout.LayoutParams(rightWidth, WC).apply { topMargin = dpi(2) },
        )
        if (otp != null) {
            val chip = t("${otp.display} ⧉", 13.5f, p.accentText, monoBold).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dpi(8), dpi(4), dpi(8), dpi(4))
                background = NeuDrawable(
                    this@MailboxActivity, p.accentSoft, Color.WHITE, p.neuDark, -1f, 0f,
                    strokeColor = p.accentBorder, strokeDp = 1.2f, pressedOverlay = true,
                )
                isClickable = true
                isFocusable = true
                contentDescription = "Copy OTP ${otp.display}"
                setOnClickListener { copyOtpResult(otp) }
            }
            right.addView(
                chip,
                LinearLayout.LayoutParams(WC, WC).apply { topMargin = dpi(5) },
            )
        }
        mainRow.addView(right, LinearLayout.LayoutParams(rightWidth, WC))

        // Footer pills.
        val footRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        rootCol.addView(footRow, llp(MP, WC, top = 9))

        val pills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val localAlias = m.alias.substringBefore('@')
        if (localAlias.isNotBlank()) {
            pills.addView(
                plainPill(localAlias, p.accentText, p.accentSoft),
                LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dpi(5) },
            )
        }
        if (m.attachments.isNotEmpty()) {
            pills.addView(
                plainPill("Attach ${m.attachments.size}", p.inkSecondary, p.bgBase),
                LinearLayout.LayoutParams(WC, WC).apply { marginEnd = dpi(5) },
            )
        }
        when (state) {
            MailExpiry.KEPT -> pills.addView(plainPill("Kept indefinitely", p.ok, p.okSoft))
            MailExpiry.GRACE -> pills.addView(
                plainPill("Grace · ${mailGraceHoursLeft(m, config, now)}h left", p.warn, p.warnSoft),
            )
            MailExpiry.EXPIRED -> pills.addView(plainPill("Expired", p.danger, p.dangerSoft))
            MailExpiry.NORMAL -> {
                val days = mailDaysLeft(m, now) ?: 0
                val near = days <= 2
                pills.addView(
                    plainPill(
                        "Deletes in $days ${if (days == 1) "day" else "days"}",
                        if (near) p.warn else p.inkSecondary,
                        if (near) p.warnSoft else p.bgBase,
                    ),
                )
            }
        }
        footRow.addView(pills, LinearLayout.LayoutParams(0, WC, 1f))

        val more = t("⋯", 16f, p.inkSecondary, sansBold).apply {
            gravity = Gravity.CENTER
            setPadding(dpi(8), dpi(3), dpi(8), dpi(3))
            background = selectableBackground()
            isClickable = true
            isFocusable = true
            contentDescription = "More actions for ${m.subject}"
            setOnClickListener { showMailActions(m.id) }
        }
        footRow.addView(more, LinearLayout.LayoutParams(dpi(34), dpi(28)))

        card.setOnClickListener {
            if (SystemClock.uptimeMillis() >= suppressClickUntil) openReader(m.id)
        }
        card.setOnLongClickListener {
            suppressClickUntil = SystemClock.uptimeMillis() + 500L
            showMailActions(m.id)
            true
        }
        return SwipeActionRow(
            context = this,
            pal = p,
            card = card,
            leftLabel = if (m.kept) "Kept" else "★ Keep",
            rightLabel = "Delete",
            labelSp = 12.5f * prefs.textScale,
            reducedMotion = prefs.reducedMotion,
            onSwipeRight = { keepForever(m.id) },
            onSwipeLeft = { requestDelete(m.id) },
        )
    }

    internal fun dateGroup(ts: Long): String {
        if (ts <= 0L) return "Earlier"
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> "Earlier"
        }
    }

    internal fun shortTime(ts: Long): String {
        if (ts <= 0L) return ""
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when (date) {
            today -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
            today.minusDays(1) -> "Yesterday"
            else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ts))
        }
    }

    internal fun formatFullTime(ts: Long): String {
        if (ts <= 0L) return "Unknown"
        return SimpleDateFormat("d MMM yyyy, HH:mm:ss", Locale.getDefault()).format(Date(ts))
    }

    internal fun relativeTime(ts: Long): String {
        if (ts <= 0L) return "never"
        val diff = System.currentTimeMillis() - ts
        return when {
            diff < 45_000L -> "just now"
            diff < 3_600_000L -> "${(diff / 60_000L).coerceAtLeast(1)} min ago"
            diff < DAY_MS -> "${diff / 3_600_000L} h ago"
            else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ts))
        }
    }

    // ---------------------------------------------------------------- actions

    internal fun openReader(id: String) {
        activeMailId = id
        screen = "reader"
        render()
    }

    internal fun backToMailbox() {
        activeMailId = null
        screen = "mailbox"
        render()
    }

    internal fun toggleUnread(id: String) {
        val idx = mails.indexOfFirst { it.id == id }
        if (idx < 0) return
        val before = mails[idx]
        val after = before.copy(unread = !before.unread)
        mails[idx] = after
        if (!saveMailsOrToast { mails[idx] = before }) return
        render()
        toast(if (after.unread) "Marked unread" else "Marked read")
    }

    internal fun keepForever(id: String) {
        val idx = mails.indexOfFirst { it.id == id }
        if (idx < 0) return
        val before = mails[idx]
        if (before.kept) {
            toast("Already kept indefinitely")
            return
        }
        val after = before.copy(kept = true)
        mails[idx] = after
        if (!saveMailsOrToast { mails[idx] = before }) return
        render()
        toast("Kept indefinitely")
    }

    internal fun applyKeep(id: String, indefinite: Boolean, days: Int = 0) {
        val idx = mails.indexOfFirst { it.id == id }
        if (idx < 0) return
        val before = mails[idx]
        val after = if (indefinite) {
            before.copy(kept = true)
        } else {
            val d = days.coerceIn(1, 365)
            before.extendDays(d)
        }
        mails[idx] = after
        if (!saveMailsOrToast { mails[idx] = before }) return
        render()
        toast(
            if (indefinite) "Kept indefinitely" else {
                val left = mailDaysLeft(after)
                "Extended · deletes in ${left ?: 0} ${if (left == 1) "day" else "days"}"
            },
        )
    }

    internal fun requestDelete(id: String) {
        val m = mails.firstOrNull { it.id == id } ?: return
        showDeleteDialog(m)
    }

    internal fun deleteLocal(id: String) {
        val idx = mails.indexOfFirst { it.id == id }
        if (idx < 0) return
        val removed = mails.removeAt(idx)
        if (!saveMailsOrToast { mails.add(idx.coerceIn(0, mails.size), removed) }) return
        if (activeMailId == id) activeMailId = null
        if (screen == "reader" && activeMailId == null) screen = "mailbox"
        render()
        toast("Cached copy deleted · server inbox untouched")
    }

    // ---------------------------------------------------------------- sync

    internal fun maybeAutoSync() {
        if (!alive || screen != "mailbox") return
        val creds = runCatching { graph.mailCredentials.load(poolId) }.getOrNull() ?: return
        if (!config.enabled || config.host.isBlank() || config.username.isBlank()) return
        if (graph.mailbox.syncing) return
        val last = graph.mailStore.lastSyncAt(poolId)
        if (System.currentTimeMillis() - last > 60_000L) {
            graph.mailbox.sync(poolId)
        }
    }

    internal fun syncNow(openSetupIfUnconfigured: Boolean = true) {
        if (!::graph.isInitialized) return
        if (graph.mailbox.syncing || syncState is MailSyncState.Syncing) return
        val creds = runCatching { graph.mailCredentials.load(poolId) }.getOrNull()
        if (creds == null || config.host.isBlank() || config.username.isBlank()) {
            if (openSetupIfUnconfigured) {
                if (config.host.isBlank() || !config.wizardDone) startSetup(1)
                else startSetup(3)
            }
            return
        }
        if (!config.enabled) {
            toast("Mail capture is paused in Mail settings")
            return
        }
        graph.mailbox.sync(poolId)
        if (screen == "mailbox") render()
    }

    internal fun onSyncState(state: MailSyncState) {
        syncState = state
        when (state) {
            is MailSyncState.Syncing -> {
                if (screen == "mailbox" || (screen == "setup" && setupStep == 7)) render()
            }
            is MailSyncState.Success -> {
                if (screen != "setup") config = runCatching { graph.mailStore.loadConfig(poolId) }.getOrDefault(config)
                refreshMailsOnly()
                if (screen == "reader" && mails.none { it.id == activeMailId }) activeMailId = null
                if (screen == "mailbox") {
                    val warn = if (state.warnings.isNotEmpty()) " · ${state.warnings.size} folder warning(s)" else ""
                    setBanner(
                        Banner("Synced · ${state.newCount} new · ${state.total} cached$warn", Tone.OK),
                        rerender = false,
                    )
                    render()
                } else {
                    render()
                }
            }
            is MailSyncState.Error -> {
                if (screen == "mailbox") {
                    val action: (() -> Unit)? = if (state.authFailed) {
                        { startSetup(3) }
                    } else {
                        { syncNow() }
                    }
                    setBanner(
                        Banner(
                            state.message,
                            Tone.ERROR,
                            actionLabel = if (state.authFailed) "Update password" else "Retry",
                            action = action,
                            autoDismiss = false,
                        ),
                        rerender = false,
                    )
                    render()
                } else if (screen == "setup" && setupStep == 7) {
                    setupError = ""
                    render()
                } else {
                    toast(state.message)
                    if (screen == "setup") {
                        setupError = state.message
                        render()
                    }
                }
            }
            else -> {}
        }
    }

    internal fun setBanner(b: Banner, rerender: Boolean = true) {
        banner = b.copy(id = ++bannerCounter)
        graph.main.removeCallbacks(bannerDismissRunnable)
        if (b.autoDismiss) {
            graph.main.postDelayed(bannerDismissRunnable, 4200L)
        }
        if (rerender && screen == "mailbox") render()
    }

    internal fun clearBanner() {
        banner = null
        graph.main.removeCallbacks(bannerDismissRunnable)
    }

    companion object {
        const val EXTRA_POOL_ID = "pool_id"
        const val EXTRA_ALIAS = "alias_filter"
        private const val KEY_SCREEN = "screen"
        private const val KEY_ACTIVE = "active_mail"
        private const val KEY_ALIAS = "alias_filter"
        private const val KEY_TAB = "tab_filter"
        private const val KEY_QUERY = "query"
        private const val KEY_STEP = "setup_step"
    }
}
