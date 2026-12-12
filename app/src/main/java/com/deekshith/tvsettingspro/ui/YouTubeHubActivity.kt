package com.deekshith.tvsettingspro.ui

import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.widget.Toast
import com.deekshith.tvsettingspro.service.AdBlockVpnService
import com.deekshith.tvsettingspro.util.TlsCompat
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * YouTube hub. The lightweight, low-end-friendly strategy:
 *
 *  - Primary ad protection is the always-on DNS ad-blocker VPN (near-zero CPU),
 *    which strips trackers and most ads app-wide.
 *  - For an actually ad-free + SponsorBlock YouTube experience on this weak box,
 *    we hand off to SmartTube (a native Android-TV YouTube client, no root),
 *    rather than running a heavy in-app WebView player.
 *
 * This activity detects SmartTube, launches it, or installs the correct-ABI APK
 * using the system package installer.
 */
class YouTubeHubActivity : BaseSettingsActivity() {

    private val handler = Handler()

    // Known SmartTube / SmartYouTubeTV package names across versions.
    private val smartTubePkgs = listOf(
        "org.smarttube.stable",              // SmartTube stable (current)
        "org.smarttube.beta",
        "com.teamsmart.videomanager.tv",     // SmartTube (older)
        "com.liskovsoft.smartyoutubetv",     // SmartYouTubeTV (legacy)
        "org.smartteam.smarttube.tv"
    )

    override fun screenTitle() = "YouTube (ad-free)"

    override fun onBuildContent() {
        buildList()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        // Once SmartTube is installed, the downloaded APK is dead weight on this
        // small-storage TV, so remove it.
        if (installedSmartTube() != null) cleanupApks()
        buildList()
    }

    /** Delete any SmartTube APKs we downloaded to our files/cache dir. */
    private fun cleanupApks() {
        try {
            val dirs = listOfNotNull(getExternalFilesDir(null), cacheDir)
            var freed = 0L
            for (dir in dirs) {
                dir.listFiles()?.forEach { f ->
                    if (f.name.startsWith("SmartTube_") && f.name.endsWith(".apk")) {
                        freed += f.length(); f.delete()
                    }
                }
            }
            if (freed > 0) android.util.Log.i("YTHub", "Cleaned up ${freed / 1048576}MB of APKs")
        } catch (_: Exception) {}
    }

    /**
     * Find an installed SmartTube-family client. Checks the known package names
     * first, then falls back to scanning for any package whose name contains a
     * SmartTube marker, so new package names are picked up automatically.
     */
    private fun installedSmartTube(): String? {
        smartTubePkgs.firstOrNull { isInstalled(it) }?.let { return it }
        return try {
            packageManager.getInstalledApplications(0)
                .map { it.packageName }
                .firstOrNull { p ->
                    val l = p.lowercase()
                    (l.contains("smarttube") || l.contains("smartyoutube")) &&
                        l != packageName.lowercase()
                }
        } catch (_: Exception) { null }
    }

    private fun isInstalled(pkg: String): Boolean =
        try { packageManager.getApplicationInfo(pkg, 0); true } catch (_: Exception) { false }

