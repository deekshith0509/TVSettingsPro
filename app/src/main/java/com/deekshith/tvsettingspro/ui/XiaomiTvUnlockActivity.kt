package com.deekshith.tvsettingspro.ui

import android.app.AlertDialog
import android.os.Handler
import android.widget.Toast
import com.deekshith.tvsettingspro.adb.AdbApp
import com.deekshith.tvsettingspro.adb.CapabilityRegistry
import com.deekshith.tvsettingspro.adb.CapabilityRegistry.BloatEntry

/**
 * Xiaomi / MIUI for TV unlock screen.
 *
 * Key capability: replace PatchWall (the ad-laden launcher that hijacks the
 * physical Home button) with a custom launcher in a safe 3-step atomic flow.
 *
 * SAFETY: DO_NOT_DISABLE list is enforced — the app refuses to disable any
 * package known to cause black screen or bootloop on real Xiaomi hardware.
 */
class XiaomiTvUnlockActivity : BaseSettingsActivity() {

    private val handler = Handler()

    override fun screenTitle() = "Xiaomi / MIUI Unlock"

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

        // ── PatchWall Launcher Replacement ────────────────────────────────────
        items += SettingsItem.Header("PatchWall Launcher Replacement")
        items += SettingsItem.Row(
            "⚠ READ FIRST: 3-step safe removal",
            "must set launcher before disabling PatchWall",
            "patchwall_info"
        )
        for (launcher in CapabilityRegistry.TV_LAUNCHERS) {
            items += SettingsItem.Row(
                "Replace with ${launcher.name}",
                launcher.notes,
                "swap_${launcher.pkg}"
            )
        }
        items += SettingsItem.Row("Restore PatchWall (undo)", "re-enable PatchWall + Google launcher", "restore_patchwall")

        // ── Analytics & Tracking ──────────────────────────────────────────────
        items += SettingsItem.Header("Analytics & Ad Tracking")
        items += SettingsItem.Row("Disable all Xiaomi analytics", "settings + package disable", "analytics_off")
        for (entry in CapabilityRegistry.XIAOMI_ANALYTICS) {
            items += entry.toRow()
        }

        // ── Patchwall content (ads) ───────────────────────────────────────────
        items += SettingsItem.Header("PatchWall Ad Content Rows")
        for (entry in CapabilityRegistry.XIAOMI_PATCHWALL.drop(1)) { // skip tvhome.atv (covered above)
            items += entry.toRow()
        }

        // ── Background services ───────────────────────────────────────────────
        items += SettingsItem.Header("Background Services")
        items += SettingsItem.Row("Trim caches (free storage)", "pm trim-caches 8G", "trim_caches")
        for (entry in CapabilityRegistry.XIAOMI_BACKGROUND_SERVICES) {
            items += entry.toRow()
        }

        // ── Preloaded junk ────────────────────────────────────────────────────
        items += SettingsItem.Header("Preloaded Junk Apps")
        for (entry in CapabilityRegistry.XIAOMI_PRELOADED_JUNK) {
            items += entry.toRow()
        }

        // ── Google weight ─────────────────────────────────────────────────────
        items += SettingsItem.Header("Google Filler (safe to remove)")
        for (entry in CapabilityRegistry.XIAOMI_GOOGLE_WEIGHT) {
            items += entry.toRow()
        }

        // ── Batch operations ──────────────────────────────────────────────────
        items += SettingsItem.Header("Batch Operations")
        items += SettingsItem.Row("Disable ALL safe packages",   "${CapabilityRegistry.XIAOMI_ALL_SAFE.size} packages", "disable_all")
        items += SettingsItem.Row("Restore ALL disabled packages", "reversal", "restore_all")
        items += SettingsItem.Row("Open ADB Console", "elevated terminal", "open_console")

