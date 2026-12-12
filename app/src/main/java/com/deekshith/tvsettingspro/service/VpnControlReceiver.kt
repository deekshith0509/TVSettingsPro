package com.deekshith.tvsettingspro.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

class VpnControlReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AdBlockVpnService.ACTION_START -> {
                val serviceIntent = Intent(context, AdBlockVpnService::class.java)
                    .setAction(AdBlockVpnService.ACTION_START)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                } catch (e: RuntimeException) {
                    Log.e("VpnControl", "VPN start was rejected", e)
                }
            }

            AdBlockVpnService.ACTION_STOP -> {
                context.getSharedPreferences("tvsettings", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(AdBlockVpnService.PREF_ENABLED, false)
                    .apply()
                context.stopService(Intent(context, AdBlockVpnService::class.java))
            }

            else -> Log.w("VpnControl", "Ignoring unsupported action: ${intent.action}")
        }
    }
}
