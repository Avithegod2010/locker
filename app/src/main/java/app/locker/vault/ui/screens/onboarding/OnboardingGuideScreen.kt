package app.locker.vault.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.R
import app.locker.vault.core.ShareMetadata
import app.locker.vault.core.WhatsNew
import app.locker.vault.core.WhatsNewRelease
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.ScreenBackground
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.screens.settings.CommunitySupportScreen
import app.locker.vault.ui.theme.BrandAmber
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet
import app.locker.vault.ui.theme.BuiltInThemes
import kotlinx.coroutines.launch

private const val GUIDE_PAGES = 4

/**
 * First-run welcome guide shown after onboarding: what Locker can do, a live theme picker,
 * how privacy works, and the current release with a link to the support page.
 *
 * It is intentionally skippable and is never shown over a decoy or hidden vault.
 */
@Composable
fun OnboardingGuideScreen(
    releases: List<WhatsNewRelease>,
    onFinish: () -> Unit
) {
    val app = LocalAppContainer.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val pager = androidx.compose.foundation.pager.rememberPagerState(
        pageCount = { GUIDE_PAGES }
    )
    val scope = rememberCoroutineScope()
    var showSupport by rememberSaveable { mutableStateOf(false) }
    val page = pager.currentPage

    SecureWindow()
    BackHandler(enabled = showSupport) { showSupport = false }
    BackHandler(enabled = !showSupport) { onFinish() }

    Box(Modifier.fillMaxSize()) {
        ScreenBackground {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield_solid),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.3).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onFinish) {
                        Text(stringResource(R.string.loc_onboard_guide_skip), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                androidx.compose.foundation.pager.HorizontalPager(
                    state = pager,
                    modifier = Modifier.weight(1f)
                ) { pageIndex ->
                    when (pageIndex) {
                        0 -> GuideFeaturesPage()
                        1 -> GuideThemesPage(
                            selectedId = settings.themeId,
                            followSystem = settings.followSystem,
                            onSelect = { id, dark -> app.preferences.selectTheme(id, dark) },
                            onFollowSystem = { app.preferences.setFollowSystem(true) }
                        )
                        2 -> GuidePrivacyPage()
                        else -> GuideWhatsNewPage(
                            newReleases = releases,
                            onOpenSupport = { showSupport = true }
                        )
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(GUIDE_PAGES) { index ->
                        Surface(
                            shape = CircleShape,
                            color = if (index == page) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                            },
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .size(if (index == page) 8.dp else 6.dp)
                        ) {}
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (page > 0) {
                        OutlinedButton(
                            onClick = {
                                scope.launch { pager.animateScrollToPage(page - 1) }
                            },
                            shape = RoundedCornerShape(19.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                        ) {
                            Text(stringResource(R.string.loc_onboard_back))
                        }
                    }
                    PrimaryButton(
                        text = if (page == GUIDE_PAGES - 1) stringResource(R.string.loc_onboard_guide_start) else stringResource(R.string.loc_onboard_guide_next),
                        onClick = {
                            if (page == GUIDE_PAGES - 1) {
                                onFinish()
                            } else {
                                scope.launch { pager.animateScrollToPage(page + 1) }
                            }
                        },
                        modifier = Modifier.weight(if (page > 0) 1.6f else 1f)
                    )
                }
            }
        }

        if (showSupport) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                CommunitySupportScreen(
                    onBack = { showSupport = false },
                    onDone = { showSupport = false }
                )
            }
        }
    }
}

@Composable
private fun GuidePage(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = 8.dp, bottom = 20.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        content()
    }
}

