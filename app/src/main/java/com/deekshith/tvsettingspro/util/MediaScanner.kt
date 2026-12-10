package com.deekshith.tvsettingspro.util

import android.os.Environment
import java.io.File

/**
 * USB / external media discovery for this TV.
 *
 * Amlogic 5.1.1 mounts a USB drive at /storage/udisk (FUSE). Different firmware
 * also use /mnt/usb, /storage/usbotg, etc. We probe all known roots dynamically
 * plus anything under /storage and /mnt that looks like removable media, so the
 * browser adapts to whatever is actually plugged in.
 */
object MediaScanner {

    val VIDEO_EXT = setOf("mp4","mkv","avi","mov","webm","m4v","3gp","flv","ts","mpg","mpeg","wmv","vob")
    val AUDIO_EXT = setOf("mp3","flac","wav","aac","ogg","m4a","wma","opus")
    val IMAGE_EXT = setOf("jpg","jpeg","png","gif","bmp","webp")

    enum class Kind { VIDEO, AUDIO, IMAGE, DIR, OTHER }

    sealed class ScanState {
        data class OK(val entries: List<Entry>) : ScanState()
        object Empty : ScanState()
        object Unreadable : ScanState()
        object Denied : ScanState()
    }

    data class Entry(val file: File, val kind: Kind) {
        val name: String get() = file.name
        val isDir: Boolean get() = kind == Kind.DIR
    }

    private val candidateRoots = listOf(
        "/storage/udisk", "/mnt/usb", "/storage/usbotg", "/storage/usb",
        "/mnt/media_rw", "/mnt/usb_storage", "/storage/sdcard1"
    )

    /** All currently accessible storage roots (external first, then internal). */
    fun roots(): List<File> {
        // Map of canonical path -> representative File, so symlinks (sdcard0/1 ->
        // emulated/legacy) collapse to a single entry and don't masquerade as USB.
        val seen = LinkedHashMap<String, File>()

        fun consider(f: File?) {
            if (f == null || !f.isDirectory) return
            val c = canon(f) ?: return
            if (isInternalPath(c)) return            // skip internal + its aliases
            if (f.listFiles()?.isNotEmpty() != true) return
            if (!seen.containsKey(c)) seen[c] = f    // API22-safe (no putIfAbsent)
        }

        candidateRoots.forEach { consider(File(it)) }
        File("/storage").listFiles()?.forEach { f ->
            if (f.name !in listOf("emulated", "self")) consider(f)
        }
        File("/mnt").listFiles()?.forEach { f ->
            val n = f.name.lowercase()
            if (n.contains("usb") || n.contains("udisk") || n.contains("sd")) consider(f)
        }

        val result = mutableListOf<File>()
        result += seen.values                        // removable volumes first
        Environment.getExternalStorageDirectory()?.let { if (it.isDirectory) result += it }
        return result
    }

    /** True if we resolved at least one removable (non-internal) volume. */
    fun hasUsb(): Boolean = roots().any { isRemovable(it) }

    /** A root is removable if its real path is not internal emulated storage. */
    fun isRemovable(f: File): Boolean = !isInternalPath(canon(f) ?: f.absolutePath)

    /** Internal shared storage always resolves through an "emulated" path. */
    private fun isInternalPath(path: String): Boolean =
        path.contains("emulated") || path.contains("/mnt/shell")

    private fun canon(f: File?): String? =
        try { f?.canonicalPath } catch (_: Exception) { f?.absolutePath }

    fun kindOf(file: File): Kind {
        if (file.isDirectory) return Kind.DIR
        val ext = file.extension.lowercase()
        return when (ext) {
            in VIDEO_EXT -> Kind.VIDEO
            in AUDIO_EXT -> Kind.AUDIO
            in IMAGE_EXT -> Kind.IMAGE
            else -> Kind.OTHER
        }
    }

    /** List a directory: folders first, then media files, hiding junk. */
    fun list(dir: File): List<Entry> {
        val files = dir.listFiles() ?: return emptyList()
        return buildEntries(files)
    }

    /** List a directory and return a typed [ScanState] distinguishing empty / unreadable / denied. */
    fun scan(dir: File): ScanState {
        if (!dir.exists()) return ScanState.Unreadable
        val files = try {
            dir.listFiles()
        } catch (_: SecurityException) {
            return ScanState.Denied
        } ?: return ScanState.Unreadable
        val entries = buildEntries(files)
        return if (entries.isEmpty()) ScanState.Empty else ScanState.OK(entries)
    }

    private fun buildEntries(files: Array<File>): List<Entry> {
        val dirs = files.filter { it.isDirectory && !it.isHidden }
            .sortedBy { it.name.lowercase() }
            .map { Entry(it, Kind.DIR) }
        val media = files.filter { !it.isDirectory && !it.isHidden }
            .map { Entry(it, kindOf(it)) }
            .filter { it.kind != Kind.OTHER }
            .sortedBy { it.name.lowercase() }
        return dirs + media
    }
}
