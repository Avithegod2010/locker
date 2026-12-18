package app.locker.vault.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.AppContainer
import app.locker.vault.BuildConfig
import app.locker.vault.R
import app.locker.vault.data.VaultRecoveryState
import app.locker.vault.core.DisguiseManager
import app.locker.vault.core.SessionState
import app.locker.vault.core.WhatsNew
import app.locker.vault.ui.navigation.LockerNavHost
import app.locker.vault.ui.screens.settings.CommunitySupportScreen
import app.locker.vault.ui.screens.disguise.CalculatorScreen
import app.locker.vault.ui.screens.disguise.CalendarDisguiseScreen
import app.locker.vault.ui.screens.disguise.NotesDisguiseScreen
import app.locker.vault.ui.screens.lock.LockScreen
import app.locker.vault.ui.screens.onboarding.BiometricSetupScreen
import app.locker.vault.ui.screens.onboarding.OnboardingGuideScreen
import app.locker.vault.ui.screens.onboarding.OnboardingScreen
import app.locker.vault.ui.screens.onboarding.RecoveryKeyScreen
import app.locker.vault.ui.screens.onboarding.WhatsNewScreen
import app.locker.vault.ui.theme.LockerTheme
import kotlinx.coroutines.launch

@Composable
fun LockerRoot(container: AppContainer) {
    val settings by container.preferences.settings.collectAsStateWithLifecycle()
    val recovery by container.vaultRecoveryState.collectAsStateWithLifecycle()
    if (recovery != VaultRecoveryState.READY) {
        LockerTheme(settings = settings) {
            Surface(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                ) {
                    if (recovery == VaultRecoveryState.CHECKING) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.vault_recovery_checking))
                    } else {
                        Text(stringResource(R.string.vault_recovery_required_title), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.vault_recovery_required_message))
                        Button(onClick = container::retryVaultRecovery) {
                            Text(stringResource(R.string.vault_recovery_retry))
                        }
                    }
                }
            }
        }
        return
    }
    val space by container.activeSpace.collectAsStateWithLifecycle()
    val sessionState by space.session.state.collectAsStateWithLifecycle()
    var disguisePassed by remember { mutableStateOf(false) }
    // 0 = what's new, 1 = community/support, null = not shown this launch.
    var postUpdateStep by remember { mutableStateOf<Int?>(null) }
    val whatsNew = WhatsNew.forUpgrade(settings.lastSeenVersionCode, BuildConfig.VERSION_CODE)

    LaunchedEffect(space.id) {
        disguisePassed = false
    }
    LaunchedEffect(sessionState, space.id, settings.lastSeenVersionCode) {
        if (sessionState == SessionState.UNLOCKED &&
            !container.isDecoyActive && !container.isHiddenActive &&
            !settings.onboardingGuideSeen &&
            whatsNew.isNotEmpty() && postUpdateStep == null
        ) {
            postUpdateStep = 0
        }
    }
    LaunchedEffect(sessionState, space.id) {
        if (sessionState != SessionState.LOCKED) disguisePassed = false
        if (sessionState == SessionState.UNLOCKED) {
            if (!container.isDecoyActive) {
                container.autoBackup.maybeRun()
                if (!container.preferences.settings.value.legacyVideosMigrated) {
                    val repository = container.repository
                    container.appScope.launch {
                        repository.migrateLegacyVideoTypes()
                        container.preferences.setLegacyVideosMigrated(true)
                    }
                }
            }
        }
    }

    LockerTheme(settings = settings) {
        CompositionLocalProvider(LocalAppContainer provides container) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                key(space.id) {
                    val disguiseGate = sessionState == SessionState.LOCKED &&
                        settings.disguiseMode != DisguiseManager.ID_NONE &&
                        !disguisePassed

                    if (disguiseGate) {
                        when (settings.disguiseMode) {
                            DisguiseManager.ID_CALCULATOR -> CalculatorScreen(
                                onUnlock = { disguisePassed = true }
                            )
                            DisguiseManager.ID_NOTES -> NotesDisguiseScreen(
                                onUnlock = { disguisePassed = true }
                            )
                            DisguiseManager.ID_CALENDAR -> CalendarDisguiseScreen(
                                onUnlock = { disguisePassed = true }
                            )
                            else -> LockScreen()
                        }
                    } else {
                        AnimatedContent(
                            targetState = sessionState,
                            transitionSpec = {
                                (fadeIn(tween(260)) + scaleIn(tween(300), initialScale = 0.985f))
                                    .togetherWith(fadeOut(tween(190)) + scaleOut(tween(220), targetScale = 1.01f))
                            },
                            label = "session"
                        ) { state ->
                            when (state) {
                                SessionState.SETUP -> OnboardingScreen()
                                SessionState.RECOVERY -> RecoveryKeyScreen()
                                SessionState.BIOMETRIC_SETUP -> BiometricSetupScreen()
                                SessionState.LOCKED -> LockScreen()
                                SessionState.UNLOCKED -> LockerNavHost()
                            }
                        }
                    }
                }

                val showGuide = sessionState == SessionState.UNLOCKED &&
                    !container.isDecoyActive && !container.isHiddenActive &&
                    !settings.onboardingGuideSeen

                if (showGuide) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        OnboardingGuideScreen(
                            releases = whatsNew.ifEmpty { WhatsNew.all() }.takeLast(1),
                            onFinish = {
                                container.preferences.setOnboardingGuideSeen(true)
                                container.preferences.markVersionSeen(BuildConfig.VERSION_CODE)
                            }
                        )
                    }
                } else {
                    postUpdateStep?.let { step ->
                        BackHandler(enabled = true) {
                            if (step == 1) {
                                postUpdateStep = 0
                            } else {
                                container.preferences.markVersionSeen(BuildConfig.VERSION_CODE)
                                postUpdateStep = null
                            }
                        }
                        // Opaque full-screen layer: these screens must never show the vault behind
                        // them, which previously caused the support page to overlap the home screen.
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            when (step) {
                                0 -> WhatsNewScreen(
                                    releases = whatsNew,
                                    onContinue = { postUpdateStep = 1 }
                                )
                                else -> CommunitySupportScreen(
                                    onBack = { postUpdateStep = 0 },
                                    onDone = {
                                        container.preferences.markVersionSeen(
                                            BuildConfig.VERSION_CODE
                                        )
                                        postUpdateStep = null
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
