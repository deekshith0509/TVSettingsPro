package com.deekshith.tvsettingspro.adb

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.deekshith.tvsettingspro.util.SettingsEngine
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference

/**
 * State machine that owns the ADB connection lifecycle.
 *
 * DISCONNECTED → DETECTING → ENABLING_ADB → WAITING_ADBD
 *             → KILLING_CONFLICT (port 5555 occupied by another app, e.g. DroidServe)
 *             → CONNECTING → AUTH_PENDING (user must approve dialog) → CONNECTED
 *             Any state → ERROR → DISCONNECTED (on retry)
 *
 * Singleton per process — hold via companion object in MainActivity.
 */
class AdbConnectionManager(ctx: Context) {

    enum class State {
        DISCONNECTED, DETECTING, ENABLING_ADB, WAITING_ADBD,
        KILLING_CONFLICT, CONNECTING, AUTH_PENDING, CONNECTED, ERROR
    }

    interface Listener {
        fun onStateChanged(state: State, detail: String)
    }

    private val appCtx = ctx.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val _state  = AtomicReference(State.DISCONNECTED)
    private var conn: AdbConnection? = null
    private var listener: Listener? = null

    var state: State get() = _state.get(); private set(v) { _state.set(v) }
    var shell: AdbShell? = null; private set
    var lastError: String = ""; private set
    @Volatile private var machineRunning = false
    // Generation counter: each connect() call gets a unique ID; stale workers self-cancel
    private val generation = java.util.concurrent.atomic.AtomicInteger(0)

    // Known apps that may listen on port 5555 and block adbd
    private val KNOWN_PORT_BLOCKERS = listOf(
        "com.unownedstudios.droidserve",
        "com.droidserve.server",
        "com.ttxapps.wifiadb",
        "com.yifanlu.adbwireless",
        "com.adbwireless",
        "com.htc.android.adb.enabler",
        "com.jcraft.android.adb",
        "com.jcraft.jsch.android",
        "com.jakev.dataleak",
        "siir.es.adbwireless"
    )

    fun setListener(l: Listener?) { listener = l }

    fun connect(approvalTimeoutMs: Long = 60_000) {
        if (machineRunning) return
        machineRunning = true
        val gen = generation.incrementAndGet()
        Thread({ runMachine(approvalTimeoutMs, gen) }, "adb-mgr-$gen").also { it.isDaemon = true; it.start() }
    }

    fun disconnect() {
        machineRunning = false
        conn?.close(); conn = null; shell = null
        setState(State.DISCONNECTED, "Disconnected")
    }

    fun retry(approvalTimeoutMs: Long = 60_000) {
        disconnect()
        connect(approvalTimeoutMs)
    }

    // Bug 1 fix: destroy the Process to prevent zombie accumulation during polling loops
    fun isAdbdRunning(): Boolean = runCatching {
        val p = Runtime.getRuntime().exec("getprop init.svc.adbd")
        val result = p.inputStream.bufferedReader().readLine()?.trim() == "running"
        p.waitFor(); p.destroy()
        result
    }.getOrDefault(false)

