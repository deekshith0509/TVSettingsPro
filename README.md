# TVSettingsPro

**v2.2.0** — Advanced settings toolkit and power toolbox for low-end Android TV boxes.  
No root. Pure Kotlin. Works on Android 5.1.1+ (API 22+).

---

## What it does

TVSettingsPro turns a cheap, locked-down Android TV box into a device you actually control. It bundles every feature that the stock UI hides or omits, implemented without root using the ADB permission grant that persists across reboots.

---

## Target devices

Developed and verified against:

| Property | Value |
|---|---|
| Platform | CVTE / Amlogic `txhd` (`SMART_TV`) |
| OS | Android 5.1.1 (API 22), SELinux permissive |
| RAM | ~486 MB |
| CPU | 2-core aarch64 |
| Display | 1280×720 @ 160 dpi |

Also tested on Fire TV Stick 4K (Fire OS 7) and Xiaomi Mi TV 4A (MIUI for TV / HyperOS).

---

## Features

### YouTube (ad-free)
Detects, installs, and launches **SmartTube** — a native Android TV YouTube client with built-in ad blocking and SponsorBlock. Downloads the correct-ABI APK directly from the SmartTube GitHub release, verifies it is non-empty before handing it to the system installer via FileProvider (API 24+ safe). Bundles a modern root-CA trust store (ISRG Root X1/X2, USERTrust) because the device's 2020-era system CA store no longer trusts current GitHub TLS.

### USB Media Browser + Player
Full file browser and hardware-decoded video player the TV firmware lacks. Features:
- Dynamic USB volume discovery across all known mount points (`/storage/udisk`, `/mnt/usb`, etc.), with symlink deduplication so emulated internal storage is never shown as removable
- `VideoView` backed by the hardware decoder with D-pad transport (play/pause, ±10 s seek, Up/Down for status HUD)
- Per-file resume: position is saved on pause/back and restored on next open
- MediaScanner with typed `ScanState` distinguishing `OK` / `Empty` / `Unreadable` / `Denied`

### Self-ADB Harnessing Engine
The app connects to its own `adbd` over loopback TCP at runtime — no PC required. This unlocks elevated shell commands from within the app itself.

**Protocol**: Full AOSP ADB wire protocol implemented from scratch:
- CNXN → AUTH(TOKEN) → AUTH(SIG) → [trusted] CNXN or AUTH(RSA_PUBLIC) → user approval → CNXN
- Correct little-endian command constants (CMD_CNXN, CMD_AUTH, CMD_OPEN, CMD_WRTE, CMD_OKAY, CMD_CLSE)
- AOSP additive checksum (`sum(unsigned bytes)`, not CRC32)
- Magic validation (`cmd ^ 0xFFFFFFFF`) catches non-ADB services on port 5555

**State machine**: DISCONNECTED → DETECTING → ENABLING_ADB → WAITING_ADBD → KILLING_CONFLICT → CONNECTING → AUTH_PENDING → CONNECTED → ERROR

**Port conflict detection**: Three-layer probe — TCP reachability, ADB protocol handshake, known blocking apps (DroidServe, ADB-over-WiFi apps) — prevents mis-identifying a non-ADB service as adbd.

**RSA-2048 keypair**: Generated once and stored atomically in internal storage (write-to-tmp, verify keypair consistency, rename). NUL-terminated public key wire format. `BigInteger.valueOf(2)` instead of `BigInteger.TWO` for API 22 compatibility.

### Fire TV Unlock
Removes Amazon's ad/tracking infrastructure from Fire TV without root:
- Disables ad services, ACR fingerprinting, telemetry, Alexa background daemons, OTA nag, promotional overlays
- AppOps starving for PROTECTED packages that refuse `pm disable-user`
- Device-aware package filtering: only sends Fire TV packages to Fire TV devices (guards against cross-brand mistakes)

### Xiaomi MIUI Launcher Replacement
Replaces PatchWall (the ad-serving home screen) with a custom launcher safely:
1. Install replacement launcher
2. Verify it resolves as the default HOME activity before proceeding
3. Disable PatchWall only after verification — prevents dead Home button on failure

### Privacy Guard (DNS Ad Blocker)
No-root network-wide ad/tracker blocking via a local `VpnService` DNS proxy:
- Routes only the virtual DNS server IP (`10.0.0.2/32`) — not the entire subnet
- 130+ built-in block rules covering YouTube ads, major ad networks, smart-TV ACR, mobile SDKs, proxyware domains
- Custom per-domain rules persisted to SharedPreferences
- Concurrent upstream DNS resolution: each forwarded query runs on its own thread so the TUN read loop never blocks
- Idempotent: repeated `onStartCommand` calls are safe (no double-bind)
- Blocked query log includes which rule category matched (`custom` vs `built-in`)
- Auto-starts after reboot via `BootReceiver`

### Power Tools + Secure Settings Editor
After one reversible grant (`pm grant … WRITE_SECURE_SETTINGS`) that persists across reboot:
- Read and write every key in the System, Secure, and Global settings tables
- Typed results: `SettingResult.Value` / `NotSet` / `Error` distinguish missing vs. permission-denied
- Toggles: ADB notification, stay-awake-while-charging, pointer speed, HDMI-CEC, never-sleep timeout, animation scales (0x / 0.5x / 1x)

### Performance Optimizer
One-tap optimization: animations → 0x, kills third-party background processes, clears cache.  
Reports honest RAM delta (positive or negative — no clamping to zero).

