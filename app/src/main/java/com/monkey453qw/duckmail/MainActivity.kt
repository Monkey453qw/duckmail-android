package com.monkey453qw.duckmail

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

enum class Tone { OK, WARN, ERROR, INFO }

data class Banner(
    val text: String,
    val tone: Tone,
    val actionLabel: String? = null,
    val action: (() -> Unit)? = null,
    val autoDismiss: Boolean = true,
    val id: Int = 0,
)

class MainActivity : Activity() {

    internal lateinit var prefs: Prefs
    internal lateinit var store: AddressStore
    internal lateinit var tokenStore: TokenStore
    internal lateinit var palette: Palette
    internal val io: ExecutorService = Executors.newSingleThreadExecutor()
    internal val main = Handler(Looper.getMainLooper())

    internal var root: FrameLayout? = null
    internal var scroll: ScrollView? = null
    internal var listContainer: LinearLayout? = null
    internal var listHeaderLabel: TextView? = null
    internal var listHeaderView: View? = null
    internal var clearHistoryHolder: FrameLayout? = null
    internal var searchField: EditText? = null

    internal var token: String? = null
    internal var poolId: String? = null
    internal var entries: MutableList<AliasEntry> = mutableListOf()
    internal var searchQuery: String = ""
    internal var inFlight: Boolean = false
    internal var banner: Banner? = null
    internal var bannerCounter: Int = 0

    internal val bannerDismissRunnable = Runnable {
        val b = banner ?: return@Runnable
        if (b.autoDismiss) {
            banner = null
            render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        store = AddressStore(this)
        tokenStore = TokenStore(this)
        root = FrameLayout(this)
        setContentView(root)
        applyPalette()
        val tok = tokenStore.load()
        if (tok != null) switchPool(tok)
        render()
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
    }

    internal fun tsp(v: Float): Float = v * prefs.textScale

    internal fun t(text: CharSequence, sizeSp: Float, color: Int, face: Typeface = sansNormal): TextView =
        mkText(text, tsp(sizeSp), color, face)

    internal fun sectionLabel(text: String): TextView =
        t(text.uppercase(Locale.getDefault()), 11f, palette.inkMuted, sansBold).apply { letterSpacing = 0.1f }

    internal fun applyPalette() {
        palette = Palette.of(prefs.theme == "dark", prefs.highContrast)
        window.statusBarColor = palette.bgBase
        window.navigationBarColor = palette.bgBase
        val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        // window.insetsController throws if the decor view has not been installed yet;
        // decorView forces installation on API 31+, so this is safe at any call site.
        val c = window.decorView.windowInsetsController
        if (c != null) {
            if (!palette.dark) c.setSystemBarsAppearance(light, light) else c.setSystemBarsAppearance(0, light)
        }
        root?.setBackgroundColor(palette.bgBase)
    }

    internal fun toggleTheme() {
        prefs.theme = if (palette.dark) "light" else "dark"
        applyPalette()
        render()
    }

    internal fun switchPool(tok: String) {
        token = tok
        val pid = store.poolIdFor(tok)
        poolId = pid
        prefs.lastPoolId = pid
        entries = store.loadEntries(pid)
        searchQuery = ""
    }

    internal fun todayCount(): Int {
        val pid = poolId ?: return 0
        return store.todayCount(pid)
    }

    internal fun isServerLocked(): Boolean {
        val pid = poolId ?: return false
        return store.serverLimitDay(pid) == store.dayKey()
    }

    // ---------------------------------------------------------------- render

    internal fun render(scrollToHeader: Boolean = false) {
        val r = root ?: return
        val prevY = if (!scrollToHeader) (scroll?.scrollY ?: 0) else 0
        r.removeAllViews()
        listContainer = null
        listHeaderLabel = null
        listHeaderView = null
        clearHistoryHolder = null
        searchField = null

        val p = palette
        val sv = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setBackgroundColor(p.bgBase)
        }
        r.addView(sv, FrameLayout.LayoutParams(MP, MP))
        scroll = sv
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(col, FrameLayout.LayoutParams(MP, WC))
        col.setPadding(dpi(18), dpi(8), dpi(18), dpi(28))

        col.addView(buildTopBar(), llp(MP, WC))

        if (token == null || poolId == null) {
            col.addView(buildSetupPanel(), llp(MP, WC, top = 22))
            banner?.let { b -> col.addView(buildBanner(b), llp(MP, WC, top = 14)) }
            sv.post { sv.scrollTo(0, prevY) }
            return
        }

        col.addView(buildLimitCard(), llp(MP, WC, top = 18))
        banner?.let { b -> col.addView(buildBanner(b), llp(MP, WC, top = 14)) }

        val count = todayCount()
        val locked = isServerLocked()
        val disabled = inFlight || locked || count >= 30
        val label = when {
            inFlight -> "Creating…"
            disabled -> "Daily limit reached"
            else -> "Create new @duck.com address"
        }
        val createBtn = NeuButton(
            this, label, p, BtnStyle.PRIMARY, 64, 24f,
            iconRes = if (disabled || inFlight) null else R.drawable.ic_plus,
            textScale = prefs.textScale,
        ) { onPrimaryClick() }
        createBtn.isEnabled = !disabled
        if (inFlight) createBtn.setLoading(true, "Creating…")
        col.addView(createBtn, llp(MP, dpi(64), top = 16))
        if (disabled) {
            col.addView(
                t("Resets after local midnight.", 12f, p.inkMuted).apply { gravity = Gravity.CENTER },
                llp(MP, WC, top = 8),
            )
        }

        if (entries.size > 3 || searchQuery.isNotEmpty()) {
            col.addView(buildSearchField(), llp(MP, WC, top = 18))
            col.addView(buildListHeader(), llp(MP, WC, top = 10))
        } else {
            col.addView(buildListHeader(), llp(MP, WC, top = 20))
        }
        val headerRef = listHeaderView
        val lc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listContainer = lc
        col.addView(lc, llp(MP, WC, top = 2))
        renderList()

        if (entries.isNotEmpty()) {
            col.addView(
                t("Tap an address to copy · long-press to add a note", 11.5f, p.inkMuted).apply {
                    gravity = Gravity.CENTER
                },
                llp(MP, WC, top = 4),
            )
        }
        col.addView(
            t("History lives only on this phone. Clearing it never deletes addresses at DuckDuckGo.", 11.5f, p.inkMuted).apply {
                gravity = Gravity.CENTER
                setLineSpacing(dpi(2).toFloat(), 1f)
            },
            llp(MP, WC, top = 14),
        )

        sv.post {
            if (scrollToHeader && headerRef != null) {
                sv.smoothScrollTo(0, (headerRef.top - dpi(8)).coerceAtLeast(0))
            } else {
                sv.scrollTo(0, prevY)
            }
        }
    }

