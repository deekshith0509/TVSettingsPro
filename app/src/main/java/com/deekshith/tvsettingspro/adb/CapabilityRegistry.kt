package com.deekshith.tvsettingspro.adb

import android.content.Context
import android.content.pm.PackageManager

/**
 * Per-manufacturer bloatware profiles + post-connection capability setup.
 *
 * Safety rules:
 *  - Every list entry has been verified as reversible via `pm enable --user 0 <pkg>`.
 *  - DO_NOT_DISABLE lists are populated from real-device reports (XDA, cleanyourtv, dumbtv).
 *    Disabling anything in those lists risks black screen / bootloop.
 *  - PROTECTED packages in FireOS refuse `pm disable-user` entirely; they are listed for
 *    reference only — the app routes them through AppOps starving instead.
 */
object CapabilityRegistry {

    data class Capabilities(
        val uid: String          = "",
        val deviceModel: String  = "",
        val androidVersion: String = "",
        val writeSecure: Boolean = false,
        val setAnimScale: Boolean = false,
        val dumpPermission: Boolean = false,
        val readLogs: Boolean    = false,
        val deviceProfile: DeviceProfile? = null
    )

    // ── Permissions granted on every ADB-connected device ─────────────────────
    private val GRANT_LIST = listOf(
        "android.permission.WRITE_SECURE_SETTINGS",
        "android.permission.SET_ANIMATION_SCALE",
        "android.permission.DUMP",
        "android.permission.READ_LOGS",
        "android.permission.CHANGE_CONFIGURATION",
        "android.permission.CHANGE_COMPONENT_ENABLED_STATE",
        "android.permission.PACKAGE_USAGE_STATS",
        "android.permission.REBOOT"
    )

    // ═══════════════════════════════════════════════════════════════════════════
    //  AMAZON FIRE TV — Fire OS 6/7/8 (Android 7/9/11)
    // ═══════════════════════════════════════════════════════════════════════════

    data class BloatEntry(val pkg: String, val label: String, val safe: Boolean = true)

    val FIRETV_ADS_AND_PROMO = listOf(
        BloatEntry("com.amazon.hybridadidservice",        "Ad ID generation"),
        BloatEntry("com.amazon.privacypassservice",       "Ad token service"),
        BloatEntry("com.amazon.shoptv.client",            "Shopping on TV"),
        BloatEntry("com.amazon.shoptv.firetv.client",     "Amazon Live Shopping carousel"),
        BloatEntry("com.amazon.sneakpeek",                "Autoplay promos"),
        BloatEntry("com.amazon.media.recommendations",    "Sponsored rows"),
        BloatEntry("com.amazon.systemnotices",            "Amazon promo pop-ups"),
        BloatEntry("com.amazon.tv.website_launcher",      "Promo web overlay"),
        BloatEntry("com.amazon.minitv.android.app",       "Mini-TV ad unit"),
        BloatEntry("com.amazon.tv.spotlight",             "Home screen ad carousel"),
        BloatEntry("com.amazon.avod.thirdpartyclient",    "Prime Video third-party plugin")
    )

    val FIRETV_ACR_AND_TRACKING = listOf(
        BloatEntry("com.amazon.tv.acr",                   "ACR — screen/HDMI fingerprinting"),
        BloatEntry("com.amazon.hedwig",                   "Watch-time upload"),
        BloatEntry("com.amazon.ceviche",                  "Analytics pipeline → Amazon servers"),
        BloatEntry("com.amazon.spiderpork",               "Commercial profiling"),
        BloatEntry("com.amazon.advertising.tracking",     "Ad tracking service"),
        BloatEntry("com.amazon.tv.trueidentity",          "TrueIdentity fingerprinting"),
        BloatEntry("com.amazon.wifilocker",               "Wi-Fi password upload to Amazon cloud")
    )

