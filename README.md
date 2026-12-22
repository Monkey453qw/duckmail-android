# DuckMail

DuckMail is a standalone Android app for **DuckDuckGo Email Protection**. It creates
private `@duck.com` addresses with your own account, keeps a local list on your phone,
and includes a **read-only Mailbox** that reads mail forwarded to those aliases over
IMAP. OTP codes are extracted on-device, and the local mail cache is fully under your
control. Clearing history empties the list on this phone only, and nothing is sent to a
DuckMail server.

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
- **v1.4.0**: native **Mailbox** (read-only IMAP capture of mail sent to your `@duck.com`
  aliases, cached on this phone only), with a 7-step setup wizard, sender/alias/state
  filters, on-device OTP extraction and copy, safe HTML reading, local-only keep/delete
  retention actions, and encrypted per-account credentials. No reply, forward, compose,
  send, drafts, or server-side mailbox changes.
- **v1.4.1 (build 7)**: IMAP TLS now verifies that the server certificate matches the
  configured host name for both TLS and STARTTLS connections.
- **v1.4.2 (build 8)**: works on networks that use an HTTP proxy, such as a NetShare
  hotspot (`192.168.49.1:8282`). IMAP, DuckDuckGo API calls and updates use the Android
  Wi-Fi proxy automatically, with an optional manual proxy field in mailbox setup.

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

## Bind your inbox to Mailbox (IMAP) — full tutorial

DuckMail's Mailbox reads the **forwarding inbox** where DuckDuckGo delivers mail sent to
your `@duck.com` aliases. It connects directly from your phone to your mailbox provider
over encrypted IMAP with a read-only login. You need:

- An inbox that supports IMAP (Gmail, iCloud, Outlook, Fastmail, or any standard IMAP server).
- An **app password** from that provider. Do not use your normal account password.
- At least one `@duck.com` alias created in DuckMail first.

### Step by step in DuckMail

1. Create at least one alias on the main screen, or sign in with your Duck Address.
2. Open the envelope button in the top bar, or tap **⋯ → Mailbox**.
3. Start the 7-step setup wizard.
4. **Welcome to Mailbox**: read the read-only promise and tap **Continue**.
5. **Choose Provider**: pick Gmail, iCloud, Outlook, Fastmail, or Custom. The host, port,
   and security setting are filled in for the built-in providers. Pick Custom for any
   other IMAP server and enter its details manually.
6. **Server Details**: confirm the IMAP host, port, security, username, and app password.
   - Use port **993** with **TLS**, or port **143** with **STARTTLS**.
   - Username is usually your full email address.
   - Paste the app password, not your main password.
   - **HTTP proxy (optional)**: leave empty to use the proxy set in Android Wi-Fi settings.
     NetShare and similar tethering apps set one automatically. To type it yourself, use
     `host:port`, for example `192.168.49.1:8282`.
7. **Test Connection**: tap **Run Connection Test**. DuckMail signs in, opens `INBOX`
   read-only with `EXAMINE`, and reports the result. This test does not download or delete
   mail. You can also continue and test later in Mail settings.
8. **Aliases & Folders**: choose which `@duck.com` aliases to capture. Keep
   **Auto-capture new aliases** on to include aliases you create later. Choose folders:
   - **INBOX** for normal incoming mail (fastest and usually enough).
   - **Spam** to catch false positives.
   - **All Mail** to include archived messages. Scanning INBOX and All Mail can find the
     same message twice; DuckMail removes duplicates that share a Message-ID.
   - **Custom** for a folder or label name not listed.
9. **Retention & Privacy**: set local retention days (1–90), grace cooldown hours (1–72),
   enable or pause capture, and choose whether OTP codes appear in the mail list.
10. **Ready to Sync**: tap **Save & Start Sync**. Sync runs only when you open Mailbox or
    tap **Refresh**. There is no background sync, push service, or notification.

### App password help

- **Gmail**: enable 2-Step Verification, then create a 16-character Google App Password
  under **Security → 2-Step Verification → App passwords**. Host: `imap.gmail.com`.
- **iCloud**: create an app-specific password at `appleid.apple.com`. Host:
  `imap.mail.me.com`.
- **Outlook**: enable IMAP in Outlook settings and use an app password. Host:
  `outlook.office365.com`.
- **Fastmail**: create a read-only IMAP app password under **Privacy & Security**. Host:
  `imap.fastmail.com`.
- **Custom server**: enter its IMAP host, port, security mode, username, and app password.

### Networks with an HTTP proxy (NetShare and others)

DuckMail works on normal Wi-Fi and mobile data, and also on a phone connected to a hotspot
that shares internet through an HTTP proxy, such as **NetShare** at `192.168.49.1:8282`.

- DuckMail reads the proxy from the active Wi-Fi network automatically. Connect to the
  hotspot, set its proxy in Android Wi-Fi settings as the tethering app describes, and the
  mailbox sync and DuckDuckGo API calls both go through it.