    // Returns true if something (anything) is accepting TCP connections on port 5555
    private fun isPortListening(): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", 5555), 2_000)
            true
        }
    }.getOrDefault(false)

    // Returns the list of installed known port-blocking apps (not necessarily running)
    private fun detectConflictingApps(): List<String> {
        val pm = appCtx.packageManager
        return KNOWN_PORT_BLOCKERS.filter { pkg ->
            try { pm.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }
        }
    }

    // Cycle adb_enabled 0→1 so adbd restarts and reclaims port 5555.
    // Bug 3 fix: always writes =1 in a finally block so ADB is never left disabled.
    private fun restartAdbd(): Boolean {
        runCatching { SettingsEngine.put(appCtx, SettingsEngine.Table.GLOBAL, "adb_enabled", "0") }
        Thread.sleep(1_200)
        // Always re-enable, even if something above failed
        runCatching { SettingsEngine.put(appCtx, SettingsEngine.Table.GLOBAL, "adb_enabled", "1") }
        val deadline = System.currentTimeMillis() + 8_000
        while (!isAdbdRunning() && System.currentTimeMillis() < deadline) Thread.sleep(500)
        return isAdbdRunning()
    }

    // Bug 2 fix: quick ADB-protocol probe — returns true only if adbd (not some other service) answers
    private fun isPortSpeakingAdb(): Boolean = runCatching {
        val s = Socket()
        s.connect(InetSocketAddress("127.0.0.1", 5555), 2_000)
        s.soTimeout = 3_000
        val inp2 = java.io.DataInputStream(s.getInputStream())
        val out2 = s.getOutputStream()
        AdbProtocol.writeMessage(out2, AdbProtocol.makeCnxn())
        val msg = AdbProtocol.readMessage(inp2)
        s.close()
        msg.command == AdbProtocol.CMD_AUTH
    }.getOrDefault(false)

    private fun runMachine(approvalTimeoutMs: Long, myGen: Int = 0) {
        // Stale workers (from before a retry/disconnect) self-cancel via generation check
        fun isCurrent() = myGen == 0 || generation.get() == myGen
        if (!isCurrent()) return   // superseded by a newer connect() call

        // ── 1. DETECTING ───────────────────────────────────────────────────────
        setState(State.DETECTING, "Checking ADB daemon status…")

        if (!isAdbdRunning()) {
            if (SettingsEngine.canWriteSecure(appCtx)) {
                setState(State.ENABLING_ADB, "Enabling ADB over Wi-Fi via settings grant…")
                SettingsEngine.put(appCtx, SettingsEngine.Table.GLOBAL, "adb_enabled", "1")

                setState(State.WAITING_ADBD, "Waiting for adbd to start (up to 10s)…")
                val deadline = System.currentTimeMillis() + 10_000
                while (!isAdbdRunning() && System.currentTimeMillis() < deadline) Thread.sleep(500)

                if (!isAdbdRunning()) {
                    fail("ADB daemon did not start. Enable Developer Options → ADB Debugging on the TV first.")
                    return
                }
            } else {
                fail("ADB daemon not running. Enable Developer Options → ADB Debugging, then retry.")
                return
            }
        }

        // ── 2. PORT CONFLICT DETECTION ─────────────────────────────────────────
        // adbd is "running" per init, but another app may have grabbed port 5555 first.
        // Give adbd up to 2s to bind before probing.
        if (!isPortListening()) Thread.sleep(2_000)

        if (!isPortListening()) {
            // adbd shows as running but nothing is accepting connections — transient race; retry once
            Thread.sleep(2_000)
            if (!isPortListening()) {
                fail("adbd is running but port 5555 is not reachable. " +
                     "Toggle 'ADB Debugging' off/on in Developer Options and retry.")
                return
            }
        }

        // Bug 2 fix: only enter conflict flow when port is occupied AND it's NOT adbd responding
        val conflicts = if (!isPortSpeakingAdb()) detectConflictingApps() else emptyList()
        if (conflicts.isNotEmpty()) {
            val names = conflicts.joinToString { it.substringAfterLast('.') }
            setState(State.KILLING_CONFLICT,
                "Port 5555 may be blocked by: $names\n\n" +
                "Attempting to stop conflicting app(s) and restart ADB daemon…"
            )

            // Best-effort force-stop (succeeds on rooted devices or if FORCE_STOP_PACKAGES granted)
            for (pkg in conflicts) runCatching { Runtime.getRuntime().exec("am force-stop $pkg").waitFor() }
            Thread.sleep(1_500)

            // If we own WRITE_SECURE_SETTINGS, force a clean adbd restart
            if (SettingsEngine.canWriteSecure(appCtx)) {
                val restarted = restartAdbd()
                if (!restarted) {
                    fail("Port 5555 is occupied by $names.\n\n" +
                         "Please close ${conflicts.first()} and tap Retry.")
                    return
                }
            } else {
                // Without the settings grant we can't restart adbd — advise user
                setState(State.KILLING_CONFLICT,
                    "If $names is running, please close it, then tap Retry.\n\n" +
                    "(Enable ADB once to get WRITE_SECURE_SETTINGS for automatic conflict resolution.)"
                )
                Thread.sleep(3_000) // give user time to read before proceeding
            }
        }

        // ── 3. CONNECTING ──────────────────────────────────────────────────────
        setState(State.CONNECTING, "Connecting to adbd at 127.0.0.1:5555…")
        val c = AdbConnection("127.0.0.1", 5555)
        conn = c

        try {
            setState(State.AUTH_PENDING,
                "RSA key sent.\n\nLook for the \"Allow ADB debugging?\" dialog on your TV screen " +
                "and press OK/Select on your remote.\n\nThis is a one-time approval — subsequent " +
                "launches will connect silently."
            )
            val ok = c.connect(appCtx.filesDir, approvalTimeoutMs)
            if (!ok) { fail("Authentication failed or timed out."); c.close(); return }
        } catch (e: Exception) {
            val msg = e.message ?: "Unknown error"
            // Enrich the error when it looks like a port-ownership mismatch
            val enriched = if (msg.contains("non-ADB", ignoreCase = true) ||
                               msg.contains("magic", ignoreCase = true) ||
                               msg.contains("protocol", ignoreCase = true)) {
                "Port 5555 responded but is NOT adbd — another app is intercepting the connection.\n\n" +
                "Close DroidServe or any ADB proxy app, then tap Retry.\n\nDetail: $msg"
            } else {
                "Connection error: $msg"
            }
            fail(enriched)
            c.close()
            return
        }

        // ── 4. CONNECTED ───────────────────────────────────────────────────────
        val sh = AdbShell(c)
        shell = sh
        val id = try { sh.whoami() } catch (_: Exception) { "uid=2000(shell)" }
        setState(State.CONNECTED, "Connected — $id")
    }

    private fun setState(s: State, detail: String) {
        state = s
        if (s == State.ERROR || s == State.CONNECTED || s == State.DISCONNECTED) machineRunning = false
        if (s == State.ERROR) lastError = detail
        handler.post { listener?.onStateChanged(s, detail) }
    }

    private fun fail(msg: String) {
        conn?.close(); conn = null; shell = null
        setState(State.ERROR, msg)
    }
}
