# DuckMail — Design Specification

Status: **design approved for discussion; implementation not started.**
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
| Version | `1.0.0` (versionCode 1) |
| minSdk | **31 (Android 12)** |
| target / compile SDK | 34 |
| ABI | none — pure Kotlin, no native `.so` → runs on **arm64-v8a** and all others |
| Permissions | `INTERNET` only |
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

## 5. Storage & security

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

1. `ubuntu-latest`, Temurin **JDK 17**, `android-actions/setup-android@v3` +
   install `platforms;android-34` & `build-tools;34.0.0`,
   `gradle/actions/setup-gradle@v4` pinned to **Gradle 8.7**
   (golden combo: Gradle 8.7 + AGP 8.5.2 + Kotlin 1.9.24).
2. `gradle assembleRelease` (signed).
3. Uploads `DuckMail.apk` as an artifact **and** creates/updates a rolling GitHub
   Release tagged `latest` with asset **`DuckMail.apk`** → permanent download
   link:
   `https://github.com/Monkey453qw/duckmail-android/releases/latest/download/DuckMail.apk`
4. `permissions: contents: write`.

**Signing:** a release keystore `keystore/duckmail-release.p12` (PKCS12, generated
with `openssl`, random password kept in the repo) is committed. It's a personal
app on a public repo, and a fixed key means every new build installs as an update
over the old one (no uninstall needed). Documented in the README.

## 8. Files to be created

```
.github/workflows/build.yml
.gitignore
LICENSE (MIT)
README.md
settings.gradle.kts · build.gradle.kts · gradle.properties
keystore/duckmail-release.p12
app/build.gradle.kts · app/proguard-rules.pro
app/src/main/AndroidManifest.xml
app/src/main/java/com/monkey453qw/duckmail/
    MainActivity.kt · SetupActivity.kt
    data/TokenStore.kt · data/AddressStore.kt
    net/DuckApi.kt · net/ApiResult.kt
    ui/AddressAdapter.kt
app/src/main/res/
    layout/{activity_main,activity_setup,item_address}.xml
    values/{strings,colors,themes}.xml · values-night/colors.xml
    drawable/{ic_launcher_foreground,ic_launcher_background,ic_settings,ic_delete}.xml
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
