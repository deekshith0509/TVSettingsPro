# TV Settings Pro

An advanced settings replacement and power toolbox for **low-end Android TV
boxes**, tuned specifically for a weak CVTE / Amlogic device running Android
5.1.1 whose main jobs are **YouTube** and **USB video playback**.

Built in pure Kotlin against the plain Android framework (no AndroidX, minimal
dependencies) so it stays light on a tight RAM budget.

## Target device

Developed and verified live (via ADB) against:

- CVTE / **Amlogic `txhd`** platform, model `SMART_TV`
- **Android 5.1.1** (API 22), aarch64 / armeabi-v7a
- **~486 MB RAM**, 2 cores, 1280×720 @ 160 dpi
- No root, `/system` read-only, SELinux permissive

## Design philosophy

- **No root.** Everything works within the framework. Elevated features use a
  single optional, reversible ADB permission grant.
- **Lightweight.** Native framework widgets (ListView, VideoView) instead of
  heavy WebViews so it runs comfortably in the RAM budget.
- **Dynamic.** Reads live device state (network, packages, storage, settings) at
  runtime instead of hardcoding anything.
- **Honest.** Where something genuinely needs root, the app surfaces the exact
  reversible ADB command instead of pretending it worked.

## Features

- **YouTube (ad-free)** — detects/installs **SmartTube** (native Android-TV
  client with built-in ad-block + SponsorBlock), downloading the correct-ABI
  APK and handing it to the system installer. Ships a modern root-CA trust
  bundle because the 2020-era device CA store no longer trusts current GitHub
  TLS.
- **USB Media** — a real video browser + player the TV otherwise lacks:
  dynamic volume discovery (USB / internal, symlink-resolved), a hardware-decoded
  `VideoView` with D-pad transport (play/pause, ±10 s seek), status HUD and
  per-file resume.
- **Power Tools + Secure Settings Editor** — after one reversible grant
  (`pm grant … WRITE_SECURE_SETTINGS`) that persists across reboot, unlocks
  system-wide control with no root: enumerate and edit **every** key in the
  Global / Secure / System settings tables live, plus toggles for ADB, stay-awake,
  pointer, animation scale, HDMI-CEC, and a never-sleep timeout.
- **Debloat** — flags curated bloat, uninstalls user apps in-app, and provides
  the reversible `pm uninstall --user 0 <pkg>` / `pm install -r <apk>` commands
  for system apps.
- **Privacy / Ad Blocker** — a no-root DNS blocker via a local `VpnService` DNS
  proxy (built-in ad/tracker/proxyware rules + custom domains, live blocked
  count, auto-start after boot).
- **Performance** — live RAM usage, one-tap free-RAM boost, per-app background
  killer.
- **Also** — Wi-Fi (live status + programmatic connect on API 22), Display &
  Sound, System Info, Network Test, Terminal, Developer Tools, Backup, App
  Manager, Auto-start manager.

## Architecture

- `util/NetworkUtils` — dynamic gateway / DNS / interface detection
- `util/AppScanner` — heuristic proxyware / bloat scanner
- `util/SettingsEngine` — read/write + full enumeration of all three settings tables
- `util/MediaScanner` — storage-volume discovery (API 22 safe)
- `util/TlsCompat` — merged system + bundled-root trust manager for the old CA store
- All screens extend `BaseSettingsActivity` (a D-pad-first ListView pattern)

> The `app/src/main/res/raw/ca_*.pem` files are **public root CA certificates**
> (ISRG Root X1/X2, USERTrust ECC/RSA) bundled to fix TLS on the outdated device
> trust store. They are public certificates, not secrets.

## Build

Requires JDK 17 and the Android SDK.

```bash
./gradlew assembleDebug
adb connect <TV-IP>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk

# optional, once, to unlock Power Tools (reversible, persists across reboot):
adb shell pm grant com.deekshith.tvsettingspro android.permission.WRITE_SECURE_SETTINGS
```

## Verified on device

- SmartTube download → install → launch (TLS trust bundle worked on the old CA store)
- `WRITE_SECURE_SETTINGS` grant persists across reboot; System + Global writes land
- Full settings enumeration with live values across all three tables
- USB media browser + `VideoView` playback confirmed
- DNS blocker blocks doubleclick / criteo / taboola / adnxs live
- Reversible `pm uninstall --user 0` + `pm install -r` debloat cycle confirmed

## License

MIT — see [LICENSE](LICENSE).
