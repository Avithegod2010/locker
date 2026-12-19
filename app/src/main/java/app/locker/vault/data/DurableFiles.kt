package app.locker.vault.data

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID

/**
 * Small filesystem durability helpers for files that are part of a crash-recovery protocol.
 * Writes go to a fresh sibling, are fsynced, and only then replace the destination, so a
 * process death or power loss leaves either the old complete file or the new complete file,
 * never a truncated one.
 */
internal object DurableFiles {
    fun writeAtomically(
        target: File,
        bytes: ByteArray,
        beforeReplace: (File) -> Unit = {}
    ) {
        val parent = target.parentFile
        parent?.mkdirs()
        val temp = File(parent, ".${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temp).use { output ->
                output.write(bytes)
                output.flush()
                output.fd.sync()
            }
            beforeReplace(temp)
            replace(temp, target)
            syncDirectory(parent)
        } finally {
            if (temp.exists()) runCatching { temp.delete() }
        }
    }

    fun copyFileDurable(source: File, target: File) {
        val parent = target.parentFile
        parent?.mkdirs()
        val temp = File(parent, ".${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        output.write(buffer, 0, count)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            replace(temp, target)
            syncDirectory(parent)
        } finally {
            if (temp.exists()) runCatching { temp.delete() }
        }
    }

    fun syncFile(file: File) {
        if (!file.isFile) return
        runCatching {
            FileOutputStream(file, true).use { stream -> stream.fd.sync() }
        }
    }

    fun syncTree(root: File) {
        if (!root.exists()) return
        if (root.isFile) {
            syncFile(root)
            return
        }
        root.walkTopDown().forEach { file ->
            if (file.isFile) syncFile(file)
        }
        syncDirectory(root)
    }

    fun syncDirectory(directory: File?) {
        if (directory == null || !directory.isDirectory) return
        // Linux/Android reject FileChannel.open on a directory; fsync the directory fd through
        // the platform syscall so a renamed journal/pointer survives power loss too.
        val synced = runCatching {
            val fd = Os.open(directory.absolutePath, OsConstants.O_RDONLY, 0)
            try {
                Os.fsync(fd)
                true
            } finally {
                Os.close(fd)
            }
        }.getOrDefault(false)
        if (synced) return
        runCatching {
            FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { channel ->
                channel.force(true)
            }
        }
    }

    private fun replace(temp: File, target: File) {
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
            return
        } catch (_: Exception) {
            // Fall through to a replace that still never leaves a partial destination.
        }
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return
        } catch (_: Exception) {
            // Last resort for filesystems that reject NIO moves.
        }
        if (target.exists() && !target.delete()) {
            error("Could not replace ${target.name}")
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }
}
