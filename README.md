# DuckMail

A small standalone Android app that creates **DuckDuckGo Email Protection** private
`@duck.com` addresses with your own token and keeps a local list of the ones you've
created. Clearing history empties the list on this phone only — nothing remote.

- Android 12+ (minSdk 31, target/compile SDK 34), pure Kotlin, **zero third-party
  dependencies** (no native `.so` files, so it runs on arm64-v8a and every other ABI).
- Calls the same internal endpoint DuckDuckGo's own clients use:
  `POST https://quack.duckduckgo.com/api/email/addresses` with
  `Authorization: Bearer <token>`.
- You supply your own DuckDuckGo Email Protection token once (paste it in the app;
  it is stored encrypted with Android Keystore and never logged or committed).
- Neumorphic UI with light/dark theme, high contrast, text scaling, and reduced motion.

- **No computer needed**: sign in inside DuckMail with your personal `@duck.com` address;
  DuckDuckGo emails a one-time passphrase and DuckMail gets its own token directly. (Manual
  token paste is still available for people who already have one from desktop DevTools.)
- **v1.3.0**: brighter orange **+ New** pill (visible text contrast ≥ 6:1), an entrance
  splash animation credited to **Vishesh**, and an **About & updates** section in Settings
  with developer/repository links and in-app update checks.

## Download

Builds are produced by GitHub Actions and attached to the rolling `latest` release:

**https://github.com/Monkey453qw/duckmail-android/releases/latest/download/DuckMail.apk**

On your phone, open the link in a browser and allow installing unknown apps for that
browser when prompted.

> **Signing key change (v1.2.0):** the original signing key was committed to this public
> repository and is treated as compromised. It has been removed and replaced with a new key
> held only in GitHub Actions secrets. Builds from v1.2.0 onward install normally over each
> other, but **one-time** they will not install over v1.0.x/v1.1.0: uninstall the old app
> first (its local history is removed with it) and then install v1.2.0. Each release also
> publishes `DuckMail.apk.sha256`; check it with any SHA-256 tool before installing.

## Creating your account and signing in (phone only)

DuckMail does not need a computer. It needs a free DuckDuckGo Email Protection account.

**1. Get a personal `@duck.com` address (once):**

1. Install the **DuckDuckGo Browser** app on your Android phone
   (`com.duckduckgo.mobile.android`).
2. Open it → menu → **Settings** → **Email Protection** → **Get Started**.
3. Pick your personal `@duck.com` address, enter the real email inbox you want mail
   forwarded to, and tap the verification link DuckDuckGo emails you.
4. Remember your personal address (like `yourname@duck.com`). Private addresses that
   DuckMail creates later are different, random addresses — don't sign in with those.

**2. Sign in inside DuckMail:**

1. On DuckMail's setup card, tap **Sign in with Duck Address**.
2. Enter your personal `@duck.com` address.
3. DuckDuckGo emails you a sign-in message. Open it in your email app and copy either
   the **one-time passphrase** (four words) or the whole **sign-in link**.
4. Paste it into DuckMail and tap **Sign in**. DuckMail exchanges it for your access token
   over HTTPS, stores it encrypted with Android Keystore, and verifies it without creating
   an address.

That's it — no DevTools needed.

### Alternative: paste a token manually

If you already have a token from a computer (or prefer to use one):

1. On the computer, sign in at `duckduckgo.com/email` and open DevTools (`F12`) → **Network**.
2. Click **"Generate Private Duck Address"**.
3. Find the `POST` request to `quack.duckduckgo.com/api/email/addresses`.
4. Copy its `Authorization` header value (`Bearer eyJ…`) — or just the part after `Bearer`.
5. In DuckMail tap **Paste token manually** and paste it.

Treat the token like a password. If DuckDuckGo ever rejects it (401), sign in again with
your Duck Address to get a fresh token.

## Using DuckMail

- **Add token** on first launch: tap **Sign in with Duck Address** and enter the one-time
  passphrase from DuckDuckGo's email (or **Paste token manually** with a value from
  DevTools, with or without `Bearer `). Sign-in uses DuckDuckGo's own endpoints
  `api/auth/loginlink`, `api/auth/login`, and `api/email/dashboard` directly from the
  phone; no third-party service is involved. The token is verified without creating an
  address.
- **Today's usage card**: shows `used / self-cap · left`, a progress bar, a warning when
  ≤ 5 remain, and locks for the day if DuckDuckGo reports its 30/day limit.
- **Create new @duck.com address**: the floating **+ New** pill at the bottom of the
  screen asks DuckDuckGo for a random address (custom prefixes are only offered once at
  signup). Asks for confirmation by default, with a "Don't ask again" switch.