- To set the proxy yourself, open the Mailbox setup step **Server Details** and enter it in
  **HTTP proxy (optional)**, for example `192.168.49.1:8282`, then run the connection test.
  The test result shows the route, for example `via HTTP proxy 192.168.49.1:8282`.
- Clear the proxy field to use the Android Wi-Fi proxy again. Clear it while on normal
  Wi-Fi to connect directly.
- HTTPS requests (DuckDuckGo sign-in, address creation, updates) use the same proxy.

### Use it efficiently

- Keep only **INBOX** selected for the fastest sync. Add **Spam** or **All Mail** only when
  you need them.
- Select only the aliases you actually use. Auto-capture handles future aliases without
  extra work.
- Set a shorter retention window for OTPs. Long-press a message and use **Keep** for mail
  you want to hold longer.
- Use sender, alias, state, and search filters in the mail list instead of scrolling.
- Tap **Refresh** when you expect new mail. Nothing runs in the background.
- **Mail settings** lets you change server details, folders, retention, or remove capture
  without deleting your aliases.

### If the connection test fails

- Check that you used an app password and that IMAP is enabled for the account.
- Check the host and port: **993 + TLS** or **143 + STARTTLS**.
- Check that the username is your full inbox address.
- For Gmail, confirm 2-Step Verification is on before creating an app password.
- For Outlook, confirm IMAP is enabled in the mailbox settings.
- On a hotspot that needs an HTTP proxy (like NetShare), check the proxy address and port,
  and make sure the connection test does not say `Direct` in the Proxy line.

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
- **Mailbox (read-only)**: open it from the envelope button in the top bar, **⋯ → Mailbox**,
  or an address's action sheet (**View mail for this address**). A short wizard connects
  your own forwarding inbox with an app password and picks aliases/folders; you can also
  open **Mail settings** any time. Sync runs only when you open Mailbox or tap **Refresh**
  (no background worker, push, or notifications). Folders are opened with `EXAMINE`,
  bodies fetched with `BODY.PEEK`, and mail is cached locally per account.
  - **Strictly read-only**: there are no reply, reply-all, forward, compose, send, or draft
    actions anywhere, and DuckMail never deletes, expunges, moves, flags or marks messages
    on your IMAP server. Deleting or clearing mail only affects the local cache.
  - **List**: filter by alias and by All / Unread / Expiring (~2 days left or in grace) /
    grace period / attachments; search sender, subject, alias or OTP digits. Long-press a
    message for actions; swipe right = **Keep** (indefinite local retention), swipe left =
    delete cached copy. **Mark read/unread** is separate from Keep.
  - **Reader**: sanitized HTML (scripts/styles/forms/frames dropped, remote images never
    loaded), plain-attachment metadata only, and an on-device OTP card that copies the
    extracted code. The extractor handles split HTML digits, entities, 4–8 digit codes,
    dates/prices/order IDs/phones exclusion, and multiple-code hints.
  - **Local retention**: cached messages auto-expire after your chosen retention days
    (1–90) plus a grace cooldown (1–72 h), or are kept indefinitely per message. You can
    pause capture, clear cached mail, reset sync cursors, or remove mailbox capture (wipes
    encrypted credentials, server settings and cached mail while keeping your aliases).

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
- No automatic retries on create (each POST would burn a new address).
- No server-side mailbox mutations: DuckDuckGo Email Protection only forwards mail to
  your real inbox, so DuckMail's Mailbox connects **directly from the phone** to your own
  inbox over read-only IMAP using your app password. There is no DuckMail backend, shared
  or pooled token, or third-party mail relay. DuckMail never sends mail and never deletes,
  expunges, moves, flags or marks messages read on the server; it only reads selected
  folders into an encrypted-credential, pool-scoped local cache on this phone.
- No background mail sync, push service, or notifications: sync only runs when you open
  Mailbox or tap Refresh.
- No attachment downloads (metadata only) and no remote image loading in the reader.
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
- Mailbox: configuration, sync cursors/status and cached messages live per pool id in
  private `SharedPreferences("duckmail_mail")`. IMAP runs over TLS or STARTTLS with host
  name verification enabled, so a certificate for another host is rejected. The IMAP password is encrypted with
  AES-256-GCM using a non-exportable Android Keystore key (`duckmail_mailbox_key`) and
  stored in private `SharedPreferences("duckmail_mail_secure")`; a decryption failure wipes
  the stored ciphertext. Cached mail stays on the device until locally deleted or expired,
  and `Remove mail capture` wipes the encrypted credentials, server settings and cached
  mail for that pool while keeping your aliases.
- Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, and `REQUEST_INSTALL_PACKAGES` (only
  used when you tap **Install update** in About; Android still asks for unknown-app
  install permission). HTTPS only, cleartext disabled, no logs of token or API responses.
- Updates: checked only on user request, fetched from the public GitHub `latest` release,
  SHA-256 verified before install, stored only in app-private cache, never auto-installed.

## License

MIT — see [LICENSE](LICENSE). Designed and developed by **Vishesh** ([@Monkey453qw](https://github.com/Monkey453qw)).
Full design notes are in [DESIGN.md](DESIGN.md).
