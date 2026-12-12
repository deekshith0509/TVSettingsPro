package com.deekshith.tvsettingspro.ui

import android.content.Intent
import android.widget.Toast
import com.deekshith.tvsettingspro.util.MediaScanner
import java.io.File

/**
 * USB / storage media browser.
 *
 * Detects mounted volumes dynamically (USB pendrive at /storage/udisk etc. plus
 * internal storage) and lets you browse folders and open video/audio/photo
 * files. Video goes to the built-in VideoPlayerActivity (hardware decoded,
 * lightweight) so pendrive playback works even though this TV ships without a
 * usable video player.
 */
class MediaBrowserActivity : BaseSettingsActivity() {

    private var currentDir: File? = null

    override fun screenTitle() = "USB Media"

    override fun onBuildContent() {
        currentDir = null
        if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 1)
        buildRoots()
        setupRowClick()
    }

    override fun onResume() {
        super.onResume()
        if (currentDir == null) buildRoots() else browse(currentDir!!)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        buildRoots()
    }

    private fun buildRoots() {
        currentDir = null
        val items = mutableListOf<SettingsItem>()
        val roots = MediaScanner.roots()

        items += SettingsItem.Header("Storage volumes")
        if (roots.isEmpty()) {
            items += SettingsItem.Row("No storage found", "", null)
        } else {
            roots.forEach { r ->
                val isUsb = MediaScanner.isRemovable(r)
                val label = when {
                    r.absolutePath == "/storage/udisk" -> "USB drive"
                    isUsb -> "USB: ${r.name}"
                    else -> "Internal storage"
                }
                items += SettingsItem.Row(label, r.absolutePath, DirTag(r))
            }
        }
        if (!MediaScanner.hasUsb()) {
            items += SettingsItem.Header("Tip")
            items += SettingsItem.Row("Insert a USB drive", "it appears here automatically", null)
        }

        adapter.update(items)
        setToolbarInfo("${roots.size} volume(s)")
    }

    private fun browse(dir: File) {
        currentDir = dir
        val items = mutableListOf<SettingsItem>()

        items += SettingsItem.Header(dir.absolutePath)
        // Up / back navigation
        items += SettingsItem.Row("⬆ Up", "", "up")

        val entries = when (val state = MediaScanner.scan(dir)) {
            is MediaScanner.ScanState.OK -> state.entries
            MediaScanner.ScanState.Empty -> emptyList()
            MediaScanner.ScanState.Denied -> {
                items += SettingsItem.Row(
                    "Storage permission denied",
                    "Grant access and try again"
                )
                adapter.update(items)
                setToolbarInfo("Access denied")
                return
            }
            MediaScanner.ScanState.Unreadable -> {
                items += SettingsItem.Row(
                    "Storage unavailable",
                    "The drive may have been removed"
                )
                adapter.update(items)
                setToolbarInfo("Unavailable")
                return
            }
        }
        if (entries.isEmpty()) {
            items += SettingsItem.Row("(no media here)", "", null)
        } else {
            val dirs = entries.filter { it.isDir }
            val media = entries.filter { !it.isDir }
            if (dirs.isNotEmpty()) {
                items += SettingsItem.Header("Folders (${dirs.size})")
                dirs.forEach { items += SettingsItem.Row("📁 ${it.name}", "", DirTag(it.file)) }
            }
            if (media.isNotEmpty()) {
                items += SettingsItem.Header("Media (${media.size})")
                media.forEach { e ->
                    val icon = when (e.kind) {
                        MediaScanner.Kind.VIDEO -> "▶"
                        MediaScanner.Kind.AUDIO -> "♪"
                        MediaScanner.Kind.IMAGE -> "▣"
                        else -> "•"
                    }
                    items += SettingsItem.Row("$icon ${e.name}", sizeStr(e.file.length()), FileTag(e))
                }
            }
        }

        adapter.update(items)
        setToolbarInfo(dir.name)
        listView.post { listView.setSelection(0) }
    }

    private data class DirTag(val dir: File)
    private data class FileTag(val entry: MediaScanner.Entry)

    override fun onRowSelected(item: SettingsItem.Row, position: Int) {
        when (val tag = item.tag) {
            is DirTag -> browse(tag.dir)
            is FileTag -> openMedia(tag.entry)
            "up" -> {
                val parent = currentDir?.parentFile
                val roots = MediaScanner.roots().map { it.absolutePath }
                if (currentDir?.absolutePath in roots || parent == null) buildRoots()
                else browse(parent)
            }
        }
    }

    private fun openMedia(entry: MediaScanner.Entry) {
        when (entry.kind) {
            MediaScanner.Kind.VIDEO ->
                startActivity(Intent(this, VideoPlayerActivity::class.java)
                    .putExtra(VideoPlayerActivity.EXTRA_PATH, entry.file.absolutePath))
            MediaScanner.Kind.AUDIO ->
                startActivity(Intent(this, VideoPlayerActivity::class.java)
                    .putExtra(VideoPlayerActivity.EXTRA_PATH, entry.file.absolutePath)
                    .putExtra(VideoPlayerActivity.EXTRA_AUDIO, true))
            MediaScanner.Kind.IMAGE -> openWithSystem(entry.file, "image/*")
            else -> Toast.makeText(this, "Unsupported file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openWithSystem(file: File, mime: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
            intent.setDataAndType(if (android.os.Build.VERSION.SDK_INT >= 24) androidx.core.content.FileProvider.getUriForFile(this, "$packageName.provider", file) else android.net.Uri.fromFile(file), mime)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "No app to open this: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sizeStr(bytes: Long): String = when {
        bytes >= 1_073_741_824 -> "%.1f GB".format(bytes / 1_073_741_824.0)
        bytes >= 1_048_576 -> "%.0f MB".format(bytes / 1_048_576.0)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
