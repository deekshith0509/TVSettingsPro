package com.deekshith.tvsettingspro.util

import android.content.Context
import android.provider.Settings

/**
 * Read/write engine for Android's three settings tables.
 *
 * - System  : needs WRITE_SETTINGS (user-grantable dialog).
 * - Secure  : needs WRITE_SECURE_SETTINGS (granted once via
 *             `adb shell pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS`).
 * - Global  : also gated by WRITE_SECURE_SETTINGS on API 22.
 *
 * On this SELinux-disabled Android 5.1.1 the one-time grant persists, giving the
 * app full settings control from the remote with no root.
 */
object SettingsEngine {

    enum class Table { SYSTEM, SECURE, GLOBAL }

    fun get(ctx: Context, table: Table, key: String): String? {
        val cr = ctx.contentResolver
        return try {
            when (table) {
                Table.SYSTEM -> Settings.System.getString(cr, key)
                Table.SECURE -> Settings.Secure.getString(cr, key)
                Table.GLOBAL -> Settings.Global.getString(cr, key)
            }
        } catch (_: Exception) { null }
    }

    fun put(ctx: Context, table: Table, key: String, value: String): Boolean {
        val cr = ctx.contentResolver
        return try {
            when (table) {
                Table.SYSTEM -> Settings.System.putString(cr, key, value)
                Table.SECURE -> Settings.Secure.putString(cr, key, value)
                Table.GLOBAL -> Settings.Global.putString(cr, key, value)
            }
        } catch (_: Exception) { false }
    }

    fun putInt(ctx: Context, table: Table, key: String, value: Int): Boolean =
        put(ctx, table, key, value.toString())

    /** True if we can actually write the Secure/Global tables (grant present). */
    fun canWriteSecure(ctx: Context): Boolean {
        return try {
            ctx.packageManager.checkPermission(
                android.Manifest.permission.WRITE_SECURE_SETTINGS,
                ctx.packageName
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) { false }
    }

    /** True if we hold WRITE_SETTINGS (System table). */
    fun canWriteSystem(ctx: Context): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= 23) {
            Settings.System.canWrite(ctx)
        } else {
            ctx.packageManager.checkPermission(
                android.Manifest.permission.WRITE_SETTINGS, ctx.packageName
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }
}
