# DuckMail

A small standalone Android app that creates **DuckDuckGo Email Protection** private
`@duck.com` addresses and keeps a local list of the ones you've created, with a
"clear history" option that empties the local list only.

> **Status: design only.** No application code, build workflow or signing material
> exists yet. The full specification is in [DESIGN.md](DESIGN.md) and implementation
> has not started.

## Summary

- Android 12+ (minSdk 31, targetSdk 34), pure Kotlin, **zero third-party dependencies**
  (no native `.so` files, so it runs on arm64-v8a and every other ABI).
- Calls the same internal endpoint DuckDuckGo's own clients use:
  `POST https://quack.duckduckgo.com/api/email/addresses` with
  `Authorization: Bearer <token>`.
- You supply your own DuckDuckGo Email Protection token once (paste it in the app;
  it is stored encrypted with Android Keystore and never logged or committed).
- Create an address with one tap, tap to copy, delete a single entry, or **clear
  history** (local list only — nothing remote).
- Built by GitHub Actions; the signed APK is attached to a rolling `latest`
  release at a permanent download URL:
  `https://github.com/Monkey453qw/duckmail-android/releases/latest/download/DuckMail.apk`
  (link becomes live once implementation starts).

## What the app does *not* do

- No account signup (the API in the source has no signup endpoint).
- No remote deletion (the source has no delete endpoint; only pause/resume on the
  website).
- No telemetry, no token logging, no cloud backup (`allowBackup=false`).

## Caveats

- `quack.duckduckgo.com` is an internal endpoint used by DuckDuckGo's apps, not a
  documented public API — it could change or rate-limit without notice.
- Treat the DuckDuckGo bearer token like a password. Keep it private; it is never
  needed by anyone but you.

See [DESIGN.md](DESIGN.md) for the complete design: API facts, UI, storage and
security, networking, build pipeline, file list, README outline and implementation
steps.
