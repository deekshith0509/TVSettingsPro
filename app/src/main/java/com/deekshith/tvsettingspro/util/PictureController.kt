package com.deekshith.tvsettingspro.util

import android.content.Context
import android.util.Log

/**
 * System-wide picture / colour control via the DroidLogic system_control service.
 *
 * This Amlogic TV runs a root `system_control` service (droidlogic.ISystemControlService)
 * that owns the video-enhancement hardware (the /sys/class/amvecm nodes). Those
 * nodes are root-only, but the service exposes `writeSysFs(path, value)` /
 * `readSysFs(path)` which our (non-root) app can call through the
 * `com.droidlogic.app.SystemControlManager` framework class.
 *
 * Because amvecm sits in the VIDEO pipeline, changes here affect ALL video
 * output - YouTube/SmartTube, the built-in player, HDMI - and persist until
 * changed, which is exactly system-wide saturation.
 *
 * Everything is done reflectively so the app still builds/runs on devices that
 * lack the DroidLogic framework; it degrades to "unsupported".
 */
object PictureController {

    private const val TAG = "PictureCtl"

    // amvecm sysfs nodes
    const val NODE_BRIGHTNESS = "/sys/class/amvecm/brightness"
    const val NODE_CONTRAST = "/sys/class/amvecm/contrast"
    const val NODE_SATURATION = "/sys/class/amvecm/saturation_hue"

    private var scm: Any? = null
    private var writeM: java.lang.reflect.Method? = null
    private var readM: java.lang.reflect.Method? = null
    private var triedInit = false

    /** Lazily obtain a SystemControlManager instance + its writeSysFs/readSysFs. */
    private fun ensure(ctx: Context): Boolean {
        if (triedInit) return scm != null
        triedInit = true
        try {
            val cls = Class.forName("com.droidlogic.app.SystemControlManager")
            // Try singleton getInstance() first, then (Context) constructor.
            scm = try {
                cls.getMethod("getInstance").invoke(null)
            } catch (_: Exception) {
                try { cls.getConstructor(Context::class.java).newInstance(ctx.applicationContext) }
                catch (_: Exception) { cls.getConstructor().newInstance() }
            }
            writeM = cls.methods.firstOrNull {
                it.name == "writeSysFs" && it.parameterTypes.size == 2
            }
            readM = cls.methods.firstOrNull {
                it.name == "readSysFs" && it.parameterTypes.size == 1
            }
            Log.i(TAG, "SystemControlManager ready=${scm != null} write=${writeM != null} read=${readM != null}")
        } catch (e: Throwable) {
            Log.w(TAG, "SystemControlManager unavailable: ${e.message}")
        }
        return scm != null && writeM != null
    }

    fun isSupported(ctx: Context): Boolean = ensure(ctx)

    /**
     * True only if the service actually lets us WRITE (not just reach it). On
     * builds that enforce the SYSTEM_CONTROL signature permission, the manager
     * loads but every write is denied, so we probe with a harmless read-back.
     */
    @Volatile private var writableChecked = false
    @Volatile private var writable = false
    fun isWritable(ctx: Context): Boolean {
        if (writableChecked) return writable
        writableChecked = true
        if (!ensure(ctx)) { writable = false; return false }
        // A successful readSysFs of a known node returns a non-null value on
        // builds that permit us; denied builds return null/empty.
        val v = readNode(ctx, NODE_SATURATION)
        writable = !v.isNullOrBlank()
        return writable
    }

    fun readNode(ctx: Context, path: String): String? {
        if (!ensure(ctx)) return null
        return try { readM?.invoke(scm, path) as? String } catch (_: Exception) { null }
    }

    fun writeNode(ctx: Context, path: String, value: String): Boolean {
        if (!ensure(ctx)) return false
        return try {
            val r = writeM?.invoke(scm, path, value)
            // writeSysFs returns boolean on most builds
            (r as? Boolean) ?: true
        } catch (e: Exception) {
            Log.w(TAG, "writeNode $path=$value failed: ${e.message}")
            false
        }
    }

    // ---- High-level picture setters (values 0..100 mapped to amvecm range) ----
    // amvecm brightness/contrast/saturation typically accept roughly -127..127
    // with 0 = neutral. We map a friendly 0..100 slider where 50 = neutral.

    private fun mapToAmvecm(percent: Int): Int {
        val p = percent.coerceIn(0, 100)
        return ((p - 50) * 255 / 100)  // -127..127
    }

    fun setSaturation(ctx: Context, percent: Int): Boolean =
        writeNode(ctx, NODE_SATURATION, mapToAmvecm(percent).toString())

    fun setBrightness(ctx: Context, percent: Int): Boolean =
        writeNode(ctx, NODE_BRIGHTNESS, mapToAmvecm(percent).toString())

    fun setContrast(ctx: Context, percent: Int): Boolean =
        writeNode(ctx, NODE_CONTRAST, mapToAmvecm(percent).toString())

    // ---- Persistence so values re-apply after reboot ----
    private const val PREF = "picture"

    fun savePref(ctx: Context, key: String, percent: Int) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(key, percent).apply()
    }

    fun getPref(ctx: Context, key: String, default: Int = 50): Int =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(key, default)

    /** Re-apply all saved picture values (call on boot / app start). */
    fun reapply(ctx: Context) {
        if (!ensure(ctx)) return
        setSaturation(ctx, getPref(ctx, "saturation"))
        setBrightness(ctx, getPref(ctx, "brightness"))
        setContrast(ctx, getPref(ctx, "contrast"))
    }
}
