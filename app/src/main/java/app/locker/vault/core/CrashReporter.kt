package app.locker.vault.core

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes uncaught-exception metadata to a bounded app-private file and nowhere else.
 * Both display and export only use the redacted view, including for older reports.
 */
object CrashReporter {
    private const val MAX_BYTES = 200_000
    private const val TRIM_TO_BYTES = 100_000

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { append(appContext, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun file(context: Context): File = File(context.filesDir, "diagnostics/crash.log")

    @Synchronized
    fun read(context: Context): String = CrashLogRedactor.redact(readTail(file(context), MAX_BYTES))

    @Synchronized
    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }

    @Synchronized
    private fun append(context: Context, throwable: Throwable) {
        val target = file(context)
        target.parentFile?.mkdirs()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val existingLimit = if (target.length() > MAX_BYTES - 24_000) TRIM_TO_BYTES else MAX_BYTES
        val existing = CrashLogRedactor.redact(readTail(target, existingLimit))
        val report = CrashLogRedactor.render(throwable, stamp)
        target.writeText((existing + report).takeLast(MAX_BYTES))
    }

    private fun readTail(file: File, maxBytes: Int): String = runCatching {
        RandomAccessFile(file, "r").use { input ->
            val length = input.length()
            val count = length.coerceAtMost(maxBytes.toLong()).toInt()
            input.seek(length - count)
            val bytes = ByteArray(count)
            input.readFully(bytes)
            val raw = bytes.toString(Charsets.UTF_8)
            // If a prefix was dropped, do not parse the potentially partial first line.
            if (length > count) raw.substringAfter('\n', "") else raw
        }
    }.getOrDefault("")
}