    internal fun visibleEntries(): List<AliasEntry> {
        val q = searchQuery.trim()
        val sorted = entries.sortedWith(
            compareByDescending<AliasEntry> { it.pinned }.thenByDescending { it.createdAt },
        )
        if (q.isEmpty()) return sorted
        return sorted.filter {
            it.address.contains(q, ignoreCase = true) || it.note.contains(q, ignoreCase = true)
        }
    }

    internal fun renderList() {
        val c = listContainer ?: return
        c.removeAllViews()
        val q = searchQuery.trim()
        val view = visibleEntries()
        listHeaderLabel?.text = if (q.isEmpty()) "Your addresses (${entries.size})" else "Matches (${view.size})"
        clearHistoryHolder?.visibility = if (entries.isNotEmpty()) View.VISIBLE else View.GONE
        if (view.isEmpty()) {
            val empty = buildEmptyState(q.isNotEmpty())
            c.addView(empty, llp(MP, WC, top = 4))
            return
        }
        view.forEach { e -> c.addView(buildAddressRow(e), llp(MP, WC, bottom = 12)) }
    }

    // ---------------------------------------------------------------- sections

    private fun buildTopBar(): View {
        val p = palette
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = NeuIconButton(
            this, p, R.drawable.ic_brand_duck, "About DuckMail", 44, 22,
            fill = p.accent, tint = p.accentInk, shadowDp = 4f,
        ) { showAboutDialog() }
        top.addView(brand, LinearLayout.LayoutParams(dpi(44), dpi(44)))

        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(t("DuckMail", 21f, p.ink, sansBold))
        titles.addView(t("Private @duck.com aliases", 12f, p.inkMuted), llp(MP, WC, top = 2))
        top.addView(titles, LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(12) })

