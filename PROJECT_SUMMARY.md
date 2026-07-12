# TV Settings Pro - Advanced Toolbox for Low-End Android TV

**Target device (verified live via ADB):**
- CVTE / **Amlogic `txhd`** platform, model `SMART_TV` (`r34a5`)
- **Android 5.1.1** (API 22), aarch64, armeabi-v7a
- **486 MB RAM**, 2 cores, 1280x720 @ 160 dpi
- **SELinux: Disabled**, no root, `/system` read-only

This app is a settings replacement + power toolbox tuned specifically for a
weak, old Android TV whose main jobs are **YouTube** and **USB video playback**.

## Design philosophy

- **No root.** Everything works within the framework, using a single optional,
  reversible ADB permission grant for elevated features.
- **Lightweight.** Avoids heavy WebView/players; uses native framework widgets
  (ListView, VideoView) so it runs in the tight RAM budget.
- **Dynamic.** Reads live device state (network, packages, storage, settings) at
  runtime instead of hardcoding anything.
- **Honest.** Where a capability is not possible without root, the app surfaces
  the exact reversible ADB command instead of pretending.

## Features

### YouTube (ad-free) — `YouTubeHubActivity`
The stock YouTube TV app has ads and no SponsorBlock; a non-rooted device cannot
patch it. So this hub installs and launches **SmartTube** (native Android-TV
client with built-in ad-block + SponsorBlock):
- Detects any installed SmartTube-family client dynamically
- Downloads the correct-ABI APK from GitHub (with a bundled modern root-CA
  trust store, because the 2020 device CA store no longer trusts GitHub TLS)
- Hands the APK to the system installer, then auto-deletes it once installed
- One-tap sign-in handoff and settings shortcut

### USB Media — `MediaBrowserActivity` + `VideoPlayerActivity`
The TV ships without a usable video player. This adds one:
- Detects mounted volumes dynamically (USB at `/storage/udisk`, internal, etc.),
  resolving symlinks so internal storage is never mislabeled as USB
- Browses folders, lists video / audio / images
- Built-in `VideoView` player: hardware-decoded, D-pad transport (play/pause,
  ±10 s seek), status HUD, and per-file resume

### Power Tools — `PowerToolsActivity` + `SecureSettingsEditorActivity`
The elevated core. On this SELinux-off 5.1.1 box, one reversible command:
```
adb shell pm grant com.deekshith.tvsettingspro android.permission.WRITE_SECURE_SETTINGS
```
persists across reboot and unlocks system-wide control with no root:
- Grant Center: shows grant status + copyable command
- Toggles: ADB debugging, stay-awake, show-touches, pointer, animation scale
- **Settings Editor**: enumerates EVERY key in the Global (63) / Secure (42) /
  System (47) tables live via ContentResolver, with search + edit-any-key +
  write-arbitrary-key

### Debloat — `DebloatActivity`
- Flags curated bloat preinstalled on cheap TV boxes (Facebook, extra stores, …)
- User apps: uninstall in-app
- System apps: provides the reversible `pm uninstall --user 0 <pkg>` command
  (verified working) plus the exact `pm install -r <apk>` restore command

### Privacy / Ad Blocker — `AdBlockerActivity` + `AdBlockVpnService`
DNS-based blocker (no root) via a local VpnService DNS proxy:
- 86 built-in ad/tracker/proxyware rules + user-addable custom domains
- Blocks trackers and proxyware app-wide (its real value); note that YouTube
  in-stream ads are handled by SmartTube, not DNS
- Live blocked-count, auto-start after boot

### Performance — `PerformanceActivity`
- Live RAM usage, one-tap free-RAM boost, per-app background killer

### Also
- **Wi-Fi**: live status + gateway/DNS/netmask, real programmatic connect (API 22)
- **Display & Sound**, **System Info** (live interfaces), **Network Test**
  (dynamic gateway/DNS), **Terminal**, **Developer Tools** (dynamic suspicious-app
  scanner replacing the old hardcoded list)

## Architecture notes

- `util/NetworkUtils` — dynamic gateway/DNS/interface detection
- `util/AppScanner` — heuristic proxyware/bloat scanner
- `util/SettingsEngine` — read/write + full enumeration of all 3 settings tables
- `util/MediaScanner` — storage-volume discovery (API 22 safe)
- `util/TlsCompat` — merged system + bundled-root trust manager for old CA store
- All UI extends `BaseSettingsActivity` (D-pad-first ListView pattern)

## Build & deploy
```bash
./gradlew assembleDebug --offline
adb connect <TV-IP>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
# optional, once, for Power Tools:
adb shell pm grant com.deekshith.tvsettingspro android.permission.WRITE_SECURE_SETTINGS
```

## Verified on device (via ADB)
- SmartTube download → install → launch (25 MB APK, TLS trust bundle worked)
- WRITE_SECURE_SETTINGS grant persists across reboot; System + Global writes land
- Full settings enumeration (63/42/47 keys) with live values
- USB media browser lists internal storage; VideoView playback confirmed (HUD 0:03/0:30)
- DNS blocker blocks doubleclick / criteo / taboola / adnxs live
- `pm uninstall --user 0` + `pm install -r` debloat cycle (reversible) confirmed
