package com.deekshith.tvsettingspro.adb

/**
 * High-level ADB shell command API. All methods run on the calling thread.
 *
 * ADB shell runs as uid=2000(shell) — elevated above the app user, capable of:
 *   - pm grant/revoke signature-level permissions
 *   - settings put global/secure/system (all tables, without ContentResolver grant)
 *   - pm disable-user (disable Amazon bloatware without root)
 *   - wm size / wm density (display configuration Amazon hides)
 *   - am, input, screencap, etc.
 */
class AdbShell(private val conn: AdbConnection) {

    fun exec(cmd: String, timeoutMs: Long = 15_000): String = conn.exec(cmd, timeoutMs)

    // ── Identity ──────────────────────────────────────────────────────────────
    fun whoami() = exec("id")

    // ── Permission management ─────────────────────────────────────────────────
    fun grantPermission(pkg: String, permission: String) =
        exec("pm grant $pkg $permission")

    fun revokePermission(pkg: String, permission: String) =
        exec("pm revoke $pkg $permission")

    // ── Settings (all tables — bypasses ContentResolver restriction) ──────────
    fun setGlobal(key: String, value: String) = exec("settings put global $key $value")
    fun setSecure(key: String, value: String) = exec("settings put secure $key $value")
    fun setSystem(key: String, value: String) = exec("settings put system $key $value")
    fun getGlobal(key: String) = exec("settings get global $key").trim()
    fun getSecure(key: String) = exec("settings get secure $key").trim()

    // ── Package management ────────────────────────────────────────────────────
    fun disablePackage(pkg: String)    = exec("pm disable-user --user 0 $pkg")
    fun enablePackage(pkg: String)     = exec("pm enable --user 0 $pkg")
    fun uninstallPackage(pkg: String)  = exec("pm uninstall --user 0 $pkg")
    fun installApk(path: String)       = exec("pm install -r -t $path", timeoutMs = 90_000)
    fun clearAppData(pkg: String)      = exec("pm clear $pkg")
    fun forceStop(pkg: String)         = exec("am force-stop $pkg")
    fun listPackages(flags: String = "") = exec("pm list packages $flags")

    // ── Display ───────────────────────────────────────────────────────────────
    fun setDisplaySize(w: Int, h: Int) = exec("wm size ${w}x${h}")
    fun resetDisplaySize()             = exec("wm size reset")
    fun setDensity(dpi: Int)           = exec("wm density $dpi")
    fun resetDensity()                 = exec("wm density reset")
    fun getDisplaySize()               = exec("wm size").trim()

    // ── Animation ─────────────────────────────────────────────────────────────
    fun setAnimationScale(scale: Float) {
        val s = scale.toString()
        exec("settings put global window_animation_scale $s")
        exec("settings put global transition_animation_scale $s")
        exec("settings put global animator_duration_scale $s")
    }

