package app.locker.vault.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet

private const val TELEGRAM = "https://t.me/avithegod_github"
private const val REPO = "https://github.com/Avithegod2010/locker"
private const val ISSUES = "$REPO/issues/new/choose"
private const val PROFILE = "https://github.com/Avithegod2010"

private fun openLink(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * Community and support surface. Links are opened in the user's browser or Telegram; Locker
 * itself makes no network request; the optional updater is the only network feature.
 */
@Composable
fun CommunitySupportScreen(
    onBack: () -> Unit,
    /** Non-null in the post-update flow, where the button returns to the vault instead. */
    onDone: (() -> Unit)? = null
) {
    val context = LocalContext.current
    SecureWindow()
    SettingsScaffold(title = "Community & Support", onBack = onBack) {
        Spacer(Modifier.height(18.dp))
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Icon(
                    Icons.Rounded.Group,
                    contentDescription = null,
                    tint = BrandViolet
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Let's build Locker together.",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Share your ideas, report problems and help improve Locker for everyone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))
                PrimaryButton(
                    text = "Join our Telegram community",
                    onClick = { openLink(context, TELEGRAM) }
                )
            }
        }

        SettingsSectionTitle("Feedback & development")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.BugReport,
                tint = MaterialTheme.colorScheme.error,
                title = "Report a bug",
                subtitle = "Create an issue on GitHub",
                onClick = { openLink(context, ISSUES) }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Lightbulb,
                tint = BrandMint,
                title = "Suggest a feature",
                subtitle = "Tell us what you'd like to see",
                onClick = {
                    openLink(
                        context,
                        "$ISSUES?title=Feature%20request&body=Describe%20the%20idea%20and%20why%20it%20helps."
                    )
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Email,
                tint = BrandBlue,
                title = "Contact developer",
                subtitle = "Send feedback through Telegram",
                onClick = { openLink(context, TELEGRAM) }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Forum,
                tint = BrandViolet,
                title = "Community discussions",
                subtitle = "Ask questions and share ideas",
                onClick = { openLink(context, TELEGRAM) }
            )
        }

        SettingsSectionTitle("Support the project")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Star,
                tint = BrandMint,
                title = "Star on GitHub",
                subtitle = "Support open-source development",
                onClick = { openLink(context, REPO) }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Code,
                tint = BrandBlue,
                title = "View source code",
                subtitle = "Explore and contribute",
                onClick = { openLink(context, REPO) }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Language,
                tint = BrandViolet,
                title = "More projects",
                subtitle = "Discover my other applications",
                onClick = { openLink(context, PROFILE) }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Share,
                tint = BrandMint,
                title = "Share Locker",
                subtitle = "Recommend the app to a friend",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Locker — a private, offline Android vault: $REPO")
                                },
                                "Share Locker"
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )
        }

        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = null,
                tint = BrandViolet
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Free · Open Source · Community Driven",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (onDone != null) {
            Spacer(Modifier.height(20.dp))
            PrimaryButton(text = "Back to Locker", onClick = onDone)
        }
        Spacer(Modifier.height(30.dp))
    }
}