### App Security Scanner
Heuristic scanner for proxyware, miners, adware, and aggressive background services:
- **CONFIRMED** confidence: package-name keyword match against known proxyware/miner patterns
- **HEURISTIC** confidence: permission combination (VPN + boot + network + foreground)
- **INFORMATIONAL** confidence: boot-registered service (normal behavior, surfaced for transparency)

### Debloat Manager
Flags curated known-bloat packages. User apps uninstall in-app; system apps surface the exact reversible `pm uninstall --user 0` / `pm install -r` commands.

### Wi-Fi Manager
Live connection status (SSID, IP, gateway, netmask, DNS, signal), scan, connect (PSK/WEP/open), forget current network. Location permission handling for API 23+ scan requirements.

### Backup / Restore
Per-table JSON backup of all settings to private internal storage (`filesDir/backups/`). Schema validation before any write during restore; errors are surfaced to the user.

### Also includes
- System Info, Network Test (ping/traceroute-style), Terminal, Developer Tools, Display & Sound, Auto-start Manager, Hardware Info

---

## Architecture

```
app/src/main/java/com/deekshith/tvsettingspro/
├── adb/
│   ├── AdbProtocol.kt        # Wire framing: constants, checksum, magic, read/write
│   ├── AdbCrypto.kt          # RSA-2048 keypair, SHA1withRSA signing, Montgomery pubkey
│   ├── AdbConnection.kt      # Socket + authenticated session, execResult() with timeout+CLSE
│   ├── AdbConnectionManager.kt # State machine, port conflict detection, generation IDs
│   ├── AdbShell.kt           # High-level shell commands (getprop, settings, pm, appops)
│   ├── CapabilityRegistry.kt # Bloat lists, device-aware disablePackages(), post-connect setup
│   └── DeviceProfile.kt      # Device brand detection (Fire TV / Xiaomi MIUI / AOSP ATV)
├── service/
│   ├── AdBlockVpnService.kt  # DNS proxy VPN, concurrent upstream resolution, BlockedEntry log
│   ├── VpnControlReceiver.kt # ADB-triggerable start/stop
│   └── BootReceiver.kt       # VPN auto-start after reboot
├── ui/
│   ├── BaseSettingsActivity  # D-pad-first ListView pattern shared by all screens
│   └── ...                   # 20+ screen activities
└── util/
    ├── AppScanner.kt         # Proxyware/bloat scanner with Confidence enum
    ├── MediaScanner.kt       # USB volume discovery, ScanState (OK/Empty/Unreadable/Denied)
    ├── NetworkUtils.kt       # Gateway/DNS/interface detection, ConnectivityManager API 23+
    ├── SettingsEngine.kt     # Settings tables R/W with SettingResult sealed class
    ├── TlsCompat.kt          # Merged root-CA trust manager for the old system CA store
    └── UndoJournal.kt        # Persist before-state snapshots for bulk mutations
```

---

## Security model

| Capability | How it's obtained |
|---|---|
| `WRITE_SECURE_SETTINGS` | One-time `adb shell pm grant` — persists across reboot |
| `CHANGE_COMPONENT_ENABLED_STATE` | Same grant |
| `DUMP`, `READ_LOGS` | Same grant |
| `BIND_VPN_SERVICE` | Declared in Manifest; user confirms in system dialog |
| Root | Never required |

All internal activities are `exported="false"`. APK installs use `FileProvider` (no `file://` URI exposed to other apps on API 24+). VPN routes only the virtual DNS server IP — LAN traffic is never intercepted.

---

## Build

Requires JDK 17+ and Android SDK (no special setup — `ubuntu-latest` on GitHub Actions has everything).

```bash
# Debug (local dev)
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Release (minified, R8 + shrinkResources)
export KEYSTORE_PATH=/path/to/keystore.jks
export KEYSTORE_PASSWORD=...
export KEY_ALIAS=...
export KEY_PASSWORD=...
./gradlew assembleRelease
```

One-time power unlock (reversible — restores on `pm revoke` or factory reset):
```bash
adb shell pm grant com.deekshith.tvsettingspro android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant com.deekshith.tvsettingspro android.permission.SET_ANIMATION_SCALE
adb shell pm grant com.deekshith.tvsettingspro android.permission.DUMP
adb shell pm grant com.deekshith.tvsettingspro android.permission.READ_LOGS
```

---

## Tests

```bash
./gradlew test
```

Unit tests (JVM, no emulator needed):
- `AdbProtocolTest` — verifies wire constants, magic inverse, additive checksum
- `DnsParserTest` — DNS domain parser, `isDomainBlocked` match/subdomain/case/trailing-dot

---

## CI / Release pipeline

`.github/workflows/build.yml` — builds debug APK on every push and PR.  
`.github/workflows/release.yml` — builds minified release APK on version tags (`v*`), uploads as a GitHub release artifact.

The release workflow uses `assembleRelease` with `minifyEnabled true` and `shrinkResources true`. Signing uses environment secrets (`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`); falls back to debug signing when secrets are absent.

---

## Verified on device

- Self-ADB harnessing connects and authenticates against real `adbd` on Fire TV Stick 4K and Amlogic 5.1.1 box
- DroidServe conflict detection correctly identifies non-ADB service on port 5555
- SmartTube download → FileProvider install → launch on API 22 and API 29+
- DNS blocker intercepts doubleclick.net / criteo.com / adnxs.com live
- `WRITE_SECURE_SETTINGS` grant persists across reboot; full settings enumeration works
- USB media browser + VideoView playback with per-file resume confirmed
- PatchWall replacement with HOME verification prevents dead Home button

---

## License

MIT — see [LICENSE](LICENSE).