    // ── Input / UI automation ─────────────────────────────────────────────────
    fun pressKey(keycode: Int)      = exec("input keyevent $keycode")
    fun pressBack()                 = pressKey(4)
    fun pressHome()                 = pressKey(3)
    fun tap(x: Int, y: Int)         = exec("input tap $x $y")
    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Int = 300) =
        exec("input swipe $x1 $y1 $x2 $y2 $ms")

    // ── Screencap ─────────────────────────────────────────────────────────────
    fun screencap(path: String) = exec("screencap -p $path", timeoutMs = 10_000)

    // ── System info ───────────────────────────────────────────────────────────
    fun getprop(key: String)   = exec("getprop $key").trim()
    fun dumpsys(svc: String)   = exec("dumpsys $svc", timeoutMs = 20_000)
    fun meminfo()              = exec("cat /proc/meminfo")

    // ── Power ─────────────────────────────────────────────────────────────────
    fun reboot()      = exec("reboot")
    fun rebootRecovery() = exec("reboot recovery")

    // ── Network ───────────────────────────────────────────────────────────────
    fun enableWifi()  = exec("svc wifi enable")
    fun disableWifi() = exec("svc wifi disable")

    // ── App ops & network policy ──────────────────────────────────────────────
    fun setAppOp(pkg: String, op: String, mode: String) =
        exec("appops set $pkg $op $mode")

    fun getAppUid(pkg: String): Int {
        val out = exec("pm list packages -U $pkg")
        // Bug 7 fix: pm does substring matching, so filter to the exact package line first
        val line = out.lines().firstOrNull { it.contains("package:$pkg") && (it.endsWith("package:$pkg") || it.contains("package:$pkg ") || it.contains("package:$pkg\t")) }
            ?: return -1
        return Regex("uid:(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: -1
    }

    fun blockNetworkBackground(uid: Int) =
        exec("cmd netpolicy add restrict-background-blacklist $uid")

    fun unblockNetworkBackground(uid: Int) =
        exec("cmd netpolicy remove restrict-background-blacklist $uid")

    // ── Device config (SDK 30+ replacement for settings global for some keys) ─
    fun deviceConfig(namespace: String, key: String, value: String) =
        exec("device_config put $namespace $key $value")

    // ── Custom launcher swap ──────────────────────────────────────────────────

    /**
     * Set a custom app as the HOME handler.
     * For Xiaomi/PatchWall: also disable com.mitv.tvhome.atv AND com.google.android.tvlauncher
     * AFTER calling this, or Home button dies.
     */
    fun setHomeLauncher(pkg: String, activity: String): String {
        exec("cmd package set-home-activity $pkg/$activity")
        exec("dumpsys deviceidle whitelist +$pkg")
        return exec("pm resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
    }

    fun grantLauncherExtras(pkg: String) {
        runCatching { exec("appops set $pkg AUTO_START allow") }
        // Do NOT overwrite enabled_notification_listeners or enabled_accessibility_services —
        // those are colon-delimited lists; a bare package name overwrites all existing entries
        // (e.g. TalkBack, assistive tools). Grant only the appop, not the full list.
    }

    // ── Sideloading ───────────────────────────────────────────────────────────

    fun enableSideloading() {
        exec("settings put secure install_non_market_apps 1")
        // API 26+: grant REQUEST_INSTALL_PACKAGES appop to common file managers
        listOf(
            "com.amazon.tv.filemanager",
            "com.elst.firetv.phone",           // Downloader app
            "com.mi.fileexplorer",
            "com.google.android.documentsui"
        ).forEach { runCatching { exec("appops set $it REQUEST_INSTALL_PACKAGES allow") } }
    }

    // ── Privacy hardening ─────────────────────────────────────────────────────

    fun hardenPrivacy() {
        // Ad tracking
        runCatching { exec("settings put global limit_ad_tracking 1") }
        runCatching { exec("settings put secure limit_ad_tracking 1") }
        runCatching { exec("settings put global interest_based_ads_enabled 0") }

        // ACR / content recognition
        runCatching { exec("settings put global acr_enabled 0") }

        // Usage reporting
        runCatching { exec("settings put global usage_reports_enabled 0") }

        // Location kill switch
        runCatching { exec("settings put global location_global_kill_switch 1") }
        runCatching { exec("settings put secure location_providers_allowed ''") }

        // Home screen autoplay off
        runCatching { exec("settings put global autoplay_on_details_page_key 0") }

        // Alexa ACR off
        runCatching { exec("settings put global alexa_acr_enabled 0") }
    }

    fun setPrivateDns(hostname: String) {
        exec("settings put global private_dns_mode hostname")
        exec("settings put global private_dns_specifier $hostname")
    }

    fun disablePrivateDns() {
        exec("settings put global private_dns_mode off")
    }

    // ── OTA blocking (FireOS) ─────────────────────────────────────────────────

    fun blockOtaBackground(otaPkg: String = "com.amazon.device.software.ota") {
        setAppOp(otaPkg, "RUN_IN_BACKGROUND", "ignore")
        setAppOp(otaPkg, "WAKE_LOCK", "ignore")
        setAppOp(otaPkg, "START_FOREGROUND", "ignore")
        val uid = getAppUid(otaPkg)
        if (uid > 0) blockNetworkBackground(uid)
    }

    fun restoreOtaBackground(otaPkg: String = "com.amazon.device.software.ota") {
        setAppOp(otaPkg, "RUN_IN_BACKGROUND", "allow")
        setAppOp(otaPkg, "WAKE_LOCK", "allow")
        setAppOp(otaPkg, "START_FOREGROUND", "allow")
        val uid = getAppUid(otaPkg)
        if (uid > 0) unblockNetworkBackground(uid)
    }

    // ── Launcher home-button timing fix (Fire OS 8 vs older) ─────────────────

    fun optimizeLauncherHoming(sdkVersion: Int) {
        if (sdkVersion >= 30) {
            deviceConfig("alarm_manager", "min_futurity", "0")
        } else {
            setGlobal("alarm_manager_constants", "min_futurity=0")
        }
    }

    // ── FireTV-specific ───────────────────────────────────────────────────────
    fun disableAmazonAds() {
        runCatching { exec("settings put secure limit_ad_tracking 1") }
        runCatching { exec("settings put global activity_manager_constants background_activity_starts_enabled=false") }
    }

    fun setLauncherToCustom(pkg: String) =
        exec("cmd package set-home-activity $pkg/.MainActivity")

    // ── Xiaomi / PatchWall ────────────────────────────────────────────────────

    /**
     * PatchWall removal — must follow strict order or Home button dies.
     * Step 1: setHomeLauncher() with target launcher
     * Step 2: disablePackage("com.google.android.tvlauncher")
     * Step 3: disablePackage("com.mitv.tvhome.atv")
     * This method does all three atomically.
     */
    fun replacePatchwall(launcherPkg: String, launcherActivity: String): String {
        setHomeLauncher(launcherPkg, launcherActivity)
        Thread.sleep(500)
        // Verify the replacement actually became the HOME resolver before disabling originals.
        // If the resolve fails, we abort rather than leaving the user with no Home button.
        val resolved = exec("pm resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
        if (!resolved.contains(launcherPkg)) {
            return "ABORTED: $launcherPkg not resolved as HOME (got: ${resolved.take(120)}). Original launchers preserved."
        }
        disablePackage("com.google.android.tvlauncher")
        Thread.sleep(300)
        disablePackage("com.mitv.tvhome.atv")
        return resolved
    }

    fun restorePatchwall() {
        enablePackage("com.mitv.tvhome.atv")
        enablePackage("com.google.android.tvlauncher")
    }

    fun disableXiaomiAnalytics() {
        runCatching { exec("settings put global xiaomi_analytics_enabled 0") }
        runCatching { exec("settings put secure limit_ad_tracking 1") }
    }

    // ── Maintenance ───────────────────────────────────────────────────────────
    fun trimCaches(sizeGb: Int = 8) = exec("pm trim-caches ${sizeGb}G")
}