@Composable
private fun GuideFeaturesPage() {
    val app = LocalAppContainer.current
    GuidePage(
        title = stringResource(R.string.loc_onboard_guide_private_title),
        subtitle = stringResource(R.string.loc_onboard_guide_private_body)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield_solid),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(58.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    if (app.isSampleOnly) stringResource(R.string.loc_onboard_guide_demo) else stringResource(R.string.loc_onboard_guide_real_vault),
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        GuideFeature(Icons.Rounded.Key, BrandViolet, stringResource(R.string.loc_onboard_guide_passwords_title), stringResource(R.string.loc_onboard_guide_passwords_body))
        GuideFeature(Icons.Rounded.StickyNote2, BrandBlue, stringResource(R.string.loc_onboard_guide_notes_title), stringResource(R.string.loc_onboard_guide_notes_body))
        GuideFeature(Icons.Rounded.Image, BrandMint, stringResource(R.string.loc_onboard_guide_photos_title), stringResource(R.string.loc_onboard_guide_photos_body))
        GuideFeature(Icons.Rounded.Description, BrandAmber, stringResource(R.string.loc_onboard_guide_files_title), stringResource(R.string.loc_onboard_guide_files_body))
        GuideFeature(Icons.Rounded.Archive, BrandViolet, stringResource(R.string.loc_onboard_guide_backups_title), stringResource(R.string.loc_onboard_guide_backups_body))
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.loc_onboard_guide_add_search_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun GuideFeature(icon: ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = tint.copy(alpha = 0.16f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun GuideThemesPage(
    selectedId: String,
    followSystem: Boolean,
    onSelect: (String, Boolean) -> Unit,
    onFollowSystem: () -> Unit
) {
    GuidePage(
        title = stringResource(R.string.loc_onboard_guide_appearance_title),
        subtitle = stringResource(R.string.loc_onboard_guide_appearance_body)
    ) {
        Surface(
            onClick = onFollowSystem,
            shape = CircleShape,
            color = if (followSystem) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.BrightnessAuto,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.loc_onboard_guide_follow_system),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        BuiltInThemes.chunked(2).forEach { rowThemes ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowThemes.forEach { palette ->
                    val selected = !followSystem && palette.id == selectedId
                    ThemeChoice(
                        label = palette.label,
                        background = palette.scheme.background,
                        accent = palette.scheme.primary,
                        onBackground = palette.scheme.onBackground,
                        outline = palette.scheme.outline,
                        selected = selected,
                        onClick = { onSelect(palette.id, palette.isDark) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowThemes.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.loc_onboard_guide_appearance_tip),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ThemeChoice(
    label: String,
    background: androidx.compose.ui.graphics.Color,
    accent: androidx.compose.ui.graphics.Color,
    onBackground: androidx.compose.ui.graphics.Color,
    outline: androidx.compose.ui.graphics.Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(15.dp),
        color = background,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else outline.copy(alpha = 0.45f)
        ),
        modifier = modifier.height(62.dp)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(18.dp)
                    .clip(CircleShape)
            ) {
                Surface(shape = CircleShape, color = accent, modifier = Modifier.fillMaxSize()) {}
            }
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = onBackground,
                maxLines = 1
            )
            if (selected) {
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun GuidePrivacyPage() {
    val app = LocalAppContainer.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val photoFields = ShareMetadata.photoFields.toSet()
    val videoFields = ShareMetadata.videoFields.toSet()
    val askMode = settings.sharePhotoAsk && settings.shareVideoAsk
    val removeAll = !settings.sharePhotoAsk && !settings.shareVideoAsk &&
        ShareMetadata.photoDefaults(settings) == photoFields &&
        ShareMetadata.videoDefaults(settings) == videoFields
    val keepAll = !settings.sharePhotoAsk && !settings.shareVideoAsk &&
        ShareMetadata.photoDefaults(settings).isEmpty() &&
        ShareMetadata.videoDefaults(settings).isEmpty()

    GuidePage(
        title = stringResource(R.string.loc_onboard_guide_privacy_title),
        subtitle = stringResource(R.string.loc_onboard_guide_privacy_body)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.loc_onboard_guide_share_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    stringResource(R.string.loc_onboard_guide_share_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                ShareModeOption(
                    stringResource(R.string.loc_onboard_guide_share_ask),
                    stringResource(R.string.loc_onboard_guide_share_ask_body),
                    askMode
                ) {
                    app.preferences.setSharePhotoDefaults(true, photoFields)
                    app.preferences.setShareVideoDefaults(true, videoFields)
                }
                ShareModeOption(
                    stringResource(R.string.loc_onboard_guide_share_remove),
                    stringResource(R.string.loc_onboard_guide_share_remove_body),
                    removeAll
                ) {
                    app.preferences.setSharePhotoDefaults(false, photoFields)
                    app.preferences.setShareVideoDefaults(false, videoFields)
                }
                ShareModeOption(
                    stringResource(R.string.loc_onboard_guide_share_keep),
                    stringResource(R.string.loc_onboard_guide_share_keep_body),
                    keepAll
                ) {
                    app.preferences.setSharePhotoDefaults(false, emptySet())
                    app.preferences.setShareVideoDefaults(false, emptySet())
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        GuideFeature(
            Icons.Rounded.Lock,
            BrandMint,
            stringResource(R.string.loc_onboard_guide_encrypt_title),
            stringResource(R.string.loc_onboard_guide_encrypt_body)
        )
        GuideFeature(
            Icons.Rounded.WifiOff,
            BrandBlue,
            stringResource(R.string.loc_onboard_guide_tracking_title),
            stringResource(R.string.loc_onboard_guide_tracking_body)
        )
        GuideFeature(
            Icons.Rounded.VisibilityOff,
            BrandViolet,
            stringResource(R.string.loc_onboard_guide_recents_title),
            stringResource(R.string.loc_onboard_guide_recents_body)
        )
        GuideFeature(
            Icons.Rounded.Lock,
            BrandAmber,
            stringResource(R.string.loc_onboard_guide_autolock_title),
            stringResource(R.string.loc_onboard_guide_autolock_body)
        )
        GuideFeature(
            Icons.Rounded.Fingerprint,
            BrandViolet,
            stringResource(R.string.loc_onboard_guide_extra_gates_title),
            stringResource(R.string.loc_onboard_guide_extra_gates_body)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.loc_onboard_guide_internet_switch),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ShareModeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.loc_onboard_guide_selected),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun GuideWhatsNewPage(
    newReleases: List<WhatsNewRelease>,
    onOpenSupport: () -> Unit
) {
    val release = newReleases.lastOrNull() ?: WhatsNew.all().lastOrNull()
    GuidePage(
        title = stringResource(R.string.loc_onboard_guide_ready_title),
        subtitle = stringResource(R.string.loc_onboard_guide_ready_body)
    ) {
        if (release != null) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.loc_onboard_guide_release_version, release.versionName),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        release.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        release.intro,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    release.highlights.take(4).forEach { item ->
                        Row(Modifier.padding(top = 8.dp)) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = BrandViolet,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                item,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Surface(
            onClick = onOpenSupport,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.padding(horizontal = 15.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = BrandViolet.copy(alpha = 0.16f),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Group,
                            contentDescription = null,
                            tint = BrandViolet,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.loc_onboard_guide_support_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        stringResource(R.string.loc_onboard_guide_support_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.loc_onboard_guide_replay),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