    val FIRETV_TELEMETRY = listOf(
        BloatEntry("com.amazon.tv.fw.metrics",            "Firmware metrics"),
        BloatEntry("com.amazon.wirelessmetrics.service",  "Wireless metrics"),
        BloatEntry("com.amazon.perfc",                    "Performance counter"),
        BloatEntry("com.amazon.perfcollection",           "Performance collection"),
        BloatEntry("com.amazon.dp.logger",                "Data pipeline logger"),
        BloatEntry("com.amazon.logan",                    "Log aggregator"),
        BloatEntry("com.amazon.neo.minerva.logcat",       "Logcat uploader"),
        BloatEntry("com.amazon.connectivitydiag",         "Connectivity diagnostics"),
        BloatEntry("com.amazon.tigris",                   "Telemetry sink"),
        BloatEntry("com.amazon.d3",                       "Device data daemon"),
        BloatEntry("com.amazon.dpcclient",                "Data pipeline client"),
        BloatEntry("com.amazon.cpl",                      "Customer profile logger"),
        BloatEntry("com.amazon.prism.android.service",    "Prism analytics"),
        BloatEntry("com.amazon.kso.blackbird",            "KSO telemetry"),
        BloatEntry("com.amazon.client.metrics",           "Client metrics"),
        BloatEntry("com.amazon.client.metrics.api",       "Client metrics API")
    )

    val FIRETV_ALEXA_BACKGROUND = listOf(
        BloatEntry("com.amazon.alexa.datastore.app",              "Alexa data store"),
        BloatEntry("com.amazon.alexa.externalmediaplayer.fireos", "Alexa media player"),
        BloatEntry("com.amazon.alexadirectivebrokerservice",      "Alexa directive broker"),
        BloatEntry("com.amazon.alexamediaplayer.runtime.ftv",     "Alexa runtime"),
        BloatEntry("com.amazon.audiohome",                        "Alexa audio home"),
        BloatEntry("com.amazon.alta.h2clientservice",             "Alexa H2 client"),
        BloatEntry("com.amazon.cardinal",                         "Alexa cardinal service"),
        BloatEntry("com.amazon.tv.alexaalerts",                   "Alexa alerts"),
        BloatEntry("com.amazon.tv.alexanotifications",            "Alexa notifications"),
        BloatEntry("com.amazon.wha.mediabrowserservice",          "Wake-word media browser"),
        BloatEntry("com.amazon.whad",                             "Wake-word hotword daemon")
    )

    val FIRETV_CLOUD_SYNC = listOf(
        BloatEntry("com.amazon.whisperplay.contracts",            "WhisperPlay contracts"),
        BloatEntry("com.amazon.whisperplay.service.install",      "WhisperPlay install"),
        BloatEntry("com.amazon.ods.kindleconnect",                "Kindle connect"),
        BloatEntry("com.amazon.net.smartconnect",                 "Smart Connect"),
        BloatEntry("com.amazon.ssm",                              "Amazon SSM agent"),
        BloatEntry("com.amazon.ale",                              "Amazon Link Exchange"),
        BloatEntry("com.amazon.katoch",                           "Remote config sync"),
        BloatEntry("com.amazon.device_remote_config_sync_service","Device remote config")
    )

    val FIRETV_OTA_NAG = listOf(
        BloatEntry("com.amazon.tv.forcedotaupdater.v2",           "Forced OTA nag"),
        BloatEntry("com.amazon.tv.easyupgrade",                   "Easy upgrade"),
        BloatEntry("com.amazon.tv.ffsprovisioneeclient",          "FFS provision client")
    )

    val FIRETV_DEMOS_AND_STUBS = listOf(
        BloatEntry("com.amazon.gamehub",                          "Amazon game hub"),
        BloatEntry("com.amazon.tmm.tutorial",                     "Tutorial app"),
        BloatEntry("com.amazon.tv.releasenotes",                  "Release notes"),
        BloatEntry("com.amazon.tv.democontent.provider",          "Demo content"),
        BloatEntry("com.amazon.tv.consents",                      "Consent overlays", safe = false),
        BloatEntry("com.amazon.tv.legal.notices",                 "Legal notices"),
        BloatEntry("com.amazon.ftv.screensaver",                  "Fire TV screensaver"),
        BloatEntry("com.amazon.recess",                           "Recess app"),
        BloatEntry("com.amazon.tahoe",                            "Tahoe service"),
        BloatEntry("com.amazon.stillwatching.activity",           "\"Still watching?\" prompt"),
        BloatEntry("com.amazon.tv.livetv",                        "Live TV stub", safe = false),
        BloatEntry("com.amazon.tv.ooberesource",                  "OOBE resources", safe = false),
        BloatEntry("com.amazon.dummy.alarmclock",                 "Dummy alarm clock"),
        BloatEntry("com.amazon.dummy.calendar",                   "Dummy calendar"),
        BloatEntry("com.amazon.dummy.contacts",                   "Dummy contacts"),
        BloatEntry("com.amazon.dummy.gallery",                    "Dummy gallery"),
        BloatEntry("com.android.traceur",                         "System tracer"),
        BloatEntry("com.android.nfc",                             "NFC (not on Fire TV)"),
        BloatEntry("com.audible.application.kneel",               "Audible preload"),
        BloatEntry("tv.twitch.android.viewer",                    "Twitch preload"),
        BloatEntry("com.amazon.imp",                              "Amazon shopping push",   safe = false), // confirms black screen if disabled with other packages
        BloatEntry("com.amazon.venezia",                          "Amazon Appstore", safe = false),
        BloatEntry("com.amazon.mShop.android.shopping",           "Amazon Mobile Shopping")
    )

