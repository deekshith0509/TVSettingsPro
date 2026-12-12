package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.os.Handler
import android.widget.Toast
import com.deekshith.tvsettingspro.adb.AdbApp
import com.deekshith.tvsettingspro.adb.AdbShell
import com.deekshith.tvsettingspro.adb.CapabilityRegistry
import com.deekshith.tvsettingspro.adb.CapabilityRegistry.BloatEntry

/**
 * Amazon Fire TV / Fire OS unlock screen.
 * Uses ADB shell (uid=2000) to bypass all Amazon firmware restrictions.
 *
 * Package safety notes:
 *  - PROTECTED packages (Amazon refuses pm disable-user) are starved via AppOps + netpolicy.
 *  - com.amazon.imp causes black screen on AFTKM/AFTKRT when disabled alongside other packages
 *    — it is marked safe=false and shown with a warning.
 */
class FireTvUnlockActivity : BaseSettingsActivity() {

    private val handler = Handler()

    override fun screenTitle() = "FireTV Unlock"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    private fun buildList() {
        val shell = AdbApp.mgr(this).shell
        val connected = shell != null
        val items = mutableListOf<SettingsItem>()

        items += SettingsItem.Header("ADB Shell  ${if (connected) "● CONNECTED" else "○ NOT CONNECTED"}")
        if (!connected) {
            items += SettingsItem.Row("Connect ADB first", "tap Harnessing Engine", "open_wizard")
        }

        // ── 1. Privacy & Security ─────────────────────────────────────────────
        items += SettingsItem.Header("Privacy & Security Hardening")
        items += SettingsItem.Row("Apply ALL privacy settings", "one-tap master hardening", "harden_all")
        items += SettingsItem.Row("Disable ACR (screen fingerprinting)", "com.amazon.tv.acr + acr_enabled=0", "disable_acr")
        items += SettingsItem.Row("Disable ad tracking", "limit_ad_tracking=1 + interest_based=0", "ads_off")
        items += SettingsItem.Row("Block Wi-Fi password upload", "disable com.amazon.wifilocker", "wifi_locker_off")
        items += SettingsItem.Row("Disable location tracking", "location kill switch", "location_off")
        items += SettingsItem.Row("Disable home screen autoplay", "autoplay_on_details_page=0", "autoplay_off")
        items += SettingsItem.Row("Private DNS (AdGuard DoT)", "blocks telemetry at socket level", "dns_adguard")
        items += SettingsItem.Row("Restore system DNS", "turn off private DNS", "dns_off")

        // ── 2. Custom Launcher ────────────────────────────────────────────────
        items += SettingsItem.Header("Custom Launcher")
        items += SettingsItem.Row("⚠ Note: Fire OS launcher CANNOT be replaced", "Amazon blocks it at priority 950", "launcher_note")
        for (launcher in CapabilityRegistry.TV_LAUNCHERS) {
            items += SettingsItem.Row(
                "Set ${launcher.name} as HOME",
                "${launcher.notes} — requires installation first",
                "launcher_${launcher.pkg}"
            )
        }
        items += SettingsItem.Row("Optimize HOME button response", "min_futurity=0 alarm hack", "launcher_timing")

        // ── 3. Sideloading ────────────────────────────────────────────────────
        items += SettingsItem.Header("Sideloading & App Install")
        items += SettingsItem.Row("Enable Unknown Sources globally", "install_non_market_apps=1", "sideload_on")
        items += SettingsItem.Row("Grant Downloader app install rights", "appops REQUEST_INSTALL_PACKAGES", "sideload_downloader")
        items += SettingsItem.Row("Install Aurora Store instructions", "Play Store alternative (no GMS needed)", "aurora_info")

        // ── 4. OTA Blocking ───────────────────────────────────────────────────
        items += SettingsItem.Header("OTA Update Control")
        items += SettingsItem.Row("Block OTA background wakeup", "AppOps + netpolicy (PROTECTED pkg workaround)", "ota_block")
        items += SettingsItem.Row("Restore OTA updates", "re-enable OTA background", "ota_restore")

        // ── 5. Ads & Promos ───────────────────────────────────────────────────
        items += SettingsItem.Header("Ads & Promotional Content  (${CapabilityRegistry.FIRETV_ADS_AND_PROMO.size} pkgs)")
        items += SettingsItem.Row("Disable all ads/promos", "one-tap", "cat_ads")
        for (e in CapabilityRegistry.FIRETV_ADS_AND_PROMO) items += e.toRow()

        // ── 6. ACR & Tracking ─────────────────────────────────────────────────
        items += SettingsItem.Header("ACR & Commercial Tracking  (${CapabilityRegistry.FIRETV_ACR_AND_TRACKING.size} pkgs)")
        items += SettingsItem.Row("Disable all ACR/tracking", "one-tap", "cat_acr")
        for (e in CapabilityRegistry.FIRETV_ACR_AND_TRACKING) items += e.toRow()

        // ── 7. Telemetry ──────────────────────────────────────────────────────
        items += SettingsItem.Header("Telemetry & Metrics  (${CapabilityRegistry.FIRETV_TELEMETRY.size} pkgs)")
        items += SettingsItem.Row("Disable all telemetry", "one-tap", "cat_telem")
        for (e in CapabilityRegistry.FIRETV_TELEMETRY) items += e.toRow()

        // ── 8. Alexa background ───────────────────────────────────────────────
        items += SettingsItem.Header("Alexa Background Services  (${CapabilityRegistry.FIRETV_ALEXA_BACKGROUND.size} pkgs)")
        items += SettingsItem.Row("Disable Alexa background (button still works)", "one-tap", "cat_alexa")
        for (e in CapabilityRegistry.FIRETV_ALEXA_BACKGROUND) items += e.toRow()

        // ── 9. Cloud sync ─────────────────────────────────────────────────────
        items += SettingsItem.Header("Cloud Sync & Remote Config  (${CapabilityRegistry.FIRETV_CLOUD_SYNC.size} pkgs)")
        items += SettingsItem.Row("Disable all cloud sync", "one-tap", "cat_cloud")
        for (e in CapabilityRegistry.FIRETV_CLOUD_SYNC) items += e.toRow()

        // ── 10. OTA nag ───────────────────────────────────────────────────────
        items += SettingsItem.Header("OTA Nag Packages  (${CapabilityRegistry.FIRETV_OTA_NAG.size} pkgs)")
        items += SettingsItem.Row("Disable OTA nag apps", "one-tap", "cat_ota")
        for (e in CapabilityRegistry.FIRETV_OTA_NAG) items += e.toRow()

        // ── 11. Demos & stubs ─────────────────────────────────────────────────
        items += SettingsItem.Header("Demos, Stubs & Dead Content  (${CapabilityRegistry.FIRETV_DEMOS_AND_STUBS.size} pkgs)")
        items += SettingsItem.Row("Disable all demos/stubs", "one-tap", "cat_demos")
        for (e in CapabilityRegistry.FIRETV_DEMOS_AND_STUBS) items += e.toRow()

        // ── 12. MASTER batch ──────────────────────────────────────────────────
        items += SettingsItem.Header("Master Batch Operations")
        val safeCount = CapabilityRegistry.FIRETV_ALL_SAFE.size
        items += SettingsItem.Row("DISABLE EVERYTHING safe ($safeCount packages)", "max debloat", "disable_all")
        items += SettingsItem.Row("Restore ALL disabled packages", "full reversal", "restore_all")

        // ── 13. Display ───────────────────────────────────────────────────────
        items += SettingsItem.Header("Display & Performance")
        items += SettingsItem.Row("Reset display size",   "wm size reset", "wm_reset")
        items += SettingsItem.Row("Reset display density","wm density reset", "wm_density_reset")
        items += SettingsItem.Row("Disable animations",   "0x scale", "anim_off")
        items += SettingsItem.Row("Enable animations (1x)","normal", "anim_on")
        items += SettingsItem.Row("Grant all permissions", "pm grant all declared", "grant_all")
        items += SettingsItem.Row("Open ADB Console",      "elevated terminal", "open_console")
        items += SettingsItem.Row("Device diagnostics",    "getprop + build info", "device_info")

        adapter.update(items)
        setToolbarInfo(if (connected) "shell active" else "no shell")
    }

