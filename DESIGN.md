# DuckMail — Design Specification

Status: **implemented — v1.4.2 in this repository** (single-activity neumorphic UI per the
approved prototype; see section 4A for the additional agreed behaviours and section 4B
for the v1.4.0 read-only Mailbox; v1.4.1 adds strict TLS host name verification to IMAP;
v1.4.2 adds HTTP proxy support for IMAP and API calls).
Source of API facts: DuckDuckGo Android tag `5.308.0`
(`https://github.com/duckduckgo/Android/archive/refs/tags/5.308.0.zip`).

---

## 1. What the source tells us (API facts)

From `app/.../email/api/EmailService.kt`, `AppEmailManager.kt`, and
`autofill/.../DuckAddressStatusManagementService.kt`:

| Call | Details |
|---|---|
| **Create alias** | `POST https://quack.duckduckgo.com/api/email/addresses` — header `Authorization: Bearer <token>`, empty body, **no other headers needed**. Response: `{"address":"<prefix>"}`; the app appends `@duck.com` (`DUCK_EMAIL_DOMAIN`). Blank address = treat as failure. |
| Status (optional, not v1) | `GET` / `PUT` same URL with `?address=<prefix>&active=true\|false` — the DDG app strips `@duck.com` before sending. 404 = unknown address. |
| No delete / no signup | Nothing in the source can create an account or remotely delete an alias. |

Source design points mirrored in the app:

- `Bearer ` prefix is added to the raw token.
- Each POST creates a **new unique alias** — so never auto-retry a POST, since it
  could burn an extra alias.
- The token is long-lived and may expire (401 ⇒ re-fetch from the browser).

### How to get the DuckDuckGo token (app needs this)

1. Have an active Email Protection account — sign up at `duckduckgo.com/email` with
   a real email and verify it.
2. In a desktop browser, log in at `duckduckgo.com/email`, open DevTools (`F12`) →
   **Network** tab.
3. On the page click **"Generate Private Duck Address"**.
4. Find the `POST` request to `quack.duckduckgo.com/api/email/addresses`.
5. Copy the `Authorization` header value: `Bearer eyJ...` — that whole value (or
   just the part after `Bearer`) is the token.

Notes: easiest on a computer (phone browsers lack a Network tab); treat the token
like a password; if the app starts returning 401, repeat for a fresh token.

---

## 2. Repository

- **`https://github.com/Monkey453qw/duckmail-android`** — public, branch `main`,
  MIT license.
- Commits authored as `Monkey453qw <136063642+Monkey453qw@users.noreply.github.com>`.
- Public repo = token is **not** stored there; the app is self-contained.

## 3. App identity & compatibility

| | |
|---|---|
| Name | **DuckMail** |
| Package | `com.monkey453qw.duckmail` |
| Version | `1.4.2` (versionCode 8) |
| minSdk | **31 (Android 12)** |
| target / compile SDK | 34 |
| ABI | none — pure Kotlin, no native `.so` → runs on **arm64-v8a** and all others |
| Permissions | `INTERNET`, `ACCESS_NETWORK_STATE`, `REQUEST_INSTALL_PACKAGES` (in-app updater only) |
| Deps | **zero** third-party libs (framework widgets, `HttpURLConnection`, `org.json`, SharedPreferences, Android Keystore) |
| Backup | `allowBackup=false` (token never goes to Google cloud backup) |
| Cleartext | disabled (HTTPS only) |

## 4. UI (plain Android widgets, Day/Night)

### Setup screen
Shown automatically on first launch, and reachable from the ⚙ icon.

- Short "How to get your token" hint (duckduckgo.com/email → DevTools → Network →
  Generate Private Duck Address → POST to
  `quack.duckduckgo.com/api/email/addresses` → copy `Authorization` value).
- Password-style input, accepts `Bearer eyJ...` **or** just the token (strips
  prefix + whitespace), Save button.
- "Remove token" button if one is saved.

### Main screen
- Title bar "DuckMail" + ⚙ (Change token / Remove token).
- Big primary button **"Create new @duck.com address"** → shows "Creating…"
  (disabled) → on success the new address appears at the top of the list and a
  toast confirms.
