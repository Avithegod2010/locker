package app.locker.vault.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import android.content.Intent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.BiometricAuthActivity
import app.locker.vault.R
import app.locker.vault.core.PasswordGenerator
import app.locker.vault.core.RecoveryCodeFormat
import app.locker.vault.core.SessionManager
import app.locker.vault.core.SessionState
import app.locker.vault.core.TrialVault
import app.locker.vault.core.UnlockResult
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.BiometricPromptHelper
import app.locker.vault.ui.components.IconTile
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.components.findFragmentActivity
import app.locker.vault.ui.theme.BrandAmber
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen() {
    val app = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var showTrialConfirm by rememberSaveable { mutableStateOf(false) }
    var trialLoading by remember { mutableStateOf(false) }
    var trialError by remember { mutableStateOf<String?>(null) }

    val trialFailureMessage = stringResource(R.string.loc_onboard_trial_error)

    fun createTrialVault() {
        if (trialLoading) return
        trialLoading = true
        trialError = null
        scope.launch {
            val result = app.session.createVault(TrialVault.DEFAULT_PASSWORD.toCharArray())
            if (result is UnlockResult.Success) {
                app.seedTrialContent()
                app.preferences.setTrialVault(true)
                app.preferences.setTrialSampleOnly(true)
                app.preferences.startTrialClock()
                app.session.completeOnboarding()
                showTrialConfirm = false
            } else {
                trialLoading = false
                trialError = (result as? UnlockResult.Failure)?.message
                    ?: trialFailureMessage
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        OnboardingBackdrop()
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInHorizontally(tween(320)) { it / 4 } + fadeIn(tween(260)))
                        .togetherWith(slideOutHorizontally(tween(260)) { -it / 6 } + fadeOut(tween(180)))
                } else {
                    (slideInHorizontally(tween(320)) { -it / 4 } + fadeIn(tween(260)))
                        .togetherWith(slideOutHorizontally(tween(260)) { it / 6 } + fadeOut(tween(180)))
                }
            },
            label = "onboarding"
        ) { index ->
            when (index) {
                0 -> WelcomePage(
                    onContinue = { page = 1 },
                    onRestore = { page = 2 },
                    onTrial = {
                        trialError = null
                        showTrialConfirm = true
                    }
                )
                1 -> CreatePasswordPage(
                    onBack = { page = 0 },
                    onTrial = {
                        trialError = null
                        showTrialConfirm = true
                    }
                )
                else -> RestoreVaultScreen(onBack = { page = 0 })
            }
        }
    }

    if (showTrialConfirm) {
        AlertDialog(
            onDismissRequest = { if (!trialLoading) showTrialConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
            title = { Text(stringResource(R.string.loc_onboard_trial_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.loc_onboard_trial_password_warning, TrialVault.DEFAULT_PASSWORD),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.loc_onboard_trial_home_reminder),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (trialError != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            trialError ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { createTrialVault() }, enabled = !trialLoading) {
                    Text(if (trialLoading) stringResource(R.string.loc_onboard_trial_creating) else stringResource(R.string.loc_onboard_trial_create))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showTrialConfirm = false },
                    enabled = !trialLoading
                ) { Text(stringResource(R.string.loc_onboard_cancel)) }
            }
        )
    }
}

@Composable
private fun OnboardingBackdrop() {
    val transition = rememberInfiniteTransition(label = "backdrop")
    val glow by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600), RepeatMode.Reverse),
        label = "glow"
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(620.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.20f * glow),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.04f),
                            Color.Transparent
                        ),
                        radius = 1000f
                    )
                )
        )
        Box(
            Modifier
                .size(260.dp)
                .align(Alignment.BottomEnd)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandViolet.copy(alpha = 0.10f),
                            Color.Transparent
                        )
                    ),
                    CircleShape
                )
        )
    }
}