    // These packages CANNOT be disabled (pm disable-user is refused) — listed for appops starving only
    val FIRETV_PROTECTED = setOf(
        "com.amazon.device.metrics",
        "com.amazon.device.crashmanager",
        "com.amazon.device.rdmapplication",
        "com.amazon.ftvads.deeplinking",
        "com.amazon.tv.csapp",
        "com.amazon.device.software.ota",
        "com.amazon.device.software.ota.override",
        "com.amazon.diode"
    )

    // All FireTV safe packages in one flat list (safe=true only)
    val FIRETV_ALL_SAFE: List<BloatEntry> get() =
        (FIRETV_ADS_AND_PROMO + FIRETV_ACR_AND_TRACKING + FIRETV_TELEMETRY +
         FIRETV_ALEXA_BACKGROUND + FIRETV_CLOUD_SYNC + FIRETV_OTA_NAG + FIRETV_DEMOS_AND_STUBS)
        .filter { it.safe }

    // ═══════════════════════════════════════════════════════════════════════════
    //  XIAOMI / MIUI FOR TV — verified on Mi TV 4A/4X/4S, MiTV-AFMU0 (HyperOS)
    // ═══════════════════════════════════════════════════════════════════════════

    val XIAOMI_ANALYTICS = listOf(
        BloatEntry("com.miui.tv.analytics",               "Xiaomi telemetry + ad tracking"),
        BloatEntry("com.xiaomi.statistic",                "Xiaomi statistics"),
        BloatEntry("com.google.android.feedback",         "Google feedback sender")
    )

    val XIAOMI_PATCHWALL = listOf(
        // WARNING: disable BOTH + set custom launcher first or Home button dies
        BloatEntry("com.mitv.tvhome.atv",                 "PatchWall launcher (hijacks Home)"),
        BloatEntry("com.mitv.tvhome.michannel",           "Mi Channel content/ad rows"),
        BloatEntry("com.mitv.tvhome.mitvplus",            "Mi+ recommendation/ad rows"),
        BloatEntry("com.xm.webcontent",                   "Web content ads"),
        BloatEntry("com.mitv.dream",                      "Xiaomi screensaver with ads")
    )

    val XIAOMI_BACKGROUND_SERVICES = listOf(
        BloatEntry("com.xiaomi.tv.analytics",             "Xiaomi TV analytics"),
        BloatEntry("com.xiaomi.mitv.tvmanager",           "TV Manager / cleaner"),
        BloatEntry("com.xiaomi.amazon.alexa",             "Alexa bridge"),
        BloatEntry("android.autoinstalls.config.xiaomi.amelie", "Auto-install config"),
        BloatEntry("com.xiaomi.mitv.updateservice",       "OTA update service (disable = no auto-updates)"),
        BloatEntry("com.xiaomi.mitv.smartshare",          "Mi Smart Share (keep if using Mi Cast)"),
        BloatEntry("com.mitv.milinkservice",              "Mi Cast (Chromecast still works independently)")
    )