- Header **"Your addresses (N)"** + **"Clear history"** action (only when the
  list is non-empty).
- List rows: `xxxxx@duck.com` + local date/time `2026-12-21 22:44`.
  - **Tap** → copy address to clipboard + toast "Copied".
  - **Delete ✕** on the row → confirm dialog → removes that one entry.
- Empty state text when no addresses yet.
- **Clear history** → confirmation dialog: *"Clear all addresses from history?
  This only clears the list on this phone — the addresses stay active and
  DuckDuckGo still knows about them."* → [Clear] [Cancel].
- Errors:
  - `401/403` → "Your DuckDuckGo token was rejected or expired." with a button
    to open Setup.
  - `429` → "DuckDuckGo is rate-limiting requests. Try again in a bit."
  - other HTTP → "Server error (HTTP nnn)."
  - IO/timeout → "Network error — check your connection."
- Rotation-safe (`configChanges` for orientation/screenSize, no lost in-flight
  request state).

## 4A. Implemented v1.0.0 behaviour (per final prototype + agreements)

The sections above describe the original minimal plan. The shipped app implements the
agreed neumorphic prototype and these additions:

- **Screens**: `MainActivity` (single activity, all views built in code) hosts the top bar
  (brand → About, theme toggle, ⋯ menu), the setup panel (when no token is saved), the
  daily usage card, the floating + New pill, banners, search, and the address list. Dialogs are
  custom `Dialog` panels: create confirmation, self-cap, token add/change/remove, remove one,
  clear history, note editor, About, and Settings.
- **Create is random**: each POST lets DuckDuckGo generate the address; no custom prefix
  (custom username exists only once at signup on `duckduckgo.com/email/choose-address`).
- **Confirmation**: default ON before each creation, with a "Don't ask again" switch that
  turns `confirmCreate` off. Self-cap overflow and "Try anyway" (after a server limit) go
  through the same confirmation when enabled.