@Composable
private fun WelcomePage(onContinue: () -> Unit, onRestore: () -> Unit, onTrial: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(52.dp))
        GlowLogo()
        Spacer(Modifier.height(28.dp))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onSurface,
            letterSpacing = (-1.5).sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.loc_onboard_welcome_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp
        )
        Spacer(Modifier.height(34.dp))
        FeatureRow(
            icon = Icons.Rounded.Shield,
            tint = BrandMint,
            title = stringResource(R.string.loc_onboard_welcome_encryption_title),
            subtitle = stringResource(R.string.loc_onboard_welcome_encryption_body)
        )
        Spacer(Modifier.height(12.dp))
        FeatureRow(
            icon = Icons.Rounded.CloudOff,
            tint = BrandAmber,
            title = stringResource(R.string.loc_onboard_welcome_offline_title),
            subtitle = stringResource(R.string.loc_onboard_welcome_offline_body)
        )
        Spacer(Modifier.height(12.dp))
        FeatureRow(
            icon = Icons.Rounded.Fingerprint,
            tint = BrandViolet,
            title = stringResource(R.string.loc_onboard_welcome_biometric_title),
            subtitle = stringResource(R.string.loc_onboard_welcome_biometric_body)
        )
        Spacer(Modifier.height(34.dp))
        PrimaryButton(text = stringResource(R.string.loc_onboard_welcome_create), onClick = onContinue)
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.loc_onboard_welcome_restore))
        }
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onTrial) {
            Text(
                stringResource(R.string.loc_onboard_welcome_trial),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.loc_onboard_welcome_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun GlowLogo() {
    val transition = rememberInfiniteTransition(label = "logoGlow")
    val scale by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(2600), RepeatMode.Reverse),
        label = "logoScale"
    )
    Box(contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(164.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                            Color.Transparent
                        )
                    ),
                    CircleShape
                )
        )
        Surface(
            modifier = Modifier.size(104.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield_heart),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(54.dp)
                )
            }
        }
    }
}

@Composable
private fun FeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    subtitle: String
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTile(icon = icon, tint = tint, size = 46.dp)
            Spacer(Modifier.size(13.dp))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
            }
        }
    }
}

