package com.deekshith.tvsettingspro.util

import android.content.Context

/**
 * Reliable animation-scale control for old Android TV.
 *
 * Writing settings alone is not enough: WindowManagerService caches the scales
 * and only re-reads them when told. This helper:
 *   1. Writes all three scales to BOTH the Global and System tables (older
 *      Amlogic firmware reads from System; AOSP reads Global).
 *   2. Force-applies them at runtime by calling
 *      IWindowManager.setAnimationScales() via reflection, which takes effect
 *      immediately without a reboot (needs SET_ANIMATION_SCALE, grantable by
 *      the same one-time ADB pm grant flow).
 */
object AnimationController {

    private val KEYS = listOf(
        "window_animation_scale",
        "transition_animation_scale",
        "animator_duration_scale"
    )

    /** Current window animation scale as a float (from Global, fallback System). */
    fun current(ctx: Context): Float {
        val g = SettingsEngine.get(ctx, SettingsEngine.Table.GLOBAL, KEYS[0])
        val s = g ?: SettingsEngine.get(ctx, SettingsEngine.Table.SYSTEM, KEYS[0])
        return s?.toFloatOrNull() ?: 1f
    }

    /**
     * Set all three animation scales to [scale] and apply immediately.
     * @return true if at least the settings write succeeded.
     */
    fun setAll(ctx: Context, scale: Float): Boolean {
        if (!scale.isFinite() || scale < 0f) {
            android.util.Log.w("AnimCtl", "setAll: invalid scale $scale — rejected")
            return false
        }
        var allGlobalWrote = true
        // 1. Persist to both tables so it survives reboot regardless of which the OEM reads.
        for (k in KEYS) {
            if (!SettingsEngine.put(ctx, SettingsEngine.Table.GLOBAL, k, scale.toString())) allGlobalWrote = false
            SettingsEngine.put(ctx, SettingsEngine.Table.SYSTEM, k, scale.toString())
        }
        // 2. Force runtime apply via WindowManager service (no reboot needed).
        val applied = forceApply(scale)
        if (!applied) android.util.Log.w("AnimCtl", "setAll: forceApply failed for scale=$scale")
        return allGlobalWrote
    }

    /**
     * Call IWindowManager.setAnimationScales(float[]) through reflection so the
     * running WindowManager picks the new scales up instantly.
     */
    private fun forceApply(scale: Float): Boolean {
        return try {
            @Suppress("PrivateApi")
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, "window") as? android.os.IBinder ?: return false

            val stubClass = Class.forName("android.view.IWindowManager\$Stub")
            val asInterface = stubClass.getMethod("asInterface", android.os.IBinder::class.java)
            val wm = asInterface.invoke(null, binder)

            val scales = floatArrayOf(scale, scale, scale)
            try {
                val m = wm.javaClass.getMethod("setAnimationScales", FloatArray::class.java)
                m.invoke(wm, scales)
                android.util.Log.i("AnimCtl", "setAnimationScales($scale) applied")
                true
            } catch (_: NoSuchMethodException) {
                val m = wm.javaClass.getMethod("setAnimationScale", Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                for (i in 0..2) m.invoke(wm, i, scale)
                android.util.Log.i("AnimCtl", "setAnimationScale x3 ($scale) applied")
                true
            }
        } catch (e: Exception) {
            android.util.Log.w("AnimCtl", "forceApply failed: ${e.message}")
            false
        }
    }
}