        val themeBtn = NeuIconButton(
            this, p,
            if (p.dark) R.drawable.ic_sun else R.drawable.ic_moon,
            if (p.dark) "Switch to light theme" else "Switch to dark theme",
            42, 19, fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3.5f,
        ) { toggleTheme() }
        top.addView(themeBtn, LinearLayout.LayoutParams(dpi(42), dpi(42)).apply { marginEnd = dpi(2) })

        val moreBtn = NeuIconButton(
            this, p, R.drawable.ic_dots, "More options", 42, 19,
            fill = p.bgSurface, tint = p.inkSecondary, shadowDp = 3.5f,
        ) {}
        moreBtn.setOnClickListener { showMenu(moreBtn) }
        top.addView(moreBtn, LinearLayout.LayoutParams(dpi(42), dpi(42)).apply { marginEnd = dpi(4) })
        return top
    }

    internal fun buildSetupPanel(): View {
        val p = palette
        val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 24f, shadowDp = 5f)
        card.setContentPadding(18, 18, 18, 18)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(col, FrameLayout.LayoutParams(MP, WC))

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(mkIcon(R.drawable.ic_shield, 20, p.accent))
        head.addView(
            t("Connect DuckDuckGo", 18f, p.ink, sansBold),
            LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(10) },
        )
        col.addView(head)
        val body = t(
            "Sign in with your personal @duck.com address. DuckDuckGo emails you a one-time " +
                "passphrase, and DuckMail trades it for an access token stored encrypted on this phone. " +
                "No computer or developer tools needed.",
            13f, p.inkSecondary,
        ).apply { setLineSpacing(dpi(2).toFloat(), 1f) }
        col.addView(body, llp(MP, WC, top = 8))

        val signIn = NeuButton(
            this, "Sign in with Duck Address", p, BtnStyle.PRIMARY, 54, 18f,
            iconRes = R.drawable.ic_envelope, textScale = prefs.textScale,
        ) { showSignInDialog() }
        col.addView(signIn, llp(MP, dpi(54), top = 16))

        val manual = NeuButton(
            this, "Paste token manually", p, BtnStyle.SECONDARY, 48, 16f,
            textScale = prefs.textScale,
        ) { showTokenDialog() }
        col.addView(manual, llp(MP, dpi(48), top = 8))

        val noAddr = t(
            "No personal @duck.com address yet?",
            13f, p.ink, sansMedium,
        )
        col.addView(noAddr, llp(MP, WC, top = 18))
        col.addView(
            t(
                "Create one free in the DuckDuckGo Browser app on this phone: menu → Settings → " +
                    "Email Protection → Get Started. Choose your personal @duck.com address and verify " +
                    "your real email. Then come back here and sign in.",
                12.5f, p.inkSecondary,
            ).apply { setLineSpacing(dpi(3).toFloat(), 1f) },
            llp(MP, WC, top = 4),
        )
        val ddg = NeuButton(
            this, "Get DuckDuckGo Browser", p, BtnStyle.GHOST, 44, 15f,
            iconRes = R.drawable.ic_shield, textScale = prefs.textScale,
        ) { openDuckDuckGoForSignup() }
        col.addView(ddg, llp(MP, dpi(44), top = 6))

        col.addView(
            t(
                "Paste token manually is only for people who already have a token from desktop browser " +
                    "developer tools. Your token and history stay on this phone.",
                11.5f, p.inkMuted,
            ).apply { setLineSpacing(dpi(2).toFloat(), 1f) },
            llp(MP, WC, top = 10),
        )
        return card
    }

    internal fun buildLimitCard(): View {
        val p = palette
        val count = todayCount()
        val cap = prefs.dailyCap
        val remaining = (cap - count).coerceAtLeast(0)
        val locked = isServerLocked()
        val bad = locked || remaining == 0

        val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 24f, shadowDp = 5f)
        card.setContentPadding(18, 16, 18, 16)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        card.addView(col, FrameLayout.LayoutParams(MP, WC))

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            t("Today's usage", 11f, p.inkMuted, sansBold).apply { letterSpacing = 0.1f },
            LinearLayout.LayoutParams(0, WC, 1f),
        )
        head.addView(
            t(if (locked) "LOCKED" else "RESETS AT MIDNIGHT", 10f, if (locked) p.danger else p.inkMuted, sansBold)
                .apply { letterSpacing = 0.08f },
        )
        col.addView(head)

        val nums = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val countTv = t("$count", 30f, if (bad) p.danger else p.ink, sansBold)
        nums.addView(countTv)
        nums.addView(
            t(" / $cap", 16f, p.inkSecondary, sansMedium),
            LinearLayout.LayoutParams(WC, WC).apply { marginStart = dpi(2) },
        )
        val leftColor = when {
            bad -> p.danger
            remaining <= 5 -> p.warn
            else -> p.inkSecondary
        }
        val leftTv = t("· $remaining left", 13f, leftColor, sansMedium).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        nums.addView(leftTv, LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(12) })
        col.addView(nums, llp(MP, WC, top = 4))

        val frac = if (cap <= 0) 0f else count.toFloat() / cap.toFloat()
        val c1: Int
        val c2: Int
        when {
            bad -> { c1 = p.danger; c2 = p.danger }
            remaining <= 5 -> { c1 = p.warn; c2 = p.warn }
            else -> { c1 = p.accent; c2 = p.accentBright }
        }
        col.addView(BarView(this, p, frac, c1, c2), llp(MP, dpi(12), top = 12))

        when {
            locked -> {
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                r.addView(mkIcon(R.drawable.ic_alert_circle, 16, p.danger))
                r.addView(
                    t("DuckDuckGo reported the 30/day limit for this account.", 12.5f, p.danger),
                    LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(8); marginEnd = dpi(6) },
                )
                if (count < 30) {
                    val tryTv = t("Try anyway", 12.5f, p.accent, sansBold).apply {
                        setPadding(dpi(6), dpi(6), dpi(6), dpi(6))
                        background = selectableBackground()
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            if (prefs.confirmCreate) showCreateConfirm(true) else performCreate(true)
                        }
                    }
                    r.addView(tryTv, LinearLayout.LayoutParams(WC, WC))
                }
                col.addView(r, llp(MP, WC, top = 12))
            }
            remaining == 0 -> {
                val msg = if (cap >= 30) {
                    "Daily limit reached — resets after midnight."
                } else {
                    "Self-cap reached — tap Create to go beyond it (up to 30/day)."
                }
                col.addView(t(msg, 12.5f, p.danger, sansMedium), llp(MP, WC, top = 12))
            }
            remaining <= 5 -> {
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                r.addView(mkIcon(R.drawable.ic_alert_triangle, 15, p.warn))
                r.addView(
                    t("Only $remaining left today.", 12.5f, p.warn, sansMedium),
                    LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(8) },
                )
                col.addView(r, llp(MP, WC, top = 12))
            }
            else -> {
                val msg = if (cap >= 30) {
                    "DuckDuckGo allows 30 new addresses per day."
                } else {
                    "DuckDuckGo allows 30 per day; your self-cap is $cap."
                }
                col.addView(t(msg, 12f, p.inkMuted), llp(MP, WC, top = 12))
            }
        }
        return card
    }

    internal fun buildBanner(b: Banner): View {
        val p = palette
        val fill: Int
        val fg: Int
        when (b.tone) {
            Tone.OK -> { fill = p.okSoft; fg = p.ok }
            Tone.WARN -> { fill = p.warnSoft; fg = p.warn }
            Tone.ERROR -> { fill = p.dangerSoft; fg = p.danger }
            Tone.INFO -> { fill = p.accentSoft; fg = if (p.dark) p.accentBright else p.accent }
        }
        val card = NeuBox(this, fill, p.neuLight, p.neuDark, 18f, shadowDp = 2.5f)
        card.setContentPadding(14, 12, 10, 12)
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
            mkIcon(iconRes, 18, fg),
            LinearLayout.LayoutParams(dpi(18), dpi(18)).apply { gravity = Gravity.CENTER_VERTICAL },
        )
        val tv = t(b.text, 13f, if (b.tone == Tone.INFO) p.ink else fg, sansMedium)
        tv.setLineSpacing(dpi(2).toFloat(), 1f)
        row.addView(tv, LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dpi(10) })
        val label = b.actionLabel
        val action = b.action
        if (label != null && action != null) {
            val act = t(label, 13f, fg, sansBold).apply {
                setPadding(dpi(8), dpi(8), dpi(8), dpi(8))
                background = selectableBackground()
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    action.invoke()
                    if (banner?.id == b.id) {
                        banner = null
                        render()
                    }
                }
            }
            row.addView(act, LinearLayout.LayoutParams(WC, WC).apply { marginStart = dpi(4) })
        }
        return card
    }

    internal fun buildListHeader(): View {
        val p = palette
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val lbl = t("Your addresses", 13f, p.inkSecondary, sansMedium)
        listHeaderLabel = lbl
        row.addView(lbl, LinearLayout.LayoutParams(0, WC, 1f))
        val holder = FrameLayout(this)
        val clear = t("Clear history", 13f, p.danger, sansBold).apply {
            setPadding(dpi(8), dpi(8), dpi(8), dpi(8))
            background = selectableBackground()
            isClickable = true
            isFocusable = true
            contentDescription = "Clear history"
            setOnClickListener { requestClearHistory() }
        }
        holder.addView(clear, FrameLayout.LayoutParams(WC, WC))
        clearHistoryHolder = holder
        row.addView(holder, LinearLayout.LayoutParams(WC, WC))
        listHeaderView = row
        return row
    }

    internal fun buildSearchField(): View {
        val p = palette
        val et = mkEditText("Search addresses or notes", p, InputType.TYPE_CLASS_TEXT, tsp(13.5f))
        et.setText(searchQuery)
        et.setSelection(et.text.length)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            mkIcon(R.drawable.ic_search, 18, p.inkMuted),
            LinearLayout.LayoutParams(dpi(18), dpi(18)).apply { marginEnd = dpi(10) },
        )
        row.addView(et, LinearLayout.LayoutParams(0, MP, 1f))
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString() ?: ""
                if (q != searchQuery) {
                    searchQuery = q
                    renderList()
                }
            }
        })
        searchField = et
        return field(row, 48, 14, 0)
    }

    internal fun buildEmptyState(searching: Boolean): View {
        val p = palette
        val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 22f, shadowDp = 3f, isInset = true)
        card.setContentPadding(20, 26, 20, 26)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        card.addView(col, FrameLayout.LayoutParams(MP, WC))
        col.addView(mkIcon(if (searching) R.drawable.ic_search else R.drawable.ic_envelope, 34, p.inkMuted))
        col.addView(
            t(if (searching) "No matches" else "No addresses yet", 15.5f, p.ink, sansBold),
            llp(MP, WC, top = 12),
        )
        val sub = if (searching) {
            "Try a different search."
        } else {
            "Tap the button above to create your first private @duck.com address."
        }
        col.addView(
            t(sub, 13f, p.inkSecondary).apply {
                gravity = Gravity.CENTER
                setLineSpacing(dpi(2).toFloat(), 1f)
            },
            llp(MP, WC, top = 6),
        )
        return card
    }

    internal fun buildAddressRow(e: AliasEntry): View {
        val p = palette
        val card = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 20f, shadowDp = 4f, pressOverlay = true)
        card.setContentPadding(14, 12, 8, 12)
        card.contentDescription = "Address ${e.address}. Tap to copy, long press to add a note."
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        card.addView(row, FrameLayout.LayoutParams(MP, WC))

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val addr = t(e.address, 13f, p.ink, monoBold).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(addr)
        val date = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(e.createdAt))
        val meta = if (e.note.isBlank()) date else "$date · ${e.note}"
        val metaTv = t(meta, 11.5f, if (e.note.isBlank()) p.inkMuted else p.inkSecondary).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(metaTv, llp(MP, WC, top = 4))
        row.addView(texts, LinearLayout.LayoutParams(0, WC, 1f))

        val pin = NeuIconButton(
            this, p, R.drawable.ic_pin, if (e.pinned) "Unpin address" else "Pin address", 36, 16,
            fill = if (e.pinned) p.accentSoft else p.bgSurface,
            tint = if (e.pinned) p.accent else p.inkMuted,
            shadowDp = 2.2f,
        ) { togglePin(e.id) }
        row.addView(pin, LinearLayout.LayoutParams(dpi(36), dpi(36)).apply { marginStart = dpi(4) })

        val copy = NeuIconButton(
            this, p, R.drawable.ic_copy, "Copy address", 38, 17,
            fill = p.accent, tint = p.accentInk, shadowDp = 3f,
        ) { copyEntry(e) }
        row.addView(copy, LinearLayout.LayoutParams(dpi(38), dpi(38)).apply { marginStart = dpi(4) })

        val del = NeuIconButton(
            this, p, R.drawable.ic_trash, "Remove from history", 36, 16,
            fill = p.bgSurface, tint = p.inkMuted, shadowDp = 2.2f,
        ) { requestDelete(e) }
        row.addView(del, LinearLayout.LayoutParams(dpi(36), dpi(36)).apply { marginStart = dpi(2) })

        card.setOnClickListener { copyEntry(e) }
        card.setOnLongClickListener {
            showNoteDialog(e)
            true
        }
        return card
    }

    internal fun field(child: View, heightDp: Int = 54, padH: Int = 14, padV: Int = 0): NeuBox {
        val p = palette
        val box = NeuBox(this, p.bgSurface, p.neuLight, p.neuDark, 16f, shadowDp = 3f, isInset = true)
        box.setContentPadding(padH, padV, padH, padV)
        box.addView(child, FrameLayout.LayoutParams(MP, MP))
        box.layoutParams = LinearLayout.LayoutParams(MP, dpi(heightDp))
        return box
    }

    internal fun tokenField(hint: String, initial: String = ""): Pair<View, EditText> {
        val p = palette
        val et = mkEditText(hint, p, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, tsp(14f), mono = true)
        et.setText(initial)
        val eye = ImageView(this).apply {
            setImageResource(R.drawable.ic_eye)
            tint(p.inkMuted)
            contentDescription = "Show token"
            isClickable = true
            isFocusable = true
            setPadding(dpi(10), dpi(10), dpi(10), dpi(10))
        }
        eye.setOnClickListener {
            val wasVisible = et.inputType and InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ==
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            val sel = et.selectionEnd.coerceAtLeast(0)
            et.inputType = InputType.TYPE_CLASS_TEXT or if (wasVisible) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD
            } else {
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            }
            et.typeface = monoNormal
            et.setSelection(sel.coerceAtMost(et.text.length))
            eye.setImageResource(if (wasVisible) R.drawable.ic_eye else R.drawable.ic_eye_off)
            eye.contentDescription = if (wasVisible) "Show token" else "Hide token"
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(et, LinearLayout.LayoutParams(0, MP, 1f))
        row.addView(eye, LinearLayout.LayoutParams(dpi(40), dpi(40)))
        return Pair(field(row, 54, 12, 0), et)
    }

    // ---------------------------------------------------------------- state helpers

    internal fun showBanner(b: Banner) {
        val id = ++bannerCounter
        banner = b.copy(id = id)
        main.removeCallbacks(bannerDismissRunnable)
        if (b.autoDismiss) main.postDelayed(bannerDismissRunnable, 4500)
    }

    internal fun showBannerAndRender(b: Banner) {
        showBanner(b)
        render()
    }

    internal fun copyToClipboard(address: String) {
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText("DuckMail address", address))
        val setting = prefs.clipTimer
        if (setting != "off") {
            val ms = (setting.toLongOrNull() ?: 0L) * 1000L
            if (ms > 0L) {
                main.postDelayed({
                    runCatching {
                        val current = cm.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(this)?.toString()
                        if (current == address) cm.clearPrimaryClip()
                    }
                }, ms)
            }
        }
    }

    internal fun clipLabel(setting: String): String = when (setting) {
        "30" -> "30 s"
        "120" -> "2 min"
        else -> "never"
    }

    internal fun copyEntry(e: AliasEntry) {
        copyToClipboard(e.address)
        val pid = poolId
        if (pid != null) {
            val idx = entries.indexOfFirst { it.id == e.id }
            if (idx >= 0) {
                entries[idx] = entries[idx].copy(copies = entries[idx].copies + 1)
                store.saveEntries(pid, entries)
            }
        }
        val msg = if (prefs.clipTimer == "off") "Copied" else "Copied · clipboard clears in ${clipLabel(prefs.clipTimer)}"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    internal fun togglePin(id: String) {
        val pid = poolId ?: return
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return
        entries[idx] = entries[idx].copy(pinned = !entries[idx].pinned)
        store.saveEntries(pid, entries)
        render()
    }

    internal fun requestDelete(e: AliasEntry) {
        if (prefs.confirmDelete) showDeleteConfirm(e) else deleteEntry(e.id)
    }

    internal fun deleteEntry(id: String) {
        val pid = poolId ?: return
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return
        val removed = entries.removeAt(idx)
        store.saveEntries(pid, entries)
        showBanner(Banner("Removed ${removed.address}", Tone.INFO, actionLabel = "Undo", action = {
            if (poolId == pid && entries.none { it.id == removed.id }) {
                entries.add(idx.coerceIn(0, entries.size), removed)
                store.saveEntries(pid, entries)
            }
        }))
        render()
    }

    internal fun requestClearHistory() {
        if (entries.isEmpty()) return
        showClearHistoryDialog()
    }

    internal fun doClearHistory() {
        val pid = poolId ?: return
        val snap = entries.toList()
        entries.clear()
        store.saveEntries(pid, entries)
        searchQuery = ""
        showBanner(Banner("History cleared. Today's usage count is kept.", Tone.OK, actionLabel = "Undo", action = {
            if (poolId == pid) {
                entries.clear()
                entries.addAll(snap)
                store.saveEntries(pid, entries)
            }
        }))
        render()
    }

    internal fun saveNote(id: String, raw: String) {
        val pid = poolId ?: return
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return
        entries[idx] = entries[idx].copy(note = raw.trim().take(80))
        store.saveEntries(pid, entries)
        render()
    }

    // ------------------------------------------------------------ external apps

    internal fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, "No browser available to open $url", Toast.LENGTH_LONG).show() }
    }

    internal fun openDuckDuckGoForSignup() {
        val launch = packageManager.getLaunchIntentForPackage("com.duckduckgo.mobile.android")
        if (launch != null) {
            val opened = runCatching { startActivity(launch) }.isSuccess
            if (opened) {
                Toast.makeText(
                    this,
                    "In DuckDuckGo: menu → Settings → Email Protection",
                    Toast.LENGTH_LONG,
                ).show()
                return
            }
        }
        openUrl("https://play.google.com/store/apps/details?id=com.duckduckgo.mobile.android")
    }

    internal fun openEmailApp() {
        val intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, "No email app found — copy the passphrase from your email.", Toast.LENGTH_LONG).show()
        }
    }

    internal fun saveTokenAndCheck(tok: String) {
        val same = tok == token
        val saved = runCatching { tokenStore.save(tok) }.isSuccess
        if (!saved) {
            showBannerAndRender(
                Banner(
                    "Couldn't store the token securely on this phone. Try again, or check that the device has a working lock screen/keystore.",
                    Tone.ERROR,
                    autoDismiss = false,
                ),
            )
            return
        }
        if (!same) switchPool(tok)
        searchQuery = ""
        inFlight = false
        banner = Banner("Checking your token…", Tone.INFO, autoDismiss = false, id = ++bannerCounter)
        main.removeCallbacks(bannerDismissRunnable)
        render()
        io.execute {
            val res = DuckApi.checkToken(tok)
            main.post {
                if (isFinishing || isDestroyed) return@post
                if (token != tok) return@post
                when (res) {
                    CheckResult.Valid -> showBannerAndRender(Banner("Connected — your token works.", Tone.OK))
                    CheckResult.Rejected -> showBannerAndRender(
                        Banner(
                            "DuckDuckGo rejected this token. Copy the full Authorization header value and try again.",
                            Tone.ERROR,
                            actionLabel = "Change token",
                            action = { showTokenDialog() },
                            autoDismiss = false,
                        ),
                    )
                    CheckResult.RateLimited -> showBannerAndRender(
                        Banner("Token saved. DuckDuckGo is rate-limiting right now, so it couldn't be verified.", Tone.INFO),
                    )
                    CheckResult.NetworkError -> showBannerAndRender(
                        Banner("Token saved. Couldn't reach DuckDuckGo to verify it.", Tone.INFO),
                    )
                    is CheckResult.HttpError -> showBannerAndRender(
                        Banner("Token saved, but verification returned HTTP ${res.code}.", Tone.INFO),
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- creation

    internal fun onPrimaryClick() {
        if (inFlight || token == null || poolId == null) return
        val count = todayCount()
        if (isServerLocked() || count >= 30) return
        val cap = prefs.dailyCap
        when {
            count >= cap -> showSelfCapDialog(count, cap)
            prefs.confirmCreate -> showCreateConfirm(false)
            else -> performCreate(false)
        }
    }

    internal fun performCreate(force: Boolean) {
        val tok = token ?: return
        val pid = poolId ?: return
        if (inFlight) return
        val count = todayCount()
        if (count >= 30) return
        if (!force && (isServerLocked() || count >= prefs.dailyCap)) return
        inFlight = true
        banner = null
        main.removeCallbacks(bannerDismissRunnable)
        render()
        io.execute {
            val res = DuckApi.createAlias(tok)
            main.post {
                if (isFinishing || isDestroyed) return@post
                onCreated(tok, pid, res)
            }
        }
    }

    internal fun onCreated(tokUsed: String, pidUsed: String, res: CreateResult) {
        inFlight = false
        val poolMatches = token == tokUsed && poolId == pidUsed
        if (res is CreateResult.Success) {
            // Record the address even if the user switched or removed the token mid-flight:
            // the creation already consumed one of DuckDuckGo's daily slots.
            val entry = AliasEntry(UUID.randomUUID().toString(), res.address, "", System.currentTimeMillis(), 0, false)
            val list = if (poolMatches) entries else store.loadEntries(pidUsed)
            list.add(0, entry)
            store.saveEntries(pidUsed, list)
            store.addUsage(pidUsed)
            store.clearServerLimit(pidUsed)
            if (poolMatches) {
                entries = list
                if (prefs.autoCopy) copyToClipboard(res.address)
                searchQuery = ""
                val msg = if (prefs.autoCopy) {
                    "New address created and copied: ${res.address}"
                } else {
                    "New address created: ${res.address}"
                }
                showBanner(Banner(msg, Tone.OK))
                render(scrollToHeader = true)
            } else {
                showBannerAndRender(
                    Banner(
                        "An address created with the previous token was saved to that token's history: ${res.address}",
                        Tone.INFO,
                    ),
                )
            }
            return
        }
        if (!poolMatches) {
            render()
            return
        }
        when (res) {
            CreateResult.TokenRejected -> {
                showBannerAndRender(
                    Banner(
                        "Your DuckDuckGo token was rejected or expired. Paste a fresh Authorization value to continue.",
                        Tone.ERROR,
                        actionLabel = "Change token",
                        action = { showTokenDialog() },
                        autoDismiss = false,
                    ),
                )
            }
            CreateResult.LimitReached -> {
                store.setServerLimitDay(pidUsed, store.dayKey())
                showBannerAndRender(
                    Banner(
                        "DuckDuckGo says this account has reached its 30-address daily limit. Try again after midnight, or use Try anyway to check.",
                        Tone.ERROR,
                        autoDismiss = false,
                    ),
                )
            }
            is CreateResult.HttpError -> {
                showBannerAndRender(
                    Banner("Server error (HTTP ${res.code}). Nothing was created — try again in a moment.", Tone.ERROR, autoDismiss = false),
                )
            }
            CreateResult.NetworkError -> {
                showBannerAndRender(
                    Banner("Network error — check your connection, then try again.", Tone.ERROR, autoDismiss = false),
                )
            }
            CreateResult.Unexpected -> {
                showBannerAndRender(
                    Banner("Unexpected response from DuckDuckGo. Nothing was added to your list.", Tone.ERROR, autoDismiss = false),
                )
            }
            else -> Unit
        }
    }
}
