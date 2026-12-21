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

## Download

Builds are produced by GitHub Actions and attached to the rolling `latest` release:

**https://github.com/Monkey453qw/duckmail-android/releases/latest/download/DuckMail.apk**

On your phone, open the link in a browser and allow installing unknown apps for that
browser when prompted. Updates install over the old version (same signing key).

## Getting your DuckDuckGo token

1. Have an active Email Protection account (sign up at `duckduckgo.com/email` and verify
   your real email).
2. On a computer, sign in at `duckduckgo.com/email` and open DevTools (`F12`) → **Network**.
3. Click **"Generate Private Duck Address"** (this creates one address on your account).
4. Find the `POST` request to `quack.duckduckgo.com/api/email/addresses`.
5. Copy its `Authorization` header value (`Bearer eyJ…`) — or just the part after `Bearer`.

Treat the token like a password. If the app starts saying the token was rejected (401),
repeat these steps for a fresh token. Phone browsers don't have a Network tab, so use a
computer.

## Using DuckMail

- **Add token** on first launch: paste the value (with or without `Bearer `). The app
  verifies it without creating an address.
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
  change/remove token.
- **Per-token storage**: history and daily usage are namespaced by a hash of the token, so
  different accounts/tokens on the same phone never mix.

## What the app does *not* do

- No account signup and no custom prefix selection (the API has no signup endpoint; the
  prefix is random; a custom username is only chosen once at
  `duckduckgo.com/email/choose-address`).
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
