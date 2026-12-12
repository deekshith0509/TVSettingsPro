package com.deekshith.tvsettingspro.util

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/**
 * Dynamic suspicious-app / proxyware scanner.
 *
 * Instead of a fixed list of package names, this scans every installed package
 * live and flags apps by:
 *   1. Known proxyware / residential-proxy package name patterns.
 *   2. Package-name keyword heuristics (proxy, vpn, miner, adware ...).
 *   3. Dangerous runtime permissions relative to being a background service.
 *
 * The result adapts to whatever is actually installed on the device.
 */
object AppScanner {

    enum class Severity { HIGH, MEDIUM, LOW }

    /** How certain we are that this finding reflects a real threat vs. normal behavior. */
    enum class Confidence {
        CONFIRMED,      // matched a known proxyware/miner pattern
        HEURISTIC,      // flagged by permission combination
        INFORMATIONAL   // boot-registered service — normal behavior, surfaced for transparency
    }

    data class Finding(
        val packageName: String,
        val label: String,
        val isSystem: Boolean,
        val reasons: List<String>,
        val severity: Severity,
        val confidence: Confidence = Confidence.HEURISTIC
    )

    // Substrings of package names strongly associated with residential proxyware
    // / bandwidth-selling SDKs seen bundled on cheap Android TV boxes.
    private val PROXYWARE_KEYWORDS = listOf(
        "proxy", "proxyrack", "proxypeer", "peer2profit", "peer2p", "packetstream",
        "earnapp", "honeygain", "pawns", "iproyal", "brightdata", "luminati",
        "asocks", "connectbytes", "n2.systems", "infatica", "repocket", "traffmonetizer"
    )

    private val VPN_KEYWORDS = listOf("vpn", "windscribe", "tunnel", "shadowsocks")
    private val MINER_KEYWORDS = listOf("miner", "coinhive", "xmrig", "cryptonight")
    private val ADWARE_KEYWORDS = listOf("adware", "adsdk", "popads")

    // Curated bloat commonly preinstalled on cheap Amlogic/CVTE Android TVs.
    // These are safe to remove for a leaner box (all reversible via
    // `pm install-existing <pkg>`), but we never auto-remove: we only flag.
    val KNOWN_BLOAT = setOf(
        "com.facebook.katana", "com.facebook.system", "com.facebook.appmanager",
        "com.facebook.services", "com.android.facebook",
        "com.amazon.avod.thirdpartyclient",  // Prime Video: auto-starts, heavy
        "com.google.android.youtube.tv",   // replaced by SmartTube (user choice)
        "com.stark.store", "com.cvte.tv.launcher.space.skin",
        "com.droidlogic.promptuser", "com.android.dreams.basic",
        "com.android.wallpaper.holospiral", "com.android.email",
        "com.svox.pico", "com.android.bluetoothmidiservice"
    )

    /** True if the package is on the curated bloat list. */
    fun isBloat(pkg: String): Boolean = pkg in KNOWN_BLOAT

    data class AutoStart(
        val packageName: String,
        val label: String,
        val isSystem: Boolean,
        val isBloat: Boolean
    )

    /**
     * Apps that auto-start at boot, as typed rows for the Auto-start manager.
     * Same detection as [autoStartApps] but returns lighter [AutoStart] rows.
     */
    fun autoStartList(ctx: Context): List<AutoStart> {
        return autoStartApps(ctx).map {
            AutoStart(it.packageName, it.label, it.isSystem, isBloat(it.packageName))
        }
    }

    /**
     * Packages that register a BOOT_COMPLETED receiver, i.e. they auto-start and
     * run in the background from boot. On a 2-core / 486MB TV these are the main
     * performance drag. Detected dynamically by querying the boot broadcast.
     * Excludes core system packages we should never touch.
     */
    fun autoStartApps(ctx: Context): List<Finding> {
        val pm = ctx.packageManager
        val intent = android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED)
        val receivers = try {
            pm.queryBroadcastReceivers(intent, 0)
        } catch (_: Exception) { emptyList() }