- **Self-cap**: default 30/day; adjustable 1–30 in Settings. Reaching it offers
  "Create anyway" (up to DuckDuckGo's 30/day limit).
- **Address rows**: tap to copy (optional clipboard auto-clear after 30 s or 2 min),
  **swipe right to pin/unpin**, **swipe left to remove from history**, long-press for the
  full styled action sheet (copy, note, pin, remove). The ⋯ menu and every dialog use the
  same neumorphic styling as the rest of the app.
- **Search** appears once you have more than three addresses.
- **Clear history**: confirmation dialog; clears only the local list, keeps today's usage
  count, and offers Undo for a few seconds. Addresses stay active at DuckDuckGo.
- **Settings** (⋯ menu): theme, high contrast, text size, confirmation prompts,
  auto-copy, clipboard timer, daily self-cap, single-delete confirmation, clear history,
  change/remove token (sign in with Duck Address or paste manually), **About DuckMail &
  updates** (version, developer Vishesh / `@Monkey453qw`, repository, releases, issue
  tracker, MIT License, and in-app updater).
- **Token safety**: a pasted/signed-in token is verified first and only saved if
  DuckDuckGo accepts it. A rejected token never replaces a working one; if verification
  is impossible (e.g. offline) the current token stays until you explicitly choose
  "Save anyway".
- **Creation survives rotation**: the create request runs in an application-scoped
  manager, not the Activity, and its result is saved to the right account pool even if
  the screen was recreated or the token was switched mid-request.
- **Phone-only sign-in**: "Sign in with Duck Address" emails a one-time passphrase and
  exchanges it for the token directly with DuckDuckGo; no computer or third-party site.
- **Per-token storage**: history and daily usage are namespaced by a hash of the token, so
  different accounts/tokens on the same phone never mix.

## In-app updates

Open **⋯ → Settings → About DuckMail & updates** and tap **Check for updates**. DuckMail
reads the rolling `latest` GitHub release's `DuckMail.version`, downloads `DuckMail.apk`
over HTTPS to app-private cache, verifies it against the published `DuckMail.apk.sha256`,
and hands it to Android's package installer. Nothing is checked or downloaded in the
background. On first use Android asks you to allow "Install unknown apps" for DuckMail
(returns to the About panel to continue); the APK is signed with the same release key, so
Android verifies it again and installs it over the existing app without losing local data.

## What the app does *not* do

- No account signup inside DuckMail (sign up for free in the DuckDuckGo Browser app:
  Settings → Email Protection) and no custom prefix selection for new private addresses
  (the API has no signup endpoint; each private prefix is random; a custom personal
  username is only chosen once at signup).
- No remote deletion (the source has no delete endpoint; only pause/resume on the website).
- No auto-retries on create (each POST would burn a new address).
- **No inbox / received-mail storage**: DuckDuckGo Email Protection only forwards mail to
  your real inbox and exposes no API for reading messages delivered to `@duck.com`
  aliases, and DuckMail has no server or mail client. Storing received mail on the phone
  would require connecting to your real inbox (IMAP) or a backend, which this local-only
  app does not do.
- No telemetry, no token logging, no cloud backup (`allowBackup=false`, backup rules exclude
  preferences), no shared/pooled token or backend.

## Caveats

- `quack.duckduckgo.com` is an internal endpoint used by DuckDuckGo's apps, not a
  documented public API — it could change or rate-limit without notice. DuckDuckGo caps
  private address creation at **30 per day** per account.
- DuckMail is not affiliated with DuckDuckGo.

## Building

The workflow (`.github/workflows/build.yml`) runs on `ubuntu-latest` with Temurin JDK 17,
Android SDK platform 34 + build-tools 34.0.0, and Gradle 8.7 (AGP 8.5.2, Kotlin 1.9.24).
Push to `main` (or run the workflow manually) to rebuild. It is split into two jobs:

1. **build** (read-only token): unit + Robolectric tests, Android Lint (`lintDebug`,
   errors fail the build), signed `assembleRelease`, `apksigner verify`, SHA-256 checksum,
   and `DuckMail.version` (`versionName`/`versionCode` for the in-app updater). Nothing is
   published if tests or lint fail.
2. **publish** (write token, main/manual only): downloads the artifact, verifies the
   SHA-256 checksum, and updates the rolling `latest` release with `DuckMail.apk`,
   `DuckMail.apk.sha256`, and `DuckMail.version`.

Third-party Actions are pinned to full commit SHAs, the Gradle wrapper distribution is
pinned by `distributionSha256Sum`, and `keystore/` is ignored by git.

**Signing:** no keystore or password is stored in this repository. CI decodes the PKCS12
keystore from the repository secret `DUCKMAIL_KEYSTORE_BASE64` (plus
`DUCKMAIL_KEYSTORE_PASSWORD`, `DUCKMAIL_KEY_ALIAS`, `DUCKMAIL_KEY_PASSWORD`) into a
temporary file, passes it to Gradle through `DUCKMAIL_*` environment variables, and deletes
the file afterwards. Release builds fail if signing is not configured. Forks must provide
their own secrets and key.

## Storage & security

- Token: encrypted with AES-256-GCM using a non-exportable Android Keystore key
  (`duckmail_token_key`) and stored in private `SharedPreferences("duckmail_secure")`.
  Decryption failure (e.g. backup restore) wipes the ciphertext and treats the token as
  missing. Writes use `commit()` and their result is checked; a failed save never
  silently replaces a working token.
- Addresses and usage: private `SharedPreferences("duckmail_pools")`, keys
  `pool.<hash>.addresses`, `pool.<hash>.usage`, `pool.<hash>.limitDay`. The raw token is
  never used as a storage key. Writes use `commit()`; if a save fails the UI reports it
  instead of claiming the change was saved.
- Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, and `REQUEST_INSTALL_PACKAGES` (only
  used when you tap **Install update** in About; Android still asks for unknown-app
  install permission). HTTPS only, cleartext disabled, no logs of token or API responses.
- Updates: checked only on user request, fetched from the public GitHub `latest` release,
  SHA-256 verified before install, stored only in app-private cache, never auto-installed.

## License

MIT — see [LICENSE](LICENSE). Designed and developed by **Vishesh** ([@Monkey453qw](https://github.com/Monkey453qw)).
Full design notes are in [DESIGN.md](DESIGN.md).
