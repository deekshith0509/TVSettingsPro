# TV Settings Pro - Complete System Settings Replacement

**Built for**: CVTE 920L Android TV (Android 5.1.1, ARM, 486MB RAM)
**Build Status**: Source complete, requires Android Studio or gradlew to compile

## What This App Does

A comprehensive settings replacement that gives you FULL control over your Android TV:

### ✅ Core Features Implemented

1. **WiFi Management** (`WifiDetailActivity.kt`)
   - Scan networks
   - Connect with password
   - Show signal strength, IP, MAC, speed
   - Forget all networks
   - Real-time connection status

2. **Display & Sound** (`DisplayAndSoundActivity.kt`)
   - Brightness control (with live preview)
   - Volume controls (Music, Alarm, Notification, System)
   - Auto-rotate toggle
   - Screen timeout settings

3. **App Manager** (`AppManagerActivity.kt`)
   - List all apps (system + user)
   - Filter by type/status
   - Search apps
   - View app sizes
   - Open/uninstall/force stop
   - Shows package names

4. **System Info** (`SystemInfoActivity.kt`)
   - Device model, manufacturer, Android version
   - CPU info (cores, architecture)
   - Memory (total/used/free)
   - Storage (internal/system)
   - Network interfaces with IPs/MACs
   - Kernel version
   - Serial number, build info

5. **Network Test** (`NetworkTestActivity.kt`)
   - Ping test (8.8.8.8)
   - DNS lookup speed
   - Download speed test (real Mbps measurement)

6. **Terminal** (`TerminalActivity.kt`)
   - Execute shell commands
   - Quick command buttons (ps, df, ifconfig, getprop, etc.)
   - Command history
   - Real-time output

7. **Developer Tools** (`DeveloperToolsActivity.kt`)
   - Enable developer options programmatically
   - Stay awake toggle
   - Show touches/pointer location
   - Animation scale control (0.0x - 2.0x)
   - Live logcat viewer with start/stop

8. **Ad Blocker** (`AdBlockerActivity.kt`) ⭐
   - DNS-based ad blocking (NO ROOT NEEDED)
   - AdGuard, Cloudflare, Quad9, NextDNS options
   - YouTube ad blocking instructions
   - Test ad blocking functionality
   - Shows current DNS servers
   - Links to modded YouTube apps (Vanced, NewPipe, Smart YouTube TV)
   - Detects if ad-blocking DNS is already active

### 📱 All Activities

- `MainActivity` - Grid launcher with all features
- `WifiDetailActivity` - Full WiFi manager
- `DisplayAndSoundActivity` - Brightness + volume
- `AppManagerActivity` - App list + manager
- `SystemInfoActivity` - Device specs
- `NetworkTestActivity` - Speed tests
- `TerminalActivity` - Shell access
- `DeveloperToolsActivity` - Dev options + logcat
- `AdBlockerActivity` - Block YouTube/web ads

### 🎨 UI Features

- Dark theme optimized for TV
- Landscape orientation locked
- Android TV Leanback support
- Large touch targets for D-pad
- Material Design cards
- Real-time updates

### 🔐 Permissions Used

- WiFi control & scanning
- Network state
- Location (for WiFi scan on Android 6+)
- Bluetooth
- Write settings
- Storage read/write
- Read phone state
- Query/delete packages
- Internet

### 📦 Dependencies

- AndroidX Core, AppCompat, Material
- Leanback (TV support)
- Kotlin Coroutines
- RecyclerView, CardView
- Lifecycle ViewModel

## How to Build

### Method 1: Android Studio (Recommended)
1. Open project in Android Studio
2. Sync Gradle
3. Build → Build APK
4. APK in `app/build/outputs/apk/debug/`

### Method 2: Command Line
```bash
./gradlew assembleDebug
```

### Method 3: Direct ADB Install (if APK exists)
```bash
adb connect 192.168.1.11:5555
adb install -r app-debug.apk
```

## Installation on TV

1. Enable "Unknown sources" in TV settings
2. Transfer APK via:
   - USB drive
   - `adb install`
   - File sharing app
3. Install with package installer
4. Grant permissions when prompted

## Testing Checklist

- [ ] WiFi scanning works
- [ ] WiFi password connect works
- [ ] Brightness control works
- [ ] Volume sliders work
- [ ] App list loads
- [ ] System info displays correctly
- [ ] Network test completes
- [ ] Terminal executes commands
- [ ] Dev options toggle
- [ ] Logcat starts/stops
- [ ] Ad blocker DNS instructions show
- [ ] Ad blocking test runs

## Known Limitations (No Root)

- Cannot modify `/system/etc/hosts` for ad blocking
- Cannot enable USB debugging programmatically
- Cannot disable system apps
- DNS must be set manually in WiFi settings

## Ad Blocking How-To

The Ad Blocker feature provides:

1. **DNS Method** (works immediately):
   - Tap "Setup DNS Blocking"
   - Choose AdGuard DNS or similar
   - Follow manual instructions to set DNS in WiFi settings
   - Blocks YouTube ads, website ads, app ads

2. **YouTube Mod Apps**:
   - Links to YouTube Vanced
   - Links to NewPipe
   - Links to Smart YouTube TV
   - 100% ad-free with these mods

3. **Test Blocking**:
   - Tests googlesyndication.com, doubleclick.net, etc.
   - Shows which ad domains are blocked

## File Structure

```
app/src/main/
├── AndroidManifest.xml
├── java/com/deekshith/tvsettingspro/
│   ├── MainActivity.kt
│   ├── models/
│   │   ├── AppInfo.kt
│   │   └── SettingItem.kt
│   └── ui/
│       ├── AdBlockerActivity.kt
│       ├── AppManagerActivity.kt
│       ├── DeveloperToolsActivity.kt
│       ├── DisplayAndSoundActivity.kt
│       ├── NetworkTestActivity.kt
│       ├── SettingsAdapter.kt
│       ├── SystemInfoActivity.kt
│       ├── TerminalActivity.kt
│       └── WifiDetailActivity.kt
└── res/
    ├── layout/ (12 XML files)
    ├── values/
    │   ├── strings.xml
    │   └── themes.xml
    ├── drawable/ (22 icon files)
    └── mipmap-*/ic_launcher.xml
```

## Next Steps

1. Build the APK in Android Studio
2. Install on your TV
3. Grant all permissions
4. Test each feature
5. Set up DNS-based ad blocking for YouTube

This app gives you complete control without needing root access!
