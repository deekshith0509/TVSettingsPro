package com.deekshith.tvsettingspro.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Auto-starts the VPN ad blocker on device boot if it was enabled before reboot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("tvsettings", Context.MODE_PRIVATE)
        val wasEnabled = prefs.getBoolean(AdBlockVpnService.PREF_ENABLED, false)
        if (wasEnabled) {
            Log.i("BootReceiver", "Auto-starting VPN ad blocker after boot")
            val svcIntent = Intent(context, AdBlockVpnService::class.java)
            svcIntent.action = AdBlockVpnService.ACTION_START
            if (android.os.Build.VERSION.SDK_INT >= 26) context.startForegroundService(svcIntent) else context.startService(svcIntent)
        }
    }
}
