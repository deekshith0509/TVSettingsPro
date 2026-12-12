package com.deekshith.tvsettingspro.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Exported BroadcastReceiver so ADB can start/stop the VPN without needing
 * BIND_VPN_SERVICE. The VPN service itself still declares that permission
 * (required by VpnService.Builder.establish()), but intra-app startService()
 * calls from this receiver bypass the external permission check.
 *
 * Usage:
 *   adb shell am broadcast -a com.deekshith.tvsettingspro.VPN_START \
 *       -n com.deekshith.tvsettingspro/.service.VpnControlReceiver
 *   adb shell am broadcast -a com.deekshith.tvsettingspro.VPN_STOP  \
 *       -n com.deekshith.tvsettingspro/.service.VpnControlReceiver
 */
class VpnControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.i("VpnControl", "Received: $action")
        val svcIntent = Intent(context, AdBlockVpnService::class.java)
        svcIntent.action = action
        if (android.os.Build.VERSION.SDK_INT >= 26) context.startForegroundService(svcIntent) else context.startService(svcIntent)
    }
}
