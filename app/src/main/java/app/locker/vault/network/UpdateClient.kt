package app.locker.vault.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.locker.vault.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class RemoteAsset(
    val name: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String?
)

data class RemoteRelease(
    val tag: String,
    val versionName: String,
    val notes: String,
    val htmlUrl: String,
    val apk: RemoteAsset?
)

/**
 * Minimal GitHub Releases client. It only runs when the user has enabled network access in the
 * app, never sends vault data, and only reads the public release metadata.
 */
object UpdateClient {
    private const val API = "https://api.github.com/repos/Avithegod2010/locker/releases/latest"
    private const val MAX_NOTES = 20_000

    fun isNetworkAvailable(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isNewer(remote: String, current: String): Boolean {
        fun parts(value: String): List<Int> =
            value.trim().removePrefix("v").split('.', '-').mapNotNull { it.toIntOrNull() }
        val a = parts(remote)
        val b = parts(current)
        if (a.isEmpty() || b.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left > right
        }
        return false
    }

    suspend fun latestRelease(context: Context): Result<RemoteRelease> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isNetworkAvailable(context)) error("No network connection")
            val connection = (URL(API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Locker/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = connection.responseCode
                if (code != 200) error("Update server returned HTTP $code")
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parseRelease(body)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun parseRelease(body: String): RemoteRelease {
        val json = JSONObject(body)
        val tag = json.optString("tag_name")
        val notes = json.optString("body").take(MAX_NOTES)
        val apk = json.optJSONArray("assets")?.let { assets ->
            (0 until assets.length())
                .map { assets.getJSONObject(it) }
                .firstOrNull { asset ->
                    val name = asset.optString("name")
                    name.endsWith(".apk", ignoreCase = true) && name.startsWith("Locker-")
                }
                ?.let { asset ->
                    val digest = asset.optString("digest")
                        .removePrefix("sha256:")
                        .takeIf { it.length == 64 }
                        ?: sha256FromNotes(notes)
                    RemoteAsset(
                        name = asset.optString("name"),
                        url = asset.optString("browser_download_url"),
                        sizeBytes = asset.optLong("size", -1L),
                        sha256 = digest?.lowercase()
                    )
                }
        }
        return RemoteRelease(
            tag = tag,
            versionName = tag.removePrefix("v"),
            notes = notes,
            htmlUrl = json.optString("html_url"),
            apk = apk
        )
    }

    private fun sha256FromNotes(notes: String): String? {
        val match = Regex("APK SHA-256[:\\s]+`?([0-9a-fA-F]{64})").find(notes) ?: return null
        return match.groupValues[1]
    }
}