- **Daily limit management**:
  - Successful creations are timestamped in `pool.<id>.usage` (pruned after 48 h) and
    counted per local calendar day. Only 2xx with a non-blank `address` counts.
  - Usage card shows `used / self-cap · left`, progress bar, warning at ≤ 5 left, and
    "resets after local midnight".
  - Self-cap setting `dailyCap` default 30, adjustable 1–30. At the cap the + New pill
    opens a dialog with "Create anyway" (up to DuckDuckGo's 30/day), "Raise self-cap in
    Settings", Cancel. At 30 local creations the button is disabled for the day.
  - `429` or body containing `max_number_of_addresses_reached` / `maximum of 30` stores
    `pool.<id>.limitDay = today` (per-token lock until next local midnight) and shows an
    error banner; the usage card offers "Try anyway" (single manual attempt) while the
    local count is below 30. No automatic retries ever.
- **Phone-only sign-in (v1.1.0)**: the setup card leads with **Sign in with Duck Address**
  and offers **Paste token manually** as an alternative for desktop DevTools users.
  Sign-in talks only to DuckDuckGo (`quack.duckduckgo.com`), no third-party service:
  - Step 1: user enters their personal `@duck.com` address (not a generated private one).
    DuckMail normalizes it to the 3–30 lowercase alphanumeric username and calls
    `GET /api/auth/loginlink?user=<username>` to have DuckDuckGo email a one-time passphrase.
  - Step 2: user pastes either the four-word passphrase (spaces/hyphens/quotes accepted)
    or the whole sign-in link (`.../email/login?otp=...&user=...`, parser extracts both).
    DuckMail calls `GET /api/auth/login?otp=<otp>&user=<username>`, reads `token`, then calls
    `GET /api/email/dashboard` with `Authorization: Bearer <login token>` and reads
    `user.access_token` — the same access token the web app uses for `POST /addresses`.
  - The resulting token goes through the same encrypted save + non-destructive check path.
  - Errors are shown inline in the dialog: unrecognized Duck Address, invalid/expired
    passphrase, extra verification/challenge required, rate limited, network, HTTP code.
  - A "Get DuckDuckGo Browser" button launches the DuckDuckGo Browser app if installed
    (`com.duckduckgo.mobile.android`), else its Play Store page, so the user can create a
    personal Duck Address on the phone (Settings → Email Protection). "Open email app" and
    "Resend email" help with the passphrase step.
  - No signup endpoint is called by DuckMail itself; account creation stays in DuckDuckGo's
    own app/website.

- **Token check after saving a token** is a non-destructive `GET addresses?address=…`:
  401/403 → rejected banner with "Change token"; other responses → saved/connected.
- **Per-token pools**: `poolId = first 16 hex chars of SHA-256(normalized token)`. Keys
  `pool.<poolId>.addresses`, `pool.<poolId>.usage`, `pool.<poolId>.limitDay` in
  `SharedPreferences("duckmail_pools")`. Clear history clears only `.addresses` (keeps
  usage and lock state; Undo available briefly). Removing the token keeps the pool data so
  re-adding the same token restores it. No shared/embedded token or backend.
- **Floating "+ New" pill (v1.2.0)**: the create button moved from the top of the screen
  to a rounded neumorphic pill pinned to the bottom centre (`+ New` text only, no icon),
  disabled when locked/in-flight and showing a spinner while creating. Content gets bottom
  padding so the pill never covers the last card.
- **Address list (v1.2.0)**: pinned first then newest. Each row is wrapped in
  `SwipeActionRow`: **swipe right to pin/unpin**, **swipe left to remove from history**
  (confirm optional, default off, with Undo banner). Per-row pin/copy/delete icons were
  removed; tap copies to clipboard (optional auto-clear after 30 s / 2 min), long-press
  opens the styled address-actions panel (copy, note, pin/unpin, remove). Search when
  > 3 addresses.
- **Styled menus (v1.2.0)**: the ⋯ overflow menu is a neumorphic panel built with the same
  `showPanel`/`NeuButton` components as the other dialogs instead of the system `PopupMenu`.
- **Lifecycle-independent creation (v1.2.0)**: `AppGraph` (owned by `DuckMailApp`) holds
  `CreationManager`, `AuthManager`, the single-thread executors and the `AddressStore`.
  `CreationManager` runs the single POST, persists the address + usage synchronously
  (`commit()`) and delivers the outcome to the attached Activity; if none is attached
  (rotation, background, recreation) the outcome is queued and delivered on the next
  attach. `performCreate` refuses a second POST while one is in flight. No automatic retry
  of the POST after process death.
- **Verify-before-save tokens (v1.2.0)**: `AuthManager` checks a candidate token with the
  non-destructive GET first; only `Valid` results are encrypted and committed via
  `TokenStore.save` (which returns `Boolean`). Rejected tokens are never saved and the
  existing working token/pool stays active. If verification is impossible (network, 429,
  HTTP error) the token is not saved and the banner offers an explicit "Save anyway".
- **Persistence checks (v1.2.0)**: `AddressStore` writes and `TokenStore` writes use
  `commit()` and return success; pin/delete/note/clear-history/reveal-error paths revert
  in-memory changes and show an error banner when a write fails.
- **Contrast (v1.2.0)**: dark `inkMuted` `#808A9D`, light `inkMuted` `#666D7B`, plus
  `accentText` and adjusted light accent/danger so normal text meets WCAG AA 4.5:1 in both
  themes; `PaletteContrastTest` enforces the ratios.
- **Settings**: theme Light/Dark, high contrast, text size (Compact/Default/Large), confirm
  before creating, auto-copy new address, clipboard clear timer, daily self-cap stepper,
  confirm before deleting one address, clear history, change/remove token, and About.
- **v1.3.0**: light accent changed to bright orange `#F97316` / `#FB923C` with dark ink
  `#2B1400` (≥ 6.2:1) for the floating + New pill and primary buttons; controls use
  `accentInk` for selected/on thumbnails. First-launch-per-process `SplashOverlay` shows the
  logo, name and **Made by Vishesh** credit with a short fade/scale intro and fade-out
  (static + brief when Reduce motion is on). `About & updates` (from Settings, menu, or
  brand button) lists version/build/package, developer **Vishesh (@Monkey453qw)**, repo,
  releases, issue tracker and MIT license, and drives the app-scoped `Updater`.
- **In-app updater (v1.3.0)**: `AppInfo` holds repo/update URLs; CI publishes
  `DuckMail.version` (`versionName`/`versionCode`) alongside the APK and checksum.
  `Updater` (single-thread `updateIo`, no automatic checks) fetches the version file,
  compares numeric versions + versionCode, downloads the APK to `cache/updates/`, checks
  the SHA-256 from the published `.sha256` (deleting on mismatch), then installs via
  `ApkProvider` (non-exported ContentProvider with `grantUriPermissions`, filename-validated,
  confined to `cache/updates/`) and Android's package installer. Missing unknown-source
  permission opens `ACTION_MANAGE_UNKNOWN_APP_SOURCES` and shows a note to retry.
- **Error banners**: token rejected (action Change token), server limit (lock + Try anyway),
  other HTTP `Server error (HTTP n). Nothing was created`, network error, unexpected
  response. Errors persist until the next action; OK/INFO banners auto-dismiss (~4.5 s).
- **v1.4.0 Mailbox (read-only)**: native read-only mail capture ported from the fixed
  mailbox prototype, opened from the top-bar envelope button, the ⋯ menu, or an address
  action ("View mail for this address"). A second Activity, `MailboxActivity`, hosts the
  list, reader, settings and a 7-step setup wizard built from the same neumorphic widgets
  and palette (orange light theme / blue dark theme, `accentBorder` for accent-themed
  controls and the OTP chip border).
  - **Read-only by construction**: the IMAP client (`ImapClient`) issues only `EXAMINE`,
    `UID SEARCH`, `UID FETCH ... BODY.PEEK[...]`, `LOGIN`, `STARTTLS` and `LOGOUT`;
    TLS and STARTTLS sockets set `endpointIdentificationAlgorithm = "HTTPS"` so the
    certificate must match the configured IMAP host;
    `validateConfig` rejects control characters in credentials. There are deliberately no
    Reply, Reply-All, Forward, Compose, Send or Drafts actions, and no action deletes,
    expunges, moves, flags or marks read on the server. Deleting a message, clearing cached
    mail, or changing retention only touches the local cache.
  - **Sync**: direct from phone to the user's own IMAP inbox with their own app password
    (never a shared/embedded token or backend). Sync runs only when Mailbox opens or the
    user taps Refresh (no background worker, push, notifications or attachment download).
    Headers are fetched first, then full messages only when a selected alias matches;
    same `Message-ID` copies across folders are deduplicated; UID cursors are tracked per
    folder and UIDVALIDITY. Cached mail expires after `retentionDays` (default 7, 1–90)
    plus `cooldownHours` grace (default 24, 1–72); kept messages are exempt.
  - **Mailbox UI fixes from the prototype**: sanitized HTML reader (`ReaderSanitizer`
    whitelist; scripts/styles/forms/frames/containers dropped, event handlers/attributes
    stripped, links converted to underlined text without href, images to text
    placeholders; remote images never loaded and flagged); long-press click suppression
    (`suppressClickUntil`) so opening the action sheet never also opens the reader;
    Expiring filter covers `NORMAL` messages with ≤2 days left plus `GRACE`; numeric OTP
    search; sender/address/layout fixes including separate sender address column; swipe
    right = Keep only with Mark read/unread as a separate action; Setup Back preserves all
    unsaved server/provider draft fields (host, port, security, username, password,
    provider) and returns to the prior step; copy-OTP accent border.
  - **OTP extractor** (`OtpExtractor`, pure Kotlin): decodes HTML entities, rejoins digits
    split across inline tags, normalizes digit groups with spaces/hyphens, prefers
    subject/latest/topmost candidates, supports 4–8 digit codes, avoids dates, prices,
    order/reference IDs, phone numbers and years without OTP context, and reports
    multiple-code alternatives with a hint. Pure on-device; no network.
  - **MIME parsing** (`MimeParser`, pure Kotlin): headers, RFC 2047 encoded words,
    multipart/nested multipart, base64/quoted-printable, simple charsets, address
    splitting and attachment metadata (no attachment bodies downloaded into a file).
  - **Storage**: mailbox config/messages/sync cursors live in private
    `SharedPreferences("duckmail_mail")` scoped by token pool id; the IMAP credential is
    AES-256-GCM encrypted with the Android Keystore key `duckmail_mailbox_key` and stored
    in `SharedPreferences("duckmail_mail_secure")`. `Remove mail capture` wipes credentials,
    settings and cached mail for that pool but keeps the aliases. Clearing cached mail or
    changing retention never touches the server. Settings allow pausing capture, showing/
    hiding OTPs in the list, editing server/aliases/folders, retention/grace steppers,
    local-store summary, test connection, clear cache, reset sync state and remove capture.
- **Theme**: `Palette.of(dark, highContrast)` light/dark colors; neumorphic surfaces drawn
  by `NeuDrawable` (raised dual shadows / inset gradient), `NeuSwitch`, `BarView`,
  segmented controls, and framework-widget-only components; no XML layouts for screens.

## 5. Storage & security (updated for pools)

- **Token** → `SharedPreferences("duckmail_secure")` (AES-256-GCM via Android Keystore).
- **Pools** → `SharedPreferences("duckmail_pools")` per-token JSON/meta as in 4A; never
  sent anywhere. Backup disabled (`allowBackup=false`, `fullBackupContent=false`,
  `dataExtractionRules` excludes shared prefs from cloud backup/device transfer).
- Permission list in the manifest: `INTERNET`, `ACCESS_NETWORK_STATE`, and
  `REQUEST_INSTALL_PACKAGES` (only for the user-initiated in-app updater).

## 5A. Original storage notes

- **Token** → `SharedPreferences("duckmail_secure")`, value =
  Base64(IV ‖ ciphertext), AES-256-GCM key generated in **Android Keystore**
  (alias `duckmail_token_key`, non-exportable, no user-auth requirement so it
  works smoothly). Decrypt failure (e.g. restored backup / key invalidated) →
  token treated as missing, ciphertext wiped. Never logged, never in the address
  list.
- **Address list** → `SharedPreferences("duckmail_data")`, key `addresses` = JSON
  array `[{"address":"a-b-c@duck.com","createdAt":1766340000000}]`, newest
  first. Local-only; never sent anywhere.
- No logging of token or responses; no telemetry.

## 6. Networking

`DuckApi.createAlias(token)`:

- `POST https://quack.duckduckgo.com/api/email/addresses`,
  `Authorization: Bearer <token>`, `Accept: application/json`,
  `User-Agent: DuckMail/1.0 (Android)`, empty body (Content-Length 0).
- Connect/read timeouts 15 s; single background thread
  (`Executors.newSingleThreadExecutor`) → result posted back to UI thread.
- 2xx → parse `address`, require non-blank, return `prefix + "@duck.com"`.
- 401/403 → `TokenRejected`; 429 → `RateLimited`; other → `HttpError(code)`;
  `IOException` → `NetworkError`.
- **No automatic retries** (POST is not idempotent).

## 7. Build (GitHub Actions — no local Android toolchain needed)

`.github/workflows/build.yml`, triggered on push to `main`, tag push, and
`workflow_dispatch`:

1. `ubuntu-latest`, Temurin **JDK 17**, the runner's preinstalled Android SDK
   (`ANDROID_HOME`, no `setup-android` action — its v3 SDK bootstrap fails on the
   current runner image), install `platforms;android-34` & `build-tools;34.0.0`,
   `gradle/actions/setup-gradle@v4` with **Gradle 8.7**
   (golden combo: Gradle 8.7 + AGP 8.5.2 + Kotlin 1.9.24).
2. `gradle assembleRelease` (signed).
3. Uploads `DuckMail.apk` as an artifact **and** creates/updates a rolling GitHub
   Release tagged `latest` with asset **`DuckMail.apk`** → permanent download
   link:
   `https://github.com/Monkey453qw/duckmail-android/releases/latest/download/DuckMail.apk`
4. `permissions: contents: write`.

**Signing (v1.2.0, rotated):** the original `keystore/duckmail-release.p12` and its
hardcoded password were removed from the repository after audit finding RS-SEC-001 and
are treated as compromised. A new PKCS12 key lives only in GitHub Actions secrets
(`DUCKMAIL_KEYSTORE_BASE64`, `DUCKMAIL_KEYSTORE_PASSWORD`, `DUCKMAIL_KEY_ALIAS`,
`DUCKMAIL_KEY_PASSWORD`). CI decodes it to a temporary file, Gradle reads `DUCKMAIL_*`
environment variables (release builds fail when signing is not configured), and the file
is deleted afterwards. Because the key changed, v1.2.0 requires a one-time
uninstall/reinstall over v1.0.x/v1.1.0; later builds update normally.

**CI hardening (v1.2.0):** third-party Actions pinned to full commit SHAs; workflow-level
`contents: read` with write permission only on the publish job; `build` runs unit tests,
Android Lint (`abortOnError = true`), signed `assembleRelease`, `apksigner verify` and
writes `DuckMail.apk.sha256`; `publish` checks the checksum before updating the `latest`
release and only runs on `main`/manual dispatch. Gradle wrapper has
`distributionSha256Sum`.

## 8. Files to be created

```
.github/workflows/build.yml
.gitignore · LICENSE (MIT) · README.md · DESIGN.md
settings.gradle.kts · build.gradle.kts · gradle.properties
gradlew · gradle/wrapper/{gradle-wrapper.jar,gradle-wrapper.properties}
keystore/duckmail-release.p12
app/build.gradle.kts · app/proguard-rules.pro
app/src/main/AndroidManifest.xml
app/src/main/java/com/monkey453qw/duckmail/
    MainActivity.kt          (state, rendering, creation flow, storage actions)
    MainDialogs.kt           (settings, token, confirm, note, about/updates, menu)
    AppInfo.kt · Updater.kt  (repo/developer metadata, update download/verify/install)
    Splash.kt                (one-time entrance animation, "Made by Vishesh")
    MailboxActivity.kt · MailboxScreens.kt · MailboxSetup.kt · MailboxDialogs.kt · MailboxUi.kt
                             (read-only mailbox list/reader/settings/setup UI)
    MailboxManager.kt · ImapClient.kt · MimeParser.kt · MailModels.kt · MailStore.kt
                             (read-only sync, MIME parsing, local mail/credential storage)
    OtpExtractor.kt · ReaderSanitizer.kt (on-device OTP extraction and HTML sanitizer)
    Widgets.kt               (NeuBox, NeuButton, NeuIconButton, BarView, segmented, inputs)
    NeuDrawable.kt · NeuSwitch.kt · Palette.kt · Ui.kt · Prefs.kt
    TokenStore.kt · AddressStore.kt · DuckApi.kt
app/src/main/res/
    values/{strings,colors,themes}.xml
    drawable/ic_*.xml (vector icons + launcher foreground)
    xml/data_extraction_rules.xml
    mipmap-anydpi-v26/ic_launcher.xml
```

## 9. README outline (for the finished app)

What it is · how the endpoint works (with credit that it's an internal DDG API,
not official) · step-by-step token retrieval · install from Releases (allow
unknown sources) · usage (create, tap-copy, delete one, clear history,
change/remove token) · storage/security notes (Keystore, no logs, no telemetry,
`allowBackup=false`) · signing note · rebuild instructions · disclaimer: internal
endpoint may change/rate-limit; token can expire.

## 10. Implementation steps (once started)

1. Create public repo `Monkey453qw/duckmail-android` via GitHub API.
2. Generate the PKCS12 keystore, write all files locally, `git init`/commit/push.
3. Trigger the workflow, poll the Actions run, read logs and fix anything until
   green (each iteration is only a push).
4. Confirm the release + APK download URL work.
5. Revoke/rotate the GitHub token after setup.

**Out of scope for v1 (easy to add later):** per-address active/paused toggle
using the GET/PUT endpoints, labels/notes per address, export/import.

**Defaults chosen (may be vetoed):** app name `DuckMail`, package
`com.monkey453qw.duckmail`, rolling `latest` release with asset `DuckMail.apk`,
local-only clear-history.
