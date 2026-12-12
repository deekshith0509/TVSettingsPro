package com.deekshith.tvsettingspro.util

import android.content.Context
import android.net.Uri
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

    sealed class SettingResult {
        data class Value(val value: String) : SettingResult()
        object NotSet : SettingResult()
        data class Error(val cause: Throwable) : SettingResult()
    }

    private fun uri(table: Table): Uri = when (table) {
        Table.SYSTEM -> Settings.System.CONTENT_URI
        Table.SECURE -> Settings.Secure.CONTENT_URI
        Table.GLOBAL -> Settings.Global.CONTENT_URI
    }

    /**
     * Enumerate every key/value in a table via ContentResolver. This works on
     * API 22 where `settings list` is unavailable, and returns the complete
     * table (63 global / 42 secure / 47 system keys on this device), not a
     * curated subset.
     */
    fun all(ctx: Context, table: Table): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        try {
            ctx.contentResolver.query(uri(table), arrayOf("name", "value"), null, null, null)?.use { c ->
                val ni = c.getColumnIndex("name")
                val vi = c.getColumnIndex("value")
                if (ni >= 0) {
                    while (c.moveToNext()) {
                        val name = c.getString(ni) ?: continue
                        val value = if (vi >= 0) c.getString(vi) ?: "" else ""
                        out += name to value
                    }
                }
            }
        } catch (_: Exception) {}
        return out.sortedBy { it.first.lowercase() }
    }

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

    fun getResult(ctx: Context, table: Table, key: String): SettingResult {
        val cr = ctx.contentResolver
        return try {
            val raw = when (table) {
                Table.SYSTEM -> Settings.System.getString(cr, key)
                Table.SECURE -> Settings.Secure.getString(cr, key)
                Table.GLOBAL -> Settings.Global.getString(cr, key)
            }
            if (raw == null) SettingResult.NotSet else SettingResult.Value(raw)
        } catch (e: Exception) {
            SettingResult.Error(e)
        }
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

    /** Delete a key (write null). Needed to distinguish "absent" from "empty string" in restore. */
    fun delete(ctx: Context, table: Table, key: String): Boolean {
        val cr = ctx.contentResolver
        return try {
            when (table) {
                Table.SYSTEM -> Settings.System.putString(cr, key, null)
                Table.SECURE -> Settings.Secure.putString(cr, key, null)
                Table.GLOBAL -> Settings.Global.putString(cr, key, null)
            }
        } catch (_: Exception) { false }
    }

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