    private fun buildList() {
        val items = mutableListOf<SettingsItem>()
        val vpnOn = AdBlockVpnService.isRunning.get()
        val stub = installedSmartTube()

        items += SettingsItem.Header("Ad protection (network)")
        items += SettingsItem.Row("DNS Ad Blocker", if (vpnOn) "ON" else "OFF", "vpn")
        items += SettingsItem.Row(
            "Note",
            "Blocks trackers + most ads app-wide. YouTube in-stream ads need SmartTube.",
            null
        )

        items += SettingsItem.Header("Ad-free YouTube client")
        if (stub != null) {
            items += SettingsItem.Row("Open SmartTube", "installed", "open_stube")
            items += SettingsItem.Row("Sign in to YouTube account", "one-tap", "signin_stube")
            items += SettingsItem.Row("SmartTube settings", stub, "stube_settings")
            items += SettingsItem.Row("Reinstall / update SmartTube", "", "install_stube")
        } else {
            items += SettingsItem.Row("Install SmartTube", "not installed", "install_stube")
            items += SettingsItem.Row("Why SmartTube?", "built-in ad block + SponsorBlock, no root", null)
        }

        items += SettingsItem.Header("Other")
        if (isInstalled("com.google.android.youtube.tv")) {
            items += SettingsItem.Row("Open stock YouTube", "has ads", "open_stock")
        }

        adapter.update(items)
        setToolbarInfo(if (stub != null) "SmartTube ✓" else "SmartTube ✗")
    }

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (item.tag) {
            "vpn" -> startActivity(Intent(this, AdBlockerActivity::class.java))
            "open_stube" -> launchPkg(installedSmartTube())
            "signin_stube" -> openSmartTubeSignIn()
            "open_stock" -> launchPkg("com.google.android.youtube.tv")
            "stube_settings" -> installedSmartTube()?.let {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", it, null)))
            }
            "install_stube" -> installSmartTube()
        }
    }

    private fun launchPkg(pkg: String?) {
        if (pkg == null) return
        val intent = packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) startActivity(intent)
        else Toast.makeText(this, "Cannot launch $pkg", Toast.LENGTH_SHORT).show()
    }

    /**
     * One-tap sign-in helper. Google accounts cannot be silently copied between
     * apps on Android TV (each app authorizes via its own OAuth/device-code
     * flow), so the fastest real path is to open SmartTube and jump straight to
     * its sign-in screen. We launch SmartTube and show the short steps.
     */
    private fun openSmartTubeSignIn() {
        val pkg = installedSmartTube() ?: return
        launchPkg(pkg)
        handler.postDelayed({
            if (isFinishing) return@postDelayed
            android.app.AlertDialog.Builder(this)
                .setTitle("Sign in to YouTube")
                .setMessage(
                    "SmartTube is opening.\n\n" +
                    "In SmartTube: go to the left menu → Accounts → Add account. " +
                    "It shows a code + youtube.com/activate link. Enter that code on " +
                    "your phone/PC while signed in to your Google account.\n\n" +
                    "This links your real YouTube (subscriptions, history) with zero ads."
                )
                .setPositiveButton("Got it", null)
                .show()
        }, 1200)
    }

    /**
     * Download the correct-ABI SmartTube APK and hand it to the system installer.
     * On API < 24 (this TV is API 22) a file:// URI is accepted directly.
     */
    private fun installSmartTube() {
        val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "armeabi-v7a"
        val variant = when {
            abi.contains("arm64") -> "arm64-v8a"
            abi.contains("armeabi") || abi.contains("arm") -> "armeabi-v7a"
            abi.contains("x86_64") -> "x86_64"
            abi.contains("x86") -> "x86"
            else -> "universal"
        }
        Toast.makeText(this, "Fetching SmartTube ($variant)…", Toast.LENGTH_SHORT).show()
        setToolbarInfo("Downloading…")
        android.util.Log.i("YTHub", "installSmartTube: variant=$variant")
        Thread {
            val apk = try { downloadSmartTube(variant) } catch (e: Exception) {
                android.util.Log.e("YTHub", "download failed", e)
                handler.post { fail("Download failed: ${e.message}") }; return@Thread
            }
            android.util.Log.i("YTHub", "downloaded to ${apk?.absolutePath} exists=${apk?.exists()} size=${apk?.length()}")
            handler.post {
                if (apk == null || !apk.exists() || apk.length() == 0L) {
                    fail("Download failed or file is empty"); return@post
                }
                try {
                    val uri = if (android.os.Build.VERSION.SDK_INT >= 24) {
                        androidx.core.content.FileProvider.getUriForFile(
                            this, "$packageName.provider", apk
                        )
                    } else {
                        @Suppress("DEPRECATION") Uri.fromFile(apk)
                    }
                    val intent = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                    setToolbarInfo("Installer opened")
                } catch (e: Exception) {
                    fail("Cannot open installer: ${e.message}")
                }
            }
        }.also { it.isDaemon = true }.start()
    }

    private fun fail(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        setToolbarInfo("Failed")
    }

    /**
     * Resolve the latest SmartTube release asset for [variant] from GitHub and
     * download it. Falls back to a stable direct URL if the API is unreachable.
     */
    private fun downloadSmartTube(variant: String): File? {
        val assetUrl = resolveLatestApkUrl(variant)
            ?: throw IllegalStateException(
                "No compatible APK was found in the trusted release"
            )
        val dir = getExternalFilesDir(null) ?: cacheDir
        val out = File(dir, "SmartTube_$variant.apk")
        downloadTo(assetUrl, out)
        return out
    }

    private fun resolveLatestApkUrl(variant: String): String? {
        return try {
            val conn = openConn(URL("https://api.github.com/repos/yuliskov/SmartTube/releases/latest")).apply {
                connectTimeout = 8000; readTimeout = 8000
                setRequestProperty("User-Agent", "TVSettingsPro")
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val regex = Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+_${Regex.escape(variant)}\\.apk)\"")
            regex.find(body)?.groupValues?.getOrNull(1)
        } catch (_: Exception) { null }
    }

    private fun downloadTo(urlStr: String, out: File) {
        var url = URL(urlStr)
        var redirects = 0
        while (redirects < 5) {
            val conn = openConn(url).apply {
                connectTimeout = 10000; readTimeout = 20000; instanceFollowRedirects = false
                setRequestProperty("User-Agent", "TVSettingsPro")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location") ?: break
                conn.disconnect()
                url = URL(loc); redirects++; continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("HTTP $code from $url")
            }
            var written = 0L
            val maxBytes = 150L * 1024 * 1024 // 150 MB hard limit
            conn.inputStream.use { input ->
                FileOutputStream(out).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    var n: Int
                    while (input.read(buf).also { n = it } != -1) {
                        written += n
                        if (written > maxBytes) throw IllegalStateException("Download exceeded size limit")
                        fos.write(buf, 0, n)
                    }
                }
            }
            conn.disconnect()
            return
        }
        throw IllegalStateException("too many redirects")
    }

    /** Open a connection, installing the merged TLS trust manager for https. */
    private fun openConn(url: URL): HttpURLConnection {
        val conn = url.openConnection() as HttpURLConnection
        if (conn is HttpsURLConnection) {
            TlsCompat.socketFactory(this)?.let { (sf, _) -> conn.sslSocketFactory = sf }
        }
        return conn
    }
}