    val XIAOMI_PRELOADED_JUNK = listOf(
        BloatEntry("com.xiaomi.mimusic2",                 "Xiaomi Music"),
        BloatEntry("com.mitv.gallery",                    "Mi Gallery"),
        BloatEntry("com.xiaomi.mitv.mediaexplorer",       "Mi Media Explorer"),
        BloatEntry("com.mitv.videoplayer",                "Mi Video Player"),
        BloatEntry("com.mitv.tvlock",                     "Parental lock (re-enable if needed)"),
        BloatEntry("com.xiaomo.tv.milegal",               "Xiaomi legal/privacy consent"),
        BloatEntry("com.duokan.factorytest",              "Factory test (also intercepts HOME)"),
        BloatEntry("fusion.android.tv.demo",              "Demo app"),
        BloatEntry("com.mediatek.androidbox",             "MediaTek demo"),
        BloatEntry("com.mstar.android.tv.disclaimercustomization", "Regional disclaimer")
    )

    val XIAOMI_GOOGLE_WEIGHT = listOf(
        BloatEntry("com.google.android.play.games",        "Play Games (useless on TV)"),
        BloatEntry("com.google.android.backdrop",          "Ambient screensaver"),
        BloatEntry("com.google.android.videos",            "Google Play Movies"),
        BloatEntry("com.google.android.marvin.talkback",   "TalkBack accessibility"),
        BloatEntry("com.google.android.tv.bugreportsender","Google bug reporter"),
        BloatEntry("com.google.android.tvrecommendations", "Google TV ad rows"),
        BloatEntry("com.google.android.leanbacklauncher.recommendations", "Launcher ad rows")
    )

    // NEVER disable — brick/bootloop risk confirmed on real hardware
    val XIAOMI_DO_NOT_DISABLE = setOf(
        "com.mediatek.hotkey.dispatcher",          // remote hot keys
        "com.mediatek.tvinput",                    // HDMI / AV inputs
        "com.mediatek.tv.service",                 // core TV service
        "com.mitv.livetv.ci_mediatek",             // CI card slot
        "com.google.android.apps.mediashell",      // Chromecast
        "com.google.android.tv.remote.service",    // phone remote
        "com.google.android.gms",                  // Play Services
        "com.google.android.gsf",                  // Google Services Framework
        "android.autoinstalls.config",             // base config
        "com.android.vending",                     // Play Store
        "com.android.bluetooth",                   // BT remote
        "com.mi.bluetooth",                        // Xiaomi BT
        "mitv.service",                            // Xiaomi base layer
        "com.xiaomi.android.tvsetup.partnercustomizer", // BT pairing
        "com.android.location.fused",              // bootloop if disabled
        "com.android.tv.settings",                 // Settings app
        "com.google.android.tvlauncher",           // Google launcher — disable ONLY after setting home activity
        "com.xiaomi.floatingframe"                 // holds TV_INPUT_HARDWARE on some builds
    )

    val XIAOMI_ALL_SAFE: List<BloatEntry> get() =
        (XIAOMI_ANALYTICS + XIAOMI_BACKGROUND_SERVICES + XIAOMI_PRELOADED_JUNK + XIAOMI_GOOGLE_WEIGHT)
        .filter { it.pkg !in XIAOMI_DO_NOT_DISABLE }

    // Known custom launchers for TV
    data class LauncherOption(val name: String, val pkg: String, val activity: String, val notes: String = "")

    val TV_LAUNCHERS = listOf(
        LauncherOption("Projectivy",  "com.spocky.projengmenu",  "com.spocky.projengmenu.ProjectivyTvActivity", "Most popular, full customization"),
        LauncherOption("FLauncher",   "me.efesser.flauncher",    "me.efesser.flauncher.MainActivity",           "Open source, F-Droid"),
        LauncherOption("Wolf Launcher","com.wolf.launcher",      "com.wolf.launcher.MainActivity",              "Clean minimal design"),
        LauncherOption("dumbtv home", "tv.dumbtv.home",          "tv.dumbtv.home.Home",                         "144KB, no internet permission")
    )

    // ═══════════════════════════════════════════════════════════════════════════
    //  POST-CONNECTION SETUP
    // ═══════════════════════════════════════════════════════════════════════════