    private fun BloatEntry.toRow(): SettingsItem.Row {
        val displayLabel = if (!safe) "⚠ $label" else label
        val tag = if (!safe) "warn_$pkg" else pkg
        return SettingsItem.Row(displayLabel, pkg.substringAfterLast('.'), tag)
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        val shell = AdbApp.mgr(this).shell
        val tag = item.tag as? String ?: return

        when (tag) {
            "open_wizard"   -> startActivity(android.content.Intent(this, AdbSetupWizardActivity::class.java))
            "open_console"  -> startActivity(android.content.Intent(this, AdbConsoleActivity::class.java))
            "launcher_note" -> AlertDialog.Builder(this)
                .setTitle("Fire OS Launcher Limitation")
                .setMessage("Amazon sets com.amazon.tv.launcher at HOME priority 950 and pm disable-user is refused. " +
                    "The Amazon Home screen cannot be replaced.\n\n" +
                    "However, you can still set a custom launcher as an ALTERNATIVE home — the system will ask " +
                    "which to use on Home press. Use the 'Set as HOME' buttons below to register one.")
                .setPositiveButton("OK", null).show()

            "harden_all" -> {
                if (shell == null) { noShell(); return }
                Thread({
                    shell.hardenPrivacy()
                    // Also disable the ACR and Wi-Fi locker packages
                    shell.disablePackage("com.amazon.tv.acr")
                    shell.disablePackage("com.amazon.wifilocker")
                    handler.post { Toast.makeText(this, "Privacy hardened", Toast.LENGTH_SHORT).show() }
                }, "harden").also { it.isDaemon = true; it.start() }
            }
            "disable_acr" -> {
                if (shell == null) { noShell(); return }
                Thread({
                    shell.exec("settings put global acr_enabled 0")
                    shell.disablePackage("com.amazon.tv.acr")
                    shell.disablePackage("com.amazon.hedwig")
                    handler.post { Toast.makeText(this, "ACR + screen fingerprinting disabled", Toast.LENGTH_SHORT).show() }
                }, "acr-off").also { it.isDaemon = true; it.start() }
            }
            "ads_off" -> runBg(shell, {
                shell!!.exec("settings put global limit_ad_tracking 1")
                shell.exec("settings put secure limit_ad_tracking 1")
                shell.exec("settings put global interest_based_ads_enabled 0")
            }, "Ad tracking disabled")
            "wifi_locker_off" -> runBg(shell, { shell!!.disablePackage("com.amazon.wifilocker") }, "Wi-Fi password upload blocked")
            "location_off" -> runBg(shell, {
                shell!!.exec("settings put global location_global_kill_switch 1")
                shell.exec("settings put secure location_providers_allowed ''")
            }, "Location disabled")
            "autoplay_off" -> runBg(shell, { shell!!.exec("settings put global autoplay_on_details_page_key 0") }, "Autoplay off")
            "dns_adguard"  -> runBg(shell, { shell!!.setPrivateDns("dns.adguard-dns.com") }, "Private DNS: AdGuard")
            "dns_off"      -> runBg(shell, { shell!!.disablePrivateDns() }, "DNS: system default")

            "sideload_on"  -> runBg(shell, { shell!!.enableSideloading() }, "Unknown sources enabled")
            "sideload_downloader" -> runBg(shell, {
                shell!!.exec("appops set com.elst.firetv.phone REQUEST_INSTALL_PACKAGES allow")
                shell.exec("appops set com.amazon.tv.filemanager REQUEST_INSTALL_PACKAGES allow")
            }, "Downloader install rights granted")
            "aurora_info"  -> showAuroraInfo()

            "ota_block"    -> runBg(shell, { shell!!.blockOtaBackground() }, "OTA background blocked")
            "ota_restore"  -> runBg(shell, { shell!!.restoreOtaBackground() }, "OTA restored")
            "launcher_timing" -> {
                if (shell == null) { noShell(); return }
                Thread({
                    val sdk = try { shell.getprop("ro.build.version.sdk").toIntOrNull() ?: 28 } catch (_: Exception) { 28 }
                    shell.optimizeLauncherHoming(sdk)
                    handler.post { Toast.makeText(this, "Launcher response optimized (SDK $sdk path)", Toast.LENGTH_SHORT).show() }
                }, "launcher-timing").also { it.isDaemon = true; it.start() }
            }

            // Category one-taps
            "cat_ads"    -> batchDisable(shell, CapabilityRegistry.FIRETV_ADS_AND_PROMO.filter { it.safe })
            "cat_acr"    -> batchDisable(shell, CapabilityRegistry.FIRETV_ACR_AND_TRACKING.filter { it.safe })
            "cat_telem"  -> batchDisable(shell, CapabilityRegistry.FIRETV_TELEMETRY)
            "cat_alexa"  -> batchDisable(shell, CapabilityRegistry.FIRETV_ALEXA_BACKGROUND)
            "cat_cloud"  -> batchDisable(shell, CapabilityRegistry.FIRETV_CLOUD_SYNC)
            "cat_ota"    -> batchDisable(shell, CapabilityRegistry.FIRETV_OTA_NAG)
            "cat_demos"  -> batchDisable(shell, CapabilityRegistry.FIRETV_DEMOS_AND_STUBS.filter { it.safe })

            "disable_all"-> confirmBatchDisable(shell, CapabilityRegistry.FIRETV_ALL_SAFE)
            "restore_all"-> confirmBatchRestore(shell)

            "wm_reset"         -> runBg(shell, { shell!!.resetDisplaySize() },  "Display size reset")
            "wm_density_reset" -> runBg(shell, { shell!!.resetDensity() },      "Density reset")
            "anim_off"         -> runBg(shell, { shell!!.setAnimationScale(0f) }, "Animations off")
            "anim_on"          -> runBg(shell, { shell!!.setAnimationScale(1f) }, "Animations 1x")
            "grant_all"        -> {
                if (shell == null) { noShell(); return }
                Thread({
                    val caps = com.deekshith.tvsettingspro.adb.CapabilityRegistry.setup(shell, this)
                    handler.post { Toast.makeText(this, "Granted. Shell: ${caps.uid}", Toast.LENGTH_LONG).show(); buildList() }
                }, "grant-all").also { it.isDaemon = true; it.start() }
            }
            "device_info" -> {
                if (shell == null) { noShell(); return }
                Thread({
                    val info = shell.exec("getprop | grep -E '(ro.product|ro.build.version|ro.fireos)'")
                    handler.post {
                        AlertDialog.Builder(this).setTitle("Device Info").setMessage(info).setPositiveButton("OK", null).show()
                    }
                }, "dev-info").also { it.isDaemon = true; it.start() }
            }

            else -> when {
                tag.startsWith("launcher_") -> {
                    val pkg     = tag.removePrefix("launcher_")
                    val launcher= CapabilityRegistry.TV_LAUNCHERS.find { it.pkg == pkg } ?: return
                    if (shell == null) { noShell(); return }
                    confirmLauncherSet(shell, launcher)
                }
                tag.startsWith("warn_") -> {
                    val pkg = tag.removePrefix("warn_")
                    AlertDialog.Builder(this)
                        .setTitle("⚠ Caution")
                        .setMessage("$pkg\n\nThis package may cause a black screen if disabled alongside others on some Fire TV builds (confirmed AFTKM, AFTKRT).\n\nDisable alone and test, or skip it.")
                        .setPositiveButton("Disable anyway") { _, _ -> runBg(shell, { shell!!.disablePackage(pkg) }, "Disabled $pkg") }
                        .setNegativeButton("Skip", null).show()
                }
                tag.contains('.') -> {
                    if (shell == null) { noShell(); return }
                    val inProtected = tag in CapabilityRegistry.FIRETV_PROTECTED
                    if (inProtected) showProtectedPackageOptions(shell, tag, item.title)
                    else showPackageOptions(shell, tag, item.title)
                }
            }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun runBg(shell: AdbShell?, action: () -> Unit, successMsg: String) {
        if (shell == null) { noShell(); return }
        Thread({
            val error = try { action(); null } catch (e: Exception) { e.message }
            handler.post {
                if (error != null) Toast.makeText(this, "Failed: $error", Toast.LENGTH_LONG).show()
                else Toast.makeText(this, successMsg, Toast.LENGTH_SHORT).show()
                buildList()
            }
        }, "ft-cmd").also { it.isDaemon = true; it.start() }
    }

    private fun batchDisable(shell: AdbShell?, entries: List<BloatEntry>) {
        if (shell == null) { noShell(); return }
        Thread({
            var ok = 0; var err = 0
            for (e in entries) {
                if (shell.disablePackage(e.pkg).contains("new state: disabled")) ok++ else err++
            }
            handler.post { Toast.makeText(this, "$ok disabled, $err absent or refused", Toast.LENGTH_SHORT).show(); buildList() }
        }, "batch").also { it.isDaemon = true; it.start() }
    }

    private fun confirmBatchDisable(shell: AdbShell?, entries: List<BloatEntry>) {
        if (shell == null) { noShell(); return }
        AlertDialog.Builder(this)
            .setTitle("Disable ${entries.size} packages?")
            .setMessage("Optional packages; review affected features before applying. com.amazon.imp is excluded.\n\nThis will take ~30 seconds.")
            .setPositiveButton("Disable All") { _, _ -> batchDisable(shell, entries) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun confirmBatchRestore(shell: AdbShell?) {
        if (shell == null) { noShell(); return }
        AlertDialog.Builder(this)
            .setTitle("Restore all disabled packages?")
            .setPositiveButton("Restore") { _, _ ->
                Thread({
                    val off = shell.listPackages("-d").lines().map { it.removePrefix("package:").trim() }.toSet()
                    val known = with(CapabilityRegistry) { FIRETV_ADS_AND_PROMO + FIRETV_ACR_AND_TRACKING + FIRETV_TELEMETRY + FIRETV_ALEXA_BACKGROUND + FIRETV_CLOUD_SYNC + FIRETV_OTA_NAG + FIRETV_DEMOS_AND_STUBS }
                    CapabilityRegistry.restorePackages(shell, known.map { it.pkg }.filter { it in off })
                    handler.post { Toast.makeText(this, "Packages restored", Toast.LENGTH_SHORT).show(); buildList() }
                }, "restore").also { it.isDaemon = true; it.start() }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun confirmLauncherSet(shell: AdbShell, launcher: CapabilityRegistry.LauncherOption) {
        AlertDialog.Builder(this)
            .setTitle("Set ${launcher.name} as HOME?")
            .setMessage("Package: ${launcher.pkg}\n\n${launcher.name} must already be installed.\n\n" +
                "Fire OS cannot fully replace Amazon's launcher — this registers ${launcher.name} as an " +
                "additional HOME option. Home press will ask which to use (or remember your choice).")
            .setPositiveButton("Set") { _, _ ->
                Thread({
                    val installed = shell.exec("pm list packages ${launcher.pkg}").contains(launcher.pkg)
                    if (!installed) {
                        handler.post {
                            AlertDialog.Builder(this).setTitle("Not installed")
                                .setMessage("Install ${launcher.pkg} first.").setPositiveButton("OK", null).show()
                        }
                        return@Thread
                    }
                    val r = shell.setHomeLauncher(launcher.pkg, launcher.activity)
                    shell.grantLauncherExtras(launcher.pkg)
                    val sdk = shell.getprop("ro.build.version.sdk").toIntOrNull() ?: 28
                    shell.optimizeLauncherHoming(sdk)
                    handler.post { Toast.makeText(this, "Launcher: $r", Toast.LENGTH_LONG).show() }
                }, "launcher-set").also { it.isDaemon = true; it.start() }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showPackageOptions(shell: AdbShell, pkg: String, label: String) {
        AlertDialog.Builder(this)
            .setTitle(label)
            .setMessage("$pkg\n\nAll pm disable-user operations are reversible.")
            .setPositiveButton("Disable") { _, _ -> runBg(shell, { shell.disablePackage(pkg) }, "Disabled") }
            .setNeutralButton("Enable")   { _, _ -> runBg(shell, { shell.enablePackage(pkg) },  "Enabled") }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showProtectedPackageOptions(shell: AdbShell, pkg: String, label: String) {
        AlertDialog.Builder(this)
            .setTitle("$label — PROTECTED")
            .setMessage("$pkg\n\nAmazon blocks pm disable-user for this package.\n\n" +
                "Available: starve it via AppOps (block background wakeup, block network).")
            .setPositiveButton("Starve via AppOps") { _, _ ->
                Thread({
                    shell.setAppOp(pkg, "RUN_IN_BACKGROUND", "ignore")
                    shell.setAppOp(pkg, "WAKE_LOCK", "ignore")
                    val uid = shell.getAppUid(pkg)
                    if (uid > 0) shell.blockNetworkBackground(uid)
                    handler.post { Toast.makeText(this, "$label starved (AppOps + netpolicy)", Toast.LENGTH_SHORT).show() }
                }, "appops").also { it.isDaemon = true; it.start() }
            }
            .setNeutralButton("Restore AppOps") { _, _ ->
                Thread({
                    shell.setAppOp(pkg, "RUN_IN_BACKGROUND", "allow")
                    shell.setAppOp(pkg, "WAKE_LOCK", "allow")
                    handler.post { Toast.makeText(this, "AppOps restored", Toast.LENGTH_SHORT).show() }
                }, "appops-restore").also { it.isDaemon = true; it.start() }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showAuroraInfo() {
        AlertDialog.Builder(this)
            .setTitle("Aurora Store — Play Store Alternative")
            .setMessage(
                "Google Play Services CANNOT be installed on Fire OS (DRM mismatch).\n\n" +
                "Aurora Store is an open-source Play Store client that works WITHOUT Google account " +
                "or GMS on Fire OS 7/8.\n\n" +
                "1. Download AuroraStore_*.apk to a PC or use the Downloader app\n" +
                "2. Enable Unknown Sources (Sideloading section above)\n" +
                "3. Sideload Aurora Store\n" +
                "4. Aurora works for all free apps. Paid apps need a Google account.\n\n" +
                "Apps requiring Play Services (some games) won't run on Fire OS."
            )
            .setPositiveButton("OK", null).show()
    }

    private fun noShell() =
        Toast.makeText(this, "Connect ADB first (Harnessing Engine)", Toast.LENGTH_SHORT).show()
}
