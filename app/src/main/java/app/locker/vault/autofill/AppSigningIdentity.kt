package app.locker.vault.autofill

import android.content.pm.PackageManager
import app.locker.vault.core.Crypto

/** Reads the package's real signing certificate; an installed app cannot fake this. */
object AppSigningIdentity {
    fun fingerprint(packageName: String, manager: PackageManager): String? = try {
        val signatures = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                .signatures?.firstOrNull()?.toByteArray()
        }
        signatures?.let(Crypto::sha256Hex)
    } catch (_: Exception) {
        null
    }
}