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

## Download

Builds are produced by GitHub Actions and attached to the rolling `latest` release:

**https://github.com/Monkey453qw/duckmail-android/releases/latest/download/DuckMail.apk**

On your phone, open the link in a browser and allow installing unknown apps for that
browser when prompted. Updates install over the old version (same signing key).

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
- **Create new @duck.com address**: DuckDuckGo generates a random address (custom prefixes
  are only offered once at signup). Asks for confirmation by default, with a
  "Don't ask again" switch.
- **Self-cap**: default 30/day; adjustable 1–30 in Settings. Reaching it offers
  "Create anyway" (up to DuckDuckGo's 30/day limit).
- **Address rows**: tap to copy (optional clipboard auto-clear after 30 s or 2 min),
  copy button, pin, remove from history, long-press to add/edit a note.
- **Search** appears once you have more than three addresses.
- **Clear history**: confirmation dialog; clears only the local list, keeps today's usage
  count, and offers Undo for a few seconds. Addresses stay active at DuckDuckGo.
- **Settings** (⋯ menu): theme, high contrast, text size, confirmation prompts,
  auto-copy, clipboard timer, daily self-cap, single-delete confirmation, clear history,
  change/remove token (sign in with Duck Address or paste manually).
- **Phone-only sign-in**: "Sign in with Duck Address" emails a one-time passphrase and
  exchanges it for the token directly with DuckDuckGo; no computer or third-party site.
- **Per-token storage**: history and daily usage are namespaced by a hash of the token, so
  different accounts/tokens on the same phone never mix.

## What the app does *not* do

- No account signup inside DuckMail (sign up for free in the DuckDuckGo Browser app:
  Settings → Email Protection) and no custom prefix selection for new private addresses
  (the API has no signup endpoint; each private prefix is random; a custom personal
  username is only chosen once at signup).
- No remote deletion (the source has no delete endpoint; only pause/resume on the website).
- No auto-retries on create (each POST would burn a new address).
- No telemetry, no token logging, no cloud backup (`allowBackup=false`, backup rules exclude
  preferences), no shared/pooled token or backend.

## Caveats

- `quack.duckduckgo.com` is an internal endpoint used by DuckDuckGo's apps, not a
  documented public API — it could change or rate-limit without notice. DuckDuckGo caps
  private address creation at **30 per day** per account.
- DuckMail is not affiliated with DuckDuckGo.

## Building

The included workflow (`.github/workflows/build.yml`) runs on `ubuntu-latest` with Temurin
JDK 17, Android SDK platform 34 + build-tools 34.0.0, and Gradle 8.7 (AGP 8.5.2, Kotlin
1.9.24), builds `assembleRelease`, uploads the APK artifact, and refreshes the `latest`
release asset `DuckMail.apk`. Push to `main` (or run the workflow manually) to rebuild.

**Signing:** the release build is signed with `keystore/duckmail-release.p12` (PKCS12,
alias `duckmail`); its password is in `app/build.gradle.kts`. This is a personal app on a
public repo — the fixed key keeps updates installing cleanly over older versions. If you
fork and publish your own builds, generate your own keystore.

## Storage & security

- Token: encrypted with AES-256-GCM using a non-exportable Android Keystore key
  (`duckmail_token_key`) and stored in private `SharedPreferences("duckmail_secure")`.
  Decryption failure (e.g. backup restore) wipes the ciphertext and treats the token as
  missing.
- Addresses and usage: private `SharedPreferences("duckmail_pools")`, keys
  `pool.<hash>.addresses`, `pool.<hash>.usage`, `pool.<hash>.limitDay`. The raw token is
  never used as a storage key.
- Only permission: `INTERNET` (plus `ACCESS_NETWORK_STATE`). HTTPS only, cleartext
  disabled, no logs of token or API responses.

## License

MIT — see [LICENSE](LICENSE). Full design notes are in [DESIGN.md](DESIGN.md).
