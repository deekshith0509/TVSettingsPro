package com.deekshith.tvsettingspro.adb

import android.content.Context

/**
 * Process-lifetime singleton for the ADB manager.
 * Activities reference it via AdbApp.mgr(context) instead of holding their own instance.
 */
object AdbApp {
    @Volatile private var _mgr: AdbConnectionManager? = null

    fun mgr(ctx: Context): AdbConnectionManager {
        return _mgr ?: synchronized(this) {
            _mgr ?: AdbConnectionManager(ctx.applicationContext).also { _mgr = it }
        }
    }

    fun isConnected(): Boolean = _mgr?.state == AdbConnectionManager.State.CONNECTED
}
