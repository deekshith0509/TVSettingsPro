package com.deekshith.tvsettingspro.util

import android.content.Context
import java.io.File

/**
 * Lightweight undo journal.
 *
 * Before any bulk mutation (debloat, batch disable, settings change), callers
 * snapshot the before-state as a JSON string and push it to the journal. The
 * journal persists to internal storage so the user can review or restore even
 * after the app restarts.
 *
 * Usage:
 *   UndoJournal.push(ctx, "debloat", beforeStateJson)
 *   // ... apply mutation ...
 *   val last = UndoJournal.last(ctx, "debloat")  // non-null if revert needed
 *   UndoJournal.pop(ctx, "debloat")              // discard after successful revert
 */
object UndoJournal {

    private fun journalFile(ctx: Context, tag: String): File =
        File(ctx.filesDir, "undo_${tag.replace(Regex("[^a-zA-Z0-9_]"), "_")}.json")

    /** Persist [stateJson] as the latest undo snapshot for [tag]. Overwrites any prior snapshot. */
    fun push(ctx: Context, tag: String, stateJson: String) {
        try { journalFile(ctx, tag).writeText(stateJson) }
        catch (_: Exception) {}
    }

    /** Return the last saved snapshot for [tag], or null if none. */
    fun last(ctx: Context, tag: String): String? {
        return try {
            val f = journalFile(ctx, tag)
            if (f.exists()) f.readText() else null
        } catch (_: Exception) { null }
    }

    /** Delete the saved snapshot for [tag]. Call after a successful revert or when no longer needed. */
    fun pop(ctx: Context, tag: String) {
        try { journalFile(ctx, tag).delete() } catch (_: Exception) {}
    }

    /** True if a snapshot exists for [tag]. */
    fun has(ctx: Context, tag: String): Boolean =
        try { journalFile(ctx, tag).exists() } catch (_: Exception) { false }
}