        val out = LinkedHashMap<String, Finding>()
        for (ri in receivers) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == ctx.packageName) continue
            if (out.containsKey(pkg)) continue
            val ai = try { pm.getApplicationInfo(pkg, 0) } catch (_: Exception) { continue }
            val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            // Skip essential OS packages; flag everything else that auto-starts.
            val essential = pkg.startsWith("com.android.") || pkg == "android" ||
                pkg.startsWith("com.cvte.") || pkg.startsWith("com.droidlogic")
            if (isSystem && essential) continue
            val label = try { pm.getApplicationLabel(ai).toString() } catch (_: Exception) { pkg }
            val sev = if (isBloat(pkg)) Severity.MEDIUM else Severity.LOW
            out[pkg] = Finding(pkg, label, isSystem, listOf("Auto-starts at boot (background)"), sev,
                Confidence.INFORMATIONAL)
        }
        return out.values.sortedWith(compareBy({ it.severity.ordinal }, { it.label.lowercase() }))
    }

    fun scan(ctx: Context): List<Finding> {
        val pm = ctx.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val findings = mutableListOf<Finding>()

        for (app in apps) {
            // Never flag our own app
            if (app.packageName == ctx.packageName) continue

            val reasons = mutableListOf<String>()
            var severity = Severity.LOW
            var confidence = Confidence.HEURISTIC
            val pkgLower = app.packageName.lowercase()
            val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0

            // 1. Proxyware name match -> HIGH / HEURISTIC
            PROXYWARE_KEYWORDS.firstOrNull { pkgLower.contains(it) }?.let {
                reasons += "Package name contains proxy-related keyword: '$it'"
                severity = Severity.HIGH
                confidence = Confidence.HEURISTIC
            }
            // 2. Miner -> HIGH / HEURISTIC
            MINER_KEYWORDS.firstOrNull { pkgLower.contains(it) }?.let {
                reasons += "Package name contains mining-related keyword: '$it'"
                severity = Severity.HIGH
                confidence = Confidence.HEURISTIC
            }
            // 3. VPN / tunnel -> MEDIUM / HEURISTIC (could be legit)
            VPN_KEYWORDS.firstOrNull { pkgLower.contains(it) }?.let {
                reasons += "VPN/tunnel keyword: '$it'"
                if (severity != Severity.HIGH) severity = Severity.MEDIUM
            }
            // 4. Adware -> MEDIUM / HEURISTIC
            ADWARE_KEYWORDS.firstOrNull { pkgLower.contains(it) }?.let {
                reasons += "Adware keyword: '$it'"
                if (severity != Severity.HIGH) severity = Severity.MEDIUM
            }

            // 5. Permission heuristic for non-system apps
            if (!isSystem) {
                val perms = requestedPermissions(pm, app.packageName)
                val hasVpn = declaresVpnService(pm, app.packageName)
                val hasBoot = perms.contains("android.permission.RECEIVE_BOOT_COMPLETED")
                val hasNet = perms.contains("android.permission.INTERNET")
                val hasForeground = perms.any { it.contains("FOREGROUND_SERVICE") } ||
                                    perms.contains("android.permission.WAKE_LOCK")
                if (hasVpn && hasBoot) {
                    reasons += "Runs VPN + auto-starts at boot"
                    if (severity == Severity.LOW) severity = Severity.MEDIUM
                }
                if (hasNet && hasBoot && hasForeground && reasons.isEmpty()) {
                    reasons += "Background network service that auto-starts at boot"
                }
            }

            if (reasons.isNotEmpty()) {
                findings += Finding(
                    packageName = app.packageName,
                    label = try { pm.getApplicationLabel(app).toString() } catch (_: Exception) { app.packageName },
                    isSystem = isSystem,
                    reasons = reasons,
                    severity = severity,
                    confidence = confidence
                )
            }
        }

        // Highest severity first, then by name
        return findings.sortedWith(compareBy({ it.severity.ordinal }, { it.label.lowercase() }))
    }

    private fun requestedPermissions(pm: PackageManager, pkg: String): Set<String> {
        return try {
            pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
                .requestedPermissions?.toSet() ?: emptySet()
        } catch (_: Exception) { emptySet() }
    }

    @Suppress("DEPRECATION")
    private fun declaresVpnService(pm: PackageManager, pkg: String): Boolean {
        return try {
            pm.getPackageInfo(pkg, PackageManager.GET_SERVICES)
                .services
                ?.any {
                    it.permission == android.Manifest.permission.BIND_VPN_SERVICE
                } == true
        } catch (_: Exception) {
            false
        }
    }
}
