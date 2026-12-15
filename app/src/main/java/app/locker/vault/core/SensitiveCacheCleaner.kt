package app.locker.vault.core

import java.io.File

/**
 * Removes plaintext working files that external tooling needs as real files (camera captures,
 * EXIF sanitising, PDF tools, media trim/export, scans and photo editing). These are never
 * vault storage: the vault holds only authenticated ciphertext.
 *
 * This is deliberately a deny-list of known Locker prefixes in the app-private cache directory,
 * not a blanket "delete everything": unsaved voice memos (`memo_*.m4a`) are recoverable by
 * [VoiceRecordingController] and updater APKs are not vault content.
 *
 * Pure enough to unit test against a temporary directory. Callers must hold no live reference
 * to a working file when invoking it.
 */
object SensitiveCacheCleaner {
    val WORKING_DIRS = listOf("share", "sanitize", "camera", "restore", "edited")
    val WORKING_PREFIXES = listOf(
        "img_", "capture_", "scan_raw_", "scan_", "pdf-tool-",
        "redacted-", "shrink_", "trim_", "audio_", "edit_"
    )

    /** Returns the number of files/directories removed. */
    fun clean(cacheDir: File): Int {
        if (!cacheDir.isDirectory) return 0
        var removed = 0
        WORKING_DIRS.forEach { name ->
            val dir = File(cacheDir, name)
            if (dir.exists() && dir.deleteRecursively()) removed++
            dir.mkdirs()
        }
        cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && WORKING_PREFIXES.any { prefix -> file.name.startsWith(prefix) } && file.delete()) {
                removed++
            }
        }
        return removed
    }
}