@Composable
private fun CreatePasswordPage(onBack: () -> Unit, onTrial: () -> Unit) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var reveal by rememberSaveable { mutableStateOf(false) }
    var generated by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val valid = password.length >= 10 && password == confirm

    fun submit() {
        if (!valid || loading) return
        loading = true
        error = null
        scope.launch {
            val result = app.session.createVault(password.toCharArray())
            loading = false
            if (result is UnlockResult.Failure) {
                error = result.message
            } else {
                app.preferences.clearTrialState()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        IconButton(onClick = onBack) {
            Icon(
                Icons.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.loc_onboard_back),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.loc_onboard_password_title),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = 44.sp
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.loc_onboard_password_explanation),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 24.sp
        )
        Spacer(Modifier.height(30.dp))

        LockerTextField(
            value = password,
            onValueChange = { password = it; error = null },
            placeholder = stringResource(R.string.loc_onboard_password_minimum),
            label = stringResource(R.string.loc_onboard_password_label),
            required = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
            isSensitive = true,
            trailingContent = {
                IconButton(onClick = { reveal = !reveal }) {
                    Icon(
                        if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (reveal) stringResource(R.string.loc_onboard_password_hide) else stringResource(R.string.loc_onboard_password_show),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
        Spacer(Modifier.height(14.dp))
        LockerTextField(
            value = confirm,
            onValueChange = { confirm = it; error = null },
            placeholder = stringResource(R.string.loc_onboard_password_repeat),
            label = stringResource(R.string.loc_onboard_password_confirm),
            required = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
            isSensitive = true
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = {
                    val value = PasswordGenerator.generate(app.preferences.settings.value)
                    password = value
                    confirm = value
                    reveal = true
                    generated = true
                    error = null
                }
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.loc_onboard_password_generate), color = MaterialTheme.colorScheme.primary)
            }
            if (generated) {
                TextButton(onClick = {
                    app.secureClipboard.copy(
                        label = context.getString(R.string.loc_onboard_password_clipboard),
                        value = password,
                        clearAfterSeconds = 120
                    )
                    android.widget.Toast.makeText(
                        context,
                        R.string.loc_onboard_password_copied,
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.loc_onboard_copy), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (generated) {
            Text(
                stringResource(R.string.loc_onboard_password_generated_warning),
                style = MaterialTheme.typography.bodySmall,
                color = BrandAmber,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        PasswordStrength(password)
        AnimatedVisibility(visible = confirm.isNotEmpty() && password != confirm) {
            Text(
                stringResource(R.string.loc_onboard_password_mismatch),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 10.dp, start = 4.dp)
            )
        }
        Spacer(Modifier.height(24.dp))

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = BrandAmber.copy(alpha = 0.10f),
            border = androidx.compose.foundation.BorderStroke(
                1.dp, BrandAmber.copy(alpha = 0.28f)
            )
        ) {
            Row(Modifier.padding(16.dp)) {
                Icon(
                    Icons.Rounded.Key,
                    contentDescription = null,
                    tint = BrandAmber,
                    modifier = Modifier.size(21.dp)
                )
                Spacer(Modifier.size(11.dp))
                Text(
                    stringResource(R.string.loc_onboard_password_recovery_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
        }

        if (error != null) {
            Spacer(Modifier.height(14.dp))
            Text(
                error ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        Spacer(Modifier.height(26.dp))
        PrimaryButton(
            text = stringResource(R.string.loc_onboard_password_create),
            onClick = { submit() },
            enabled = valid,
            loading = loading
        )
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onTrial, enabled = !loading) {
            Text(
                stringResource(R.string.loc_onboard_password_skip_to_trial),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.size(6.dp))
            Text(
                stringResource(R.string.loc_onboard_password_algorithm),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun PasswordStrength(password: String) {
    if (password.isEmpty()) return
    val score = scorePassword(password)
    val labels = listOf(stringResource(R.string.loc_onboard_strength_very_weak), stringResource(R.string.loc_onboard_strength_weak), stringResource(R.string.loc_onboard_strength_fair), stringResource(R.string.loc_onboard_strength_strong), stringResource(R.string.loc_onboard_strength_excellent))
    val colors = listOf(
        MaterialTheme.colorScheme.error,
        BrandAmber,
        BrandAmber,
        BrandMint,
        BrandMint
    )
    Column(Modifier.padding(horizontal = 2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { index ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (index < score) colors[score - 1]
                            else MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            labels[(score - 1).coerceIn(0, 4)],
            style = MaterialTheme.typography.labelSmall,
            color = colors[(score - 1).coerceIn(0, 4)]
        )
    }
}

fun scorePassword(password: String): Int {
    var score = 0
    if (password.length >= 8) score++
    if (password.length >= 12) score++
    if (password.any { it.isDigit() } && password.any { it.isLetter() }) score++
    if (password.any { !it.isLetterOrDigit() }) score++
    if (password.any { it.isUpperCase() } && password.any { it.isLowerCase() }) score++
    return score.coerceIn(1, 4)
}

@Composable
fun RecoveryKeyScreen() {
    BackHandler(enabled = true) {
        // The recovery key is shown exactly once; leaving would lose it.
    }
    SecureWindow()
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val code by app.session.pendingRecoveryCode.collectAsStateWithLifecycle()
    var saved by rememberSaveable { mutableStateOf(false) }
    var verifying by rememberSaveable { mutableStateOf(false) }
    var answer1 by remember { mutableStateOf("") }
    var answer2 by remember { mutableStateOf("") }
    var verifyError by remember { mutableStateOf<String?>(null) }
    val rawCode = code ?: ""
    val display = remember(rawCode) { RecoveryCodeFormat.display(rawCode) }
    val generatingLabel = stringResource(R.string.loc_onboard_recovery_generating)

    fun verify(): Boolean {
        val ok = RecoveryCodeFormat.verify(rawCode, listOf(answer1, answer2))
        if (!ok) {
            verifyError = context.getString(R.string.loc_onboard_recovery_mismatch)
            return false
        }
        app.session.acknowledgeRecoverySaved()
        return true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(42.dp))
        Surface(
            modifier = Modifier.size(82.dp),
            shape = CircleShape,
            color = BrandMint.copy(alpha = 0.14f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = BrandMint,
                    modifier = Modifier.size(42.dp)
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.loc_onboard_recovery_title),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            lineHeight = 44.sp
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.loc_onboard_recovery_description),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp
        )
        Spacer(Modifier.height(26.dp))

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.loc_onboard_recovery_label),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                                    if (display.isNotBlank()) {
                                        app.secureClipboard.copy(
                                            label = context.getString(R.string.loc_onboard_recovery_clipboard),
                                            value = display.replace(" ", "").replace("\n", ""),
                                            clearAfterSeconds = 120
                                        )
                                android.widget.Toast.makeText(
                                    context,
                                    R.string.loc_onboard_recovery_copied,
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.loc_onboard_recovery_copy),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = display.ifBlank { generatingLabel },
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        letterSpacing = 0.8.sp,
                        lineHeight = 27.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Rounded.Key,
                        contentDescription = null,
                        tint = BrandAmber,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        stringResource(R.string.loc_onboard_recovery_private_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        if (!verifying) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = saved, onCheckedChange = { saved = it })
                Text(
                    stringResource(R.string.loc_onboard_recovery_saved),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                text = stringResource(R.string.loc_onboard_continue),
                onClick = {
                    if (saved) {
                        verifying = true
                        verifyError = null
                    }
                },
                enabled = saved && display.isNotBlank()
            )
        } else {
            Text(
                stringResource(R.string.loc_onboard_recovery_verify_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.loc_onboard_recovery_verify_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            LockerTextField(
                value = answer1,
                onValueChange = { answer1 = it; verifyError = null },
                placeholder = stringResource(R.string.loc_onboard_recovery_group_2),
                label = stringResource(R.string.loc_onboard_recovery_group_2),
                required = true
            )
            Spacer(Modifier.height(10.dp))
            LockerTextField(
                value = answer2,
                onValueChange = { answer2 = it; verifyError = null },
                placeholder = stringResource(R.string.loc_onboard_recovery_group_4),
                label = stringResource(R.string.loc_onboard_recovery_group_4),
                required = true
            )
            if (verifyError != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    verifyError ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                text = stringResource(R.string.loc_onboard_recovery_verify),
                onClick = { verify() },
                enabled = answer1.isNotBlank() && answer2.isNotBlank()
            )
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = {
                verifying = false
                verifyError = null
            }) {
                Text(stringResource(R.string.loc_onboard_recovery_show_again), color = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
fun BiometricSetupScreen() {
    BackHandler(enabled = true) {
        // Keep the setup flow on screen; the user can choose Skip for now.
    }
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val canUse = remember { app.biometricKeyStore.canAuthenticate() }
    var error by remember { mutableStateOf<String?>(null) }
    var enabling by remember { mutableStateOf(false) }
    val enrollLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        enabling = false
        if (app.preferences.settings.value.biometricEnabled) {
            app.session.completeOnboarding()
        } else {
            val message = result.data?.getStringExtra(BiometricAuthActivity.EXTRA_MESSAGE)
            if (message != null && message != "Cancelled") error = message
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(64.dp))
        Surface(
            modifier = Modifier.size(112.dp),
            shape = CircleShape,
            color = BrandViolet.copy(alpha = 0.14f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    tint = BrandViolet,
                    modifier = Modifier.size(56.dp)
                )
            }
        }
        Spacer(Modifier.height(30.dp))
        Text(
            stringResource(R.string.loc_onboard_biometric_title),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            lineHeight = 44.sp
        )
        Spacer(Modifier.height(14.dp))
        Text(
            if (canUse) {
                stringResource(R.string.loc_onboard_biometric_hardware_body)
            } else {
                stringResource(R.string.loc_onboard_biometric_unconfigured_body)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp
        )
        Spacer(Modifier.height(44.dp))
        if (canUse) {
            PrimaryButton(
                text = if (enabling) stringResource(R.string.loc_onboard_biometric_waiting) else stringResource(R.string.loc_onboard_biometric_enable),
                onClick = {
                    enabling = true
                    error = null
                    runCatching {
                        enrollLauncher.launch(
                            Intent(context, BiometricAuthActivity::class.java).putExtra(
                                BiometricAuthActivity.EXTRA_MODE,
                                BiometricAuthActivity.MODE_ENROLL
                            )
                        )
                    }.onFailure {
                        enabling = false
                        error = context.getString(R.string.loc_onboard_biometric_error)
                    }
                },
                enabled = !enabling
            )
            Spacer(Modifier.height(18.dp))
            TextButton(onClick = { app.session.completeOnboarding() }) {
                Text(
                    stringResource(R.string.loc_onboard_biometric_skip),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        } else {
            PrimaryButton(
                text = stringResource(R.string.loc_onboard_biometric_password),
                onClick = { app.session.completeOnboarding() }
            )
        }
        AnimatedVisibility(visible = error != null) {
            Text(
                error ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
        Spacer(Modifier.height(40.dp))
        Text(
            stringResource(R.string.loc_onboard_biometric_change_later),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
    }
}
