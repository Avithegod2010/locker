package app.locker.vault.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object UpdateInstaller {
    private const val MAX_APK_BYTES = 300L * 1024 * 1024

    /** Downloads the signed APK into app-private cache and verifies its SHA-256. */
    suspend fun download(
        context: Context,
        asset: RemoteAsset,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!UpdateClient.isNetworkAvailable(context)) error("No network connection")
            if (asset.sizeBytes > MAX_APK_BYTES) error("Update is larger than the safety limit")
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val target = File(dir, asset.name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            val connection = (URL(asset.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "Locker-Update")
            }
            try {
                val code = connection.responseCode
                if (code != 200) error("Download failed with HTTP $code")
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: asset.sizeBytes
                var written = 0L
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count <= 0) break
                            written += count
                            if (written > MAX_APK_BYTES) error("Update exceeded the safety limit")
                            output.write(buffer, 0, count)
                            if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                if (asset.sizeBytes > 0 && written != asset.sizeBytes) {
                    target.delete()
                    error("Download was incomplete")
                }
                val digest = sha256(target)
                val expected = asset.sha256
                if (expected != null && !MessageDigest.isEqual(
                        digest.toByteArray(), expected.toByteArray()
                    )
                ) {
                    target.delete()
                    error("APK checksum did not match the release metadata")
                }
                onProgress(1f)
                target
            } finally {
                connection.disconnect()
            }
        }
    }

    fun sha256(file: File): String = FileInputStream(file).use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(128 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count <= 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Opens the system package installer for a downloaded APK. */
    fun install(context: Context, file: File): Result<Unit> = runCatching {
        if (!file.exists()) error("Download the update first")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            error("Allow Locker to install unknown apps, then try again")
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