    /**
     * Post-connection setup: grants declared permissions, probes identity.
     *
     * @param applyOptionalTweaks when true, also silences the ADB notification
     *   and enables stay-awake-while-charging. These are convenience defaults
     *   shown to the user in AdbSetupWizardActivity before being applied.
     */
    fun setup(shell: AdbShell, ctx: Context, applyOptionalTweaks: Boolean = false): Capabilities {
        val pkg = ctx.packageName

        // Grant all declared permissions
        for (perm in GRANT_LIST) runCatching { shell.grantPermission(pkg, perm) }

        // Optional convenience tweaks — only applied with explicit user consent
        if (applyOptionalTweaks) {
            runCatching { shell.setGlobal("adb_notification", "0") }
            runCatching { shell.setGlobal("stay_on_while_plugged_in", "7") }
        }

        // Probe device identity
        val profile = runCatching { DeviceProfile.detect(shell) }.getOrNull()
        val uid     = runCatching { shell.whoami() }.getOrDefault("uid=2000(shell)")
        val model   = profile?.model ?: runCatching { shell.getprop("ro.product.model") }.getOrDefault("Unknown")
        val ver     = profile?.androidVersion?.toString() ?: runCatching { shell.getprop("ro.build.version.release") }.getOrDefault("?")

        fun hasGrant(perm: String) =
            ctx.packageManager.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED

        return Capabilities(
            uid            = uid,
            deviceModel    = model,
            androidVersion = ver,
            writeSecure    = hasGrant("android.permission.WRITE_SECURE_SETTINGS"),
            setAnimScale   = hasGrant("android.permission.SET_ANIMATION_SCALE"),
            dumpPermission = hasGrant("android.permission.DUMP"),
            readLogs       = hasGrant("android.permission.READ_LOGS"),
            deviceProfile  = profile
        )
    }

    fun provision(shell: AdbShell, pkg: String) {
        val cmds = GRANT_LIST.map { "pm grant $pkg $it" } +
            listOf("READ_EXTERNAL_STORAGE", "ACCESS_FINE_LOCATION").map { "pm grant $pkg android.permission.$it" } +
            listOf("WRITE_SETTINGS", "ACTIVATE_VPN").map { "appops set $pkg $it allow" }
        for (cmd in cmds) {
            val result = runCatching { shell.exec(cmd, 10_000) }.getOrElse { "Error: ${it.message}" }
            android.util.Log.d("CapReg", "provision: $cmd → ${result.take(80)}")
        }
    }

    fun disablePackages(shell: AdbShell, pkgs: List<String>): Map<String, String> =
        pkgs.associateWith { pkg -> runCatching { shell.disablePackage(pkg) }.getOrElse { "Error: ${it.message}" } }

    /**
     * Device-profile-aware variant. Silently skips packages that don't belong to the
     * detected device brand — prevents FireTV packages being sent to a Xiaomi device
     * and vice versa, which would waste time and produce misleading "not found" errors.
     */
    fun disablePackages(shell: AdbShell, pkgs: List<String>, profile: DeviceProfile): Map<String, String> {
        val filtered = pkgs.filter { isRelevantForDevice(it, profile) }
        return disablePackages(shell, filtered)
    }

    private val fireTvPkgSet: Set<String> by lazy {
        (FIRETV_ADS_AND_PROMO + FIRETV_ACR_AND_TRACKING + FIRETV_TELEMETRY +
         FIRETV_ALEXA_BACKGROUND + FIRETV_CLOUD_SYNC + FIRETV_OTA_NAG + FIRETV_DEMOS_AND_STUBS)
        .map { it.pkg }.toSet()
    }

    private val xiaomiPkgSet: Set<String> by lazy {
        (XIAOMI_ANALYTICS + XIAOMI_PATCHWALL + XIAOMI_BACKGROUND_SERVICES +
         XIAOMI_PRELOADED_JUNK + XIAOMI_GOOGLE_WEIGHT)
        .map { it.pkg }.toSet()
    }

    private fun isRelevantForDevice(pkg: String, profile: DeviceProfile): Boolean {
        if (pkg in fireTvPkgSet && !profile.isFireTv) return false
        if (pkg in xiaomiPkgSet && !profile.isXiaomi) return false
        return true
    }

    fun restorePackages(shell: AdbShell, pkgs: List<String>): Map<String, String> =
        pkgs.associateWith { pkg -> runCatching { shell.enablePackage(pkg) }.getOrElse { "Error: ${it.message}" } }

    // ── Convenience flat lists for UI (kept for compat with existing FireTvUnlockActivity) ──
    @Deprecated("Use typed category lists", ReplaceWith("FIRETV_ALL_SAFE"))
    val FIRETV_BLOATWARE: List<Pair<String, String>> get() =
        FIRETV_ALL_SAFE.map { it.pkg to it.label }
}
