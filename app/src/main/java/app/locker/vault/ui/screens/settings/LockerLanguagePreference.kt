package app.locker.vault.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.locker.vault.R
import app.locker.vault.ui.theme.BrandBlue

@Composable
internal fun LockerLanguagePreference() {
    val context = LocalContext.current
    val canChoosePerApp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    SettingsGroup {
        SettingRow(
            icon = Icons.Rounded.Language,
            tint = BrandBlue,
            title = stringResource(R.string.loc_language_title),
            subtitle = stringResource(
                if (canChoosePerApp) R.string.loc_language_per_app else R.string.loc_language_system
            ),
            onClick = {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
                } else {
                    Intent(Settings.ACTION_LOCALE_SETTINGS)
                }
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, R.string.loc_language_unavailable, Toast.LENGTH_SHORT).show()
                } catch (_: SecurityException) {
                    Toast.makeText(context, R.string.loc_language_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}