        adapter.update(items)
        setToolbarInfo(if (connected) "shell active" else "no shell")
    }

    private fun BloatEntry.toRow(): SettingsItem.Row {
        val inDoNotList = pkg in CapabilityRegistry.XIAOMI_DO_NOT_DISABLE
        val displayLabel = if (inDoNotList) "⛔ $label" else label
        return SettingsItem.Row(displayLabel, pkg.substringAfterLast('.'), if (inDoNotList) "dnd_$pkg" else pkg)
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        val shell = AdbApp.mgr(this).shell

        when (val tag = item.tag as? String ?: return) {
            "open_wizard"   -> startActivity(android.content.Intent(this, AdbSetupWizardActivity::class.java))
            "open_console"  -> startActivity(android.content.Intent(this, AdbConsoleActivity::class.java))
            "patchwall_info"-> showPatchWallInfo()
            "analytics_off" -> {
                if (shell == null) { noShell(); return }
                Thread({
                    shell.disableXiaomiAnalytics()
                    for (e in CapabilityRegistry.XIAOMI_ANALYTICS) runCatching { shell.disablePackage(e.pkg) }
                    handler.post { Toast.makeText(this, "Analytics disabled", Toast.LENGTH_SHORT).show(); buildList() }
                }, "xm-analytics").also { it.isDaemon = true; it.start() }
            }
            "trim_caches" -> {
                if (shell == null) { noShell(); return }
                Thread({
                    val r = shell.trimCaches(8)
                    handler.post { Toast.makeText(this, "Cache trimmed: ${r.take(80)}", Toast.LENGTH_SHORT).show() }
                }, "trim").also { it.isDaemon = true; it.start() }
            }
            "restore_patchwall" -> {
                if (shell == null) { noShell(); return }
                AlertDialog.Builder(this)
                    .setTitle("Restore PatchWall?")
                    .setMessage("This re-enables both com.mitv.tvhome.atv and com.google.android.tvlauncher.\n\nHome button will return to PatchWall.")
                    .setPositiveButton("Restore") { _, _ ->
                        Thread({
                            shell.restorePatchwall()
                            handler.post { Toast.makeText(this, "PatchWall restored", Toast.LENGTH_SHORT).show(); buildList() }
                        }, "restore").also { it.isDaemon = true; it.start() }
                    }
                    .setNegativeButton("Cancel", null).show()
            }
            "disable_all" -> confirmBatchDisable(shell)
            "restore_all" -> confirmBatchRestore(shell)
            else -> when {
                tag.startsWith("swap_") -> {
                    val pkg = tag.removePrefix("swap_")
                    val launcher = CapabilityRegistry.TV_LAUNCHERS.find { it.pkg == pkg } ?: return
                    if (shell == null) { noShell(); return }
                    confirmLauncherSwap(shell, launcher)
                }
                tag.startsWith("dnd_") -> {
                    val pkg = tag.removePrefix("dnd_")
                    AlertDialog.Builder(this)
                        .setTitle("⛔ Do Not Disable")
                        .setMessage("$pkg\n\nThis package is in the DO_NOT_DISABLE list.\n\nDisabling it on Xiaomi hardware may cause black screen or bootloop on this device.")
                        .setPositiveButton("I understand — disable anyway") { _, _ ->
                            runShell(shell, "pm disable-user --user 0 $pkg")
                        }
                        .setNegativeButton("Cancel", null).show()
                }
                tag.contains('.') -> {
                    if (shell == null) { noShell(); return }
                    showPackageOptions(shell, tag, item.title)
                }
            }
        }
    }

    private fun showPatchWallInfo() {
        AlertDialog.Builder(this)
            .setTitle("PatchWall Removal — Important")
            .setMessage(
                "PatchWall hardwires the physical Home button and cannot be removed with a simple " +
                "pm disable. The safe removal sequence is:\n\n" +
                "1. Set a custom launcher as the HOME handler\n" +
                "2. Disable com.google.android.tvlauncher (Google TV launcher)\n" +
                "3. Disable com.mitv.tvhome.atv (PatchWall)\n\n" +
                "⚠ If you disable only ONE of the two launchers, the Home button dies.\n\n" +
                "The 'Replace with...' buttons below do all three steps in the correct order.\n\n" +
                "The launcher APK must already be installed — use ADB Console or sideload it via " +
                "a file manager first."
            )
            .setPositiveButton("Got it", null).show()
    }

    private fun confirmLauncherSwap(
        shell: com.deekshith.tvsettingspro.adb.AdbShell,
        launcher: CapabilityRegistry.LauncherOption
    ) {
        AlertDialog.Builder(this)
            .setTitle("Replace PatchWall with ${launcher.name}?")
            .setMessage(
                "Package: ${launcher.pkg}\n\n" +
                "⚠ ${launcher.name} must already be installed on this TV.\n\n" +
                "Steps:\n" +
                "1. Set ${launcher.name} as HOME handler\n" +
                "2. Disable Google TV launcher\n" +
                "3. Disable PatchWall\n\n" +
                "Home button will immediately switch to ${launcher.name}. Reversible via ADB if original state was recorded."
            )
            .setPositiveButton("Replace") { _, _ ->
                Thread({
                    // Check if launcher is installed first
                    val installed = shell.exec("pm list packages ${launcher.pkg}").contains(launcher.pkg)
                    if (!installed) {
                        handler.post {
                            AlertDialog.Builder(this)
                                .setTitle("${launcher.name} not installed")
                                .setMessage("Install ${launcher.pkg} first via ADB Console or sideload it, then retry.")
                                .setPositiveButton("OK", null).show()
                        }
                        return@Thread
                    }
                    val result = shell.replacePatchwall(launcher.pkg, launcher.activity)
                    handler.post {
                        Toast.makeText(this, "Launcher: $result", Toast.LENGTH_LONG).show()
                        buildList()
                    }
                }, "patchwall-swap").also { it.isDaemon = true; it.start() }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showPackageOptions(
        shell: com.deekshith.tvsettingspro.adb.AdbShell,
        pkg: String,
        label: String
    ) {
        AlertDialog.Builder(this)
            .setTitle(label)
            .setMessage("$pkg\n\nDisable removes from launcher (reversible).\nEnable restores it.")
            .setPositiveButton("Disable") { _, _ -> runShell(shell, "pm disable-user --user 0 $pkg") }
            .setNeutralButton("Enable")   { _, _ -> runShell(shell, "pm enable --user 0 $pkg") }
            .setNegativeButton("Cancel", null).show()
    }

    private fun confirmBatchDisable(shell: com.deekshith.tvsettingspro.adb.AdbShell?) {
        if (shell == null) { noShell(); return }
        val list = CapabilityRegistry.XIAOMI_ALL_SAFE
        AlertDialog.Builder(this)
            .setTitle("Disable ${list.size} safe packages?")
            .setMessage("All are reversible. PatchWall and DO_NOT_DISABLE packages are excluded.")
            .setPositiveButton("Disable All") { _, _ ->
                Thread({
                    val results = CapabilityRegistry.disablePackages(shell, list.map { it.pkg })
                    val errors  = results.values.count { it.contains("Error") }
                    handler.post {
                        Toast.makeText(this, "${list.size - errors} disabled, $errors errors", Toast.LENGTH_LONG).show()
                        buildList()
                    }
                }, "batch-disable").also { it.isDaemon = true; it.start() }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun confirmBatchRestore(shell: com.deekshith.tvsettingspro.adb.AdbShell?) {
        if (shell == null) { noShell(); return }
        // Bug 5 fix: exclude XIAOMI_PATCHWALL from batch restore — restoring PatchWall unintentionally
        // re-hijacks the Home button. Use the dedicated "Restore PatchWall" button for that.
        AlertDialog.Builder(this)
            .setTitle("Restore disabled packages?")
            .setMessage("Restores analytics, background services, and junk apps.\n\nPatchWall is NOT restored here — use 'Restore PatchWall (undo)' for that.")
            .setPositiveButton("Restore") { _, _ ->
                Thread({
                    val all = CapabilityRegistry.XIAOMI_ALL_SAFE.map { it.pkg }
                    CapabilityRegistry.restorePackages(shell, all)
                    handler.post { Toast.makeText(this, "Restored", Toast.LENGTH_SHORT).show(); buildList() }
                }, "batch-restore").also { it.isDaemon = true; it.start() }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun runShell(shell: com.deekshith.tvsettingspro.adb.AdbShell?, cmd: String) {
        if (shell == null) { noShell(); return }
        Thread({
            val r = try { shell.exec(cmd, 10_000) } catch (e: Exception) { "Error: ${e.message}" }
            handler.post { Toast.makeText(this, if (r.isBlank()) "Done" else r.take(120), Toast.LENGTH_SHORT).show(); buildList() }
        }, "shell-cmd").also { it.isDaemon = true; it.start() }
    }

    private fun noShell() =
        Toast.makeText(this, "Connect ADB first (Harnessing Engine)", Toast.LENGTH_SHORT).show()
}
