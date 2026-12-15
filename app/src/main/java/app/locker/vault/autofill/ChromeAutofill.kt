package app.locker.vault.autofill

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

/**
 * Chrome 135+ delegates web autofill to Android's selected AutofillService only when Chrome's own
 * "Autofill services" setting is switched to "Autofill using another service". Without that,
 * Chrome keeps using Google Password Manager and never asks Locker for datasets. Chrome exposes
 * that preference through a read-only ContentProvider so Locker can detect it and deep-link to
 * the exact Chrome settings page.
 */
enum class ChromeAutofillState {
    USES_ANDROID_AUTOFILL,
    USES_GOOGLE_MANAGER,
    NOT_ANSWERED,
    NOT_INSTALLED
}

data class ChromeChannelStatus(
    val packageName: String,
    val label: String,
    val state: ChromeAutofillState
)

object ChromeAutofill {
    private const val PROVIDER_NAME = ".AutofillThirdPartyModeContentProvider"
    private const val THIRD_PARTY_PATH = "autofill_third_party_mode"
    const val THIRD_PARTY_STATE_COLUMN = "autofill_third_party_state"

    val channels: List<Pair<String, String>> = listOf(
        "com.android.chrome" to "Chrome",
        "com.chrome.beta" to "Chrome Beta",
        "com.chrome.dev" to "Chrome Dev",
        "com.chrome.canary" to "Chrome Canary",
        "com.google.android.apps.chrome" to "Chrome",
        "org.chromium.chrome" to "Chromium"
    )

    fun contentUri(packageName: String): Uri =
        Uri.parse("content://$packageName$PROVIDER_NAME/$THIRD_PARTY_PATH")

    fun query(context: Context, packageName: String): ChromeAutofillState {
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
        }.isSuccess
        if (!installed) return ChromeAutofillState.NOT_INSTALLED
        return runCatching {
            context.contentResolver.query(
                contentUri(packageName),
                arrayOf(THIRD_PARTY_STATE_COLUMN),
                null,
                null,
                null
            )?.use { cursor ->
                val column = cursor.getColumnIndex(THIRD_PARTY_STATE_COLUMN)
                if (column < 0 || !cursor.moveToFirst() || cursor.isNull(column)) {
                    ChromeAutofillState.NOT_ANSWERED
                } else {
                    when (cursor.getInt(column)) {
                        1 -> ChromeAutofillState.USES_ANDROID_AUTOFILL
                        0 -> ChromeAutofillState.USES_GOOGLE_MANAGER
                        else -> ChromeAutofillState.NOT_ANSWERED
                    }
                }
            } ?: ChromeAutofillState.NOT_ANSWERED
        }.getOrDefault(ChromeAutofillState.NOT_ANSWERED)
    }

    fun statuses(context: Context): List<ChromeChannelStatus> =
        channels.mapNotNull { (packageName, label) ->
            val state = query(context, packageName)
            if (state == ChromeAutofillState.NOT_INSTALLED) null
            else ChromeChannelStatus(packageName, label, state)
        }

    /** Opens the Chrome channel's own Autofill services settings page. */
    fun openSettings(context: Context, packageName: String? = null): Boolean {
        val intent = Intent(Intent.ACTION_APPLICATION_PREFERENCES).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_APP_BROWSER)
            addCategory(Intent.CATEGORY_PREFERENCE)
        }
        val target = packageName ?: statuses(context).firstOrNull()?.packageName
            ?: return false
        intent.setPackage(target)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse { false }
    }
}
