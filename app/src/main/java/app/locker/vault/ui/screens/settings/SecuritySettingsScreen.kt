package app.locker.vault.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import app.locker.vault.BiometricAuthActivity
import app.locker.vault.VaultSpaceSummary
import app.locker.vault.autofill.AppSigningIdentity
import app.locker.vault.autofill.ChromeAutofill
import app.locker.vault.autofill.ChromeAutofillState
import app.locker.vault.autofill.ChromeChannelStatus
import app.locker.vault.core.AutofillAssociations
import app.locker.vault.core.AutofillMatching
import app.locker.vault.core.Crypto
import app.locker.vault.core.DeviceIntegrity
import app.locker.vault.core.DisguiseManager
import app.locker.vault.core.RecoveryCodeFormat
import app.locker.vault.core.RecoveryKitPdf
import app.locker.vault.core.UnlockResult
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.theme.BrandAmber
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandCoral
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SecuritySection(val title: String) {
    UNLOCK("Unlock & lock"),
    PRIVACY("Privacy"),
    DECOY("Disguise & decoy"),
    RECOVERY("Recovery"),
    ADVANCED("Advanced")
}

@Composable
fun SecuritySettingsScreen(
    onBack: () -> Unit,
    onOpenRecoveryShares: () -> Unit,
    section: SecuritySection,
    onOpenSharing: () -> Unit = {}
) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    SecureWindow()

    var recoveryKitCode by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var chromeStatuses by remember { mutableStateOf<List<ChromeChannelStatus>>(emptyList()) }
    var chromeLoaded by remember { mutableStateOf(false) }
    fun refreshChromeStatus() {
        scope.launch {
            chromeStatuses = withContext(Dispatchers.IO) { ChromeAutofill.statuses(context) }
            chromeLoaded = true
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshChromeStatus()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        refreshChromeStatus()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var associationPackage by remember { mutableStateOf("") }
    var associationWebsite by remember { mutableStateOf("") }
    var associationMessage by remember { mutableStateOf<String?>(null) }
    val recoveryKitLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val code = recoveryKitCode
        recoveryKitCode = null
        if (uri == null || code == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        RecoveryKitPdf.write(output, code)
                    } != null
                }.getOrDefault(false)
            }
            android.widget.Toast.makeText(
                context,
                if (ok) "Recovery kit saved" else "Could not save recovery kit",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    val biometricLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val message = result.data?.getStringExtra(BiometricAuthActivity.EXTRA_MESSAGE)
        android.widget.Toast.makeText(
            context,
            when {
                app.preferences.settings.value.biometricEnabled -> "Biometric unlock enabled"
                message != null && message != "Cancelled" -> message
                else -> "Biometric unlock was not enabled"
            },
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    var showChangePassword by remember { mutableStateOf(false) }
    var showAutoLock by remember { mutableStateOf(false) }
    var showClipboard by remember { mutableStateOf(false) }
    var showWipeAttempts by remember { mutableStateOf(false) }
    var showWipeVault by remember { mutableStateOf(false) }
    var showRecoveryKey by remember { mutableStateOf(false) }
    var recoveryKeyText by remember { mutableStateOf<String?>(null) }
    var showDisguise by remember { mutableStateOf(false) }
    var showCalculatorCode by remember { mutableStateOf(false) }
    var showDuress by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var showRemoveHidden by remember { mutableStateOf(false) }
    var removeHiddenConfirm by remember { mutableStateOf("") }
    var showReplaceHidden by remember { mutableStateOf(false) }
    var replaceHiddenConfirm by remember { mutableStateOf("") }
    var pendingHiddenReplacePassword by remember { mutableStateOf<String?>(null) }
    var hiddenSummary by remember { mutableStateOf(VaultSpaceSummary(0, 0)) }
    var calculatorCode by remember { mutableStateOf("") }
    var duressPassword by remember { mutableStateOf("") }
    var duressConfirm by remember { mutableStateOf("") }
    var hiddenPassword by remember { mutableStateOf("") }
    var hiddenConfirm by remember { mutableStateOf("") }

    val biometricAvailable = remember { app.biometricKeyStore.canAuthenticate() }
    val deviceRooted = remember { DeviceIntegrity.isProbablyRooted() }
    val autoLockOptions = listOf(
        ChoiceOption("Immediately", "Lock as soon as Locker leaves the foreground"),
        ChoiceOption("After 30 seconds"),
        ChoiceOption("After 1 minute"),
        ChoiceOption("After 5 minutes"),
        ChoiceOption("After 15 minutes")
    )
    val autoLockValues = listOf(0, 30, 60, 300, 900)
    val clipboardOptions = listOf(
        ChoiceOption("After 15 seconds"),
        ChoiceOption("After 30 seconds"),
        ChoiceOption("After 1 minute"),
        ChoiceOption("After 2 minutes"),
        ChoiceOption("Never")
    )
    val clipboardValues = listOf(15, 30, 60, 120, 0)
    val disguiseIds = listOf(
        DisguiseManager.ID_NONE,
        DisguiseManager.ID_CALCULATOR,
        DisguiseManager.ID_CALENDAR,
        DisguiseManager.ID_NOTES
    )
    val disguiseOptions = listOf(
        ChoiceOption("Locker", "The real app: shield icon and the name Locker"),
        ChoiceOption("Calculator", "Plain calculator icon and name on the home screen"),
        ChoiceOption("Calendar", "Calendar icon and name on the home screen"),
        ChoiceOption("Notes", "Notes icon and name on the home screen")
    )
    val wipeOptions = listOf(
        ChoiceOption("Off", "Never erase automatically"),
        ChoiceOption("After 5 failed attempts"),
        ChoiceOption("After 10 failed attempts"),        ChoiceOption("After 15 failed attempts")
    )
    val wipeValues = listOf(0, 5, 10, 15)

    SettingsScaffold(title = section.title, onBack = onBack) {
        if (section == SecuritySection.UNLOCK) {
        SettingsSectionTitle("Password & unlock")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Key,
                tint = BrandBlue,
                title = "Change vault password",
                subtitle = "Re-wraps your vault key. Your recovery key stays valid.",
                onClick = { showChangePassword = true }
            )
            RowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.Fingerprint,
                tint = BrandViolet,
                title = "Biometric unlock",
                subtitle = if (biometricAvailable) {
                    "Use a hardware-backed Keystore key that requires a fresh authentication."
                } else {
                    "No compatible fingerprint or face unlock is enrolled."
                },
                checked = settings.biometricEnabled,
                enabled = biometricAvailable || settings.biometricEnabled,
                onCheckedChange = { enable ->
                    if (enable) {
                        runCatching {
                            biometricLauncher.launch(
                                android.content.Intent(context, BiometricAuthActivity::class.java)
                                    .putExtra(
                                        BiometricAuthActivity.EXTRA_MODE,
                                        BiometricAuthActivity.MODE_ENROLL
                                    )
                            )
                        }.onFailure {
                            android.widget.Toast.makeText(
                                context,
                                "Biometric unlock is unavailable.",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        app.session.disableBiometrics()
                        android.widget.Toast.makeText(
                            context,
                            "Biometric unlock disabled",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Lock,
                tint = BrandAmber,
                title = "Lock vault now",
                subtitle = "Clear the vault key from memory immediately.",
                onClick = { app.lockNow() }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Lock,
                tint = BrandBlue,
                title = "Auto-lock",
                subtitle = "How long Locker may stay unlocked in the background.",
                value = autoLockLabel(settings.autoLockSeconds),
                onClick = { showAutoLock = true }
            )
        }
        WhyNote(
            "Biometric unlock uses a hardware-backed Keystore key that needs a fresh authentication. Auto-lock clears the vault key from memory when Locker leaves the foreground.",
            modifier = Modifier.padding(top = 10.dp)
        )
        }

        if (section == SecuritySection.PRIVACY) {
            SettingsSectionTitle("Privacy")
            SettingsGroup {
                SettingRow(
                    icon = Icons.Rounded.Share,
                    tint = BrandBlue,
                    title = "Sharing",
                    subtitle = "Choose what happens to photo and video details when you share them.",
                    onClick = onOpenSharing
                )
                RowDivider()
                SettingRow(
                    icon = Icons.Rounded.Lock,
                    tint = BrandBlue,
                    title = "Autofill in other apps",
                    subtitle = "Let Locker fill saved logins while this vault is unlocked.",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                                    .setData(Uri.parse("package:${context.packageName}"))
                            )
                        }.onFailure {
                            android.widget.Toast.makeText(
                                context,
                                "Open Settings → Autofill to choose Locker",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
                RowDivider()
                SettingRow(
                    icon = Icons.Rounded.Lock,
                    tint = BrandAmber,
                    title = "Chrome autofill",
                    subtitle = when {
                        !chromeLoaded -> "Checking Chrome autofill setting."
                        chromeStatuses.isEmpty() -> "Chrome is not installed on this device."
                        chromeStatuses.any { it.state == ChromeAutofillState.USES_GOOGLE_MANAGER } ->
                            "Chrome is still using Google Password Manager. Tap here, then choose Autofill services > Autofill using another service and restart Chrome."
                        chromeStatuses.any { it.state == ChromeAutofillState.USES_ANDROID_AUTOFILL } &&
                            chromeStatuses.none { it.state == ChromeAutofillState.NOT_ANSWERED } ->
                            "Chrome is set to use Android autofill. Keep Locker selected in Android Settings > Autofill; Locker will appear in Chrome's autofill menu while this vault is unlocked."
                        else ->
                            "Chrome did not report its autofill setting. Update Chrome, or open Chrome > Settings > Autofill services > Autofill using another service, then restart Chrome."
                    },
                    onClick = {
                        val target = chromeStatuses.firstOrNull {
                            it.state == ChromeAutofillState.USES_GOOGLE_MANAGER
                        }?.packageName ?: chromeStatuses.firstOrNull()?.packageName
                        if (!ChromeAutofill.openSettings(context, target)) {
                            android.widget.Toast.makeText(
                                context,
                                "Open Chrome > Settings > Autofill services > Autofill using another service",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
                if (chromeLoaded && chromeStatuses.any {
                        it.state == ChromeAutofillState.USES_GOOGLE_MANAGER
                    }
                ) {
                    Text(
                        "Chrome keeps its own autofill switch. After choosing \"Autofill using another service\", restart Chrome, keep Locker selected in Android Settings > Autofill, and unlock the vault before filling a login.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                RowDivider()
                Text(
                    "Approved app associations",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "A package name that resembles a website is not proof that the app owns it. " +
                        "Approve a native app only after checking the site and the app, then " +
                        "Locker binds the association to that app's signing certificate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LockerTextField(
                    value = associationPackage,
                    onValueChange = { associationPackage = it },
                    placeholder = "com.example.app",
                    label = "Package name"
                )
                Spacer(Modifier.height(8.dp))
                LockerTextField(
                    value = associationWebsite,
                    onValueChange = { associationWebsite = it },
                    placeholder = "example.com",
                    label = "Website"
                )
                associationMessage?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                SettingRow(
                    icon = Icons.Rounded.Shield,
                    tint = BrandBlue,
                    title = "Approve this association",
                    subtitle = "Stores the app's current signing certificate fingerprint.",
                    onClick = {
                        val pkg = associationPackage.trim()
                        val website = associationWebsite.trim()
                        if (AutofillMatching.normalizeHost(website) == null) {
                            associationMessage = "Enter a valid website, for example example.com"
                            return@SettingRow
                        }
                        scope.launch {
                            val fingerprint = withContext(Dispatchers.IO) {
                                AppSigningIdentity.fingerprint(pkg, context.packageManager)
                            }
                            if (fingerprint == null) {
                                associationMessage = "App not found or signature unavailable"
                            } else {
                                app.preferences.setAutofillAssociationsJson(
                                    AutofillAssociations.upsert(
                                        app.preferences.settings.value.autofillAssociationsJson,
                                        pkg, website, fingerprint
                                    )
                                )
                                associationPackage = ""
                                associationWebsite = ""
                                associationMessage = "Approved for this signing certificate"
                            }
                        }
                    }
                )
                AutofillAssociations.parse(settings.autofillAssociationsJson).forEach { association ->
                    SettingRow(
                        icon = Icons.Rounded.Shield,
                        tint = BrandViolet,
                        title = association.packageName,
                        subtitle = "${association.website} · tap to remove",
                        onClick = {
                            app.preferences.setAutofillAssociationsJson(
                                AutofillAssociations.encode(
                                    AutofillAssociations.parse(
                                        app.preferences.settings.value.autofillAssociationsJson
                                    ).filterNot { it.packageName == association.packageName }
                                )
                            )
                            associationMessage = "Association removed"
                        }
                    )
                }
                RowDivider()
                SettingSwitchRow(
                    icon = Icons.Rounded.VisibilityOff,
                    tint = BrandCoral,
                    title = "Prevent screenshots",
                    subtitle = "Hide vault contents from screenshots and the recent-apps preview.",
                    checked = settings.blockScreenshots,
                    onCheckedChange = { app.preferences.setBlockScreenshots(it) }
                )
                RowDivider()
                SettingSwitchRow(
                    icon = Icons.Rounded.ContentCopy,
                    tint = BrandMint,
                    title = "Clear clipboard",
                    subtitle = "Remove copied passwords after a short delay.",
                    checked = settings.clipboardClearSeconds > 0,
                    onCheckedChange = { enabled ->
                        app.preferences.setClipboardClearSeconds(if (enabled) 30 else 0)
                    }
                )
                if (settings.clipboardClearSeconds > 0) {
                    RowDivider()
                    SettingRow(
                        icon = Icons.Rounded.ContentCopy,
                        tint = BrandMint,
                        title = "Clipboard timeout",
                        value = clipboardLabel(settings.clipboardClearSeconds),
                        onClick = { showClipboard = true }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            WhyNote(
                "On some Samsung phones with One UI, apps that block screenshots can briefly fade the keyboard area to black while you type. This is a device quirk — nothing is broken and the physical screen shows your input normally. If it bothers you, turn off Prevent screenshots while editing."
            )
        }

        if (section == SecuritySection.DECOY) {
        SettingsSectionTitle("Launcher disguise")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Shield,
                tint = BrandViolet,
                title = "Show as",
                subtitle = "The icon and name other people see in the app drawer.",
                value = DisguiseManager.labelFor(settings.disguiseMode),
                onClick = { showDisguise = true }
            )
            if (settings.disguiseMode != DisguiseManager.ID_NONE) {
                RowDivider()
                SettingRow(
                    icon = Icons.Rounded.Calculate,
                    tint = BrandBlue,
                    title = "Disguise passcode",
                    subtitle = "Used by Calculator, Notes, and Calendar. Long-press the title in Notes or Calendar.",
                    value = if (app.preferences.hasCustomCalculatorCode()) "Custom" else "1234",
                    onClick = {
                        calculatorCode = ""
                        showCalculatorCode = true
                    }
                )
            }
            if (settings.disguiseMode != DisguiseManager.ID_NONE) {
                RowDivider()
                SettingRow(
                    icon = Icons.Rounded.Refresh,
                    tint = BrandMint,
                    title = "Refresh launcher icon",
                    subtitle = "Use this if your launcher still shows the old icon or name.",
                    onClick = {
                        DisguiseManager.refresh(context, settings.disguiseMode, settings.appIconStyle)
                        android.widget.Toast.makeText(
                            context,
                            "Launcher refreshed — give it a few seconds",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        WhyNote(
            "A disguise swaps the icon and name everywhere on this phone. Only one icon shows at a time, and opening a disguise still lands on Locker's lock screen — your data stays encrypted. Use Refresh launcher icon if the old icon lingers."
        )

        SettingsSectionTitle("Duress")
        if (!app.isDecoyActive) {
            SettingsGroup {
                SettingRow(
                    icon = Icons.Rounded.Key,
                    tint = BrandCoral,
                    title = "Duress password",
                    subtitle = "Opens a separate decoy vault; the real vault stays intact.",
                    value = if (settings.duressVerifier.isNotBlank()) "On" else "Off",
                    onClick = {
                        duressPassword = ""
                        duressConfirm = ""
                        showDuress = true
                    }
                )
                if (settings.duressVerifier.isNotBlank()) {
                    RowDivider()
                    SettingRow(
                        icon = Icons.Rounded.Key,
                        tint = BrandMint,
                        title = "Remove duress password",
                        subtitle = "Deletes the decoy vault. Your real vault is unaffected.",
                        onClick = {
                            scope.launch {
                                app.clearDuressPassword()
                                android.widget.Toast.makeText(
                                    context,
                                    "Duress password removed",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            WhyNote(
                "The duress password opens a separate, harmless vault with example entries. Your real vault stays encrypted and untouched, and your normal password still opens it. The decoy has independent keys, database and files."
            )
        } else {
            InfoBanner(
                icon = Icons.Rounded.Shield,
                tint = BrandViolet,
                title = "This is the decoy vault",
                text = "Settings that could reveal or affect the real vault are hidden here. Use your normal password on the lock screen to return to the real vault."
            )
        }

        if (!app.isDecoyActive && !app.isHiddenActive) {
            SettingsSectionTitle("Hidden vault")
            SettingsGroup {
                SettingRow(
                    icon = Icons.Rounded.Key,
                    tint = BrandViolet,
                    title = "Hidden vault (travel mode)",
                    subtitle = "Opens a separate vault with its own password.",
                    value = if (settings.hiddenVerifier.isNotBlank()) "On" else "Off",
                    onClick = {
                        hiddenPassword = ""
                        hiddenConfirm = ""
                        showHidden = true
                    }
                )
                if (settings.hiddenVerifier.isNotBlank()) {
                    RowDivider()
                    SettingRow(
                        icon = Icons.Rounded.Key,
                        tint = BrandCoral,
                        title = "Remove hidden vault",
                        subtitle = "Deletes the hidden space. Your real vault is unaffected.",
                        onClick = {
                            removeHiddenConfirm = ""
                            scope.launch {
                                hiddenSummary = app.hiddenSpaceSummary()
                                showRemoveHidden = true
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            WhyNote(
                "The hidden password opens an independent vault with its own keys, database and files. The real vault stays locked and untouched, and nothing is shared between the two spaces."
            )
        }
        }

        if (section == SecuritySection.RECOVERY) {
        SettingsSectionTitle("Recovery key")
        WhyNote(
            "A recovery key was generated when this vault was created. It can unlock the vault if you forget your password. Keep your written copy somewhere safe."
        )
        Spacer(Modifier.height(10.dp))
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Key,
                tint = BrandAmber,
                title = "View recovery key",
                subtitle = "Reveal the encrypted copy stored inside this vault.",
                onClick = {
                    val master = runCatching { app.session.requireMasterKey() }.getOrNull()
                    if (master == null) {
                        android.widget.Toast.makeText(context, "Unlock the vault first", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        recoveryKeyText = try {
                            app.keyMaterialStore.recoveryCodeCopy(master)
                        } finally {
                            Crypto.wipe(master)
                        }
                        if (recoveryKeyText == null) {
                            android.widget.Toast.makeText(
                                context,
                                "No stored recovery key copy (older vault)",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            showRecoveryKey = true
                        }
                    }
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Key,
                tint = BrandCoral,
                title = "Rotate recovery key",
                subtitle = "Issue a new key and invalidate the old written copy.",
                onClick = {
                    val rotated = app.session.rotateRecoveryKey()
                    if (rotated == null) {
                        android.widget.Toast.makeText(
                            context,
                            "Could not rotate recovery key",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        recoveryKeyText = rotated
                        showRecoveryKey = true
                        android.widget.Toast.makeText(
                            context,
                            "New recovery key issued. The old key no longer works.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.NoteAdd,
                tint = BrandBlue,
                title = "Save recovery kit (PDF)",
                subtitle = "Print a one-page kit with the key and recovery instructions.",
                onClick = {
                    val master = runCatching { app.session.requireMasterKey() }.getOrNull()
                    if (master == null) {
                        android.widget.Toast.makeText(context, "Unlock the vault first", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        val code = try {
                            app.keyMaterialStore.recoveryCodeCopy(master)
                        } finally {
                            Crypto.wipe(master)
                        }
                        if (code == null) {
                            android.widget.Toast.makeText(
                                context,
                                "No stored recovery key copy (older vault)",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            recoveryKitCode = code
                            recoveryKitLauncher.launch("Locker-recovery-kit.pdf")
                        }
                    }
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Groups,
                tint = BrandMint,
                title = "Split recovery key (2-of-3)",
                subtitle = "Create three paper shares; any two reconstruct the recovery code.",
                onClick = onOpenRecoveryShares
            )
        }
        }

        if (section == SecuritySection.ADVANCED) {
            if (deviceRooted) {
                InfoBanner(
                    icon = Icons.Rounded.Warning,
                    tint = BrandCoral,
                    title = "Modified system detected",
                    text = "This phone looks rooted or is running a test build. Screenshot blocking and Keystore protections are weaker here, though vault encryption itself still applies."
                )
                Spacer(Modifier.height(12.dp))
            }
            SettingsSectionTitle("Intrusion protection")
            SettingsGroup {
                SettingRow(
                    icon = Icons.Rounded.Warning,
                    tint = BrandCoral,
                    title = "Erase vault after failed attempts",
                    subtitle = "Dangerous: this permanently wipes all data on this device.",
                    value = if (settings.wipeAfterAttempts == 0) "Off" else "${settings.wipeAfterAttempts} tries",
                    onClick = { showWipeAttempts = true }
                )
            }
            Spacer(Modifier.height(10.dp))
            WhyNote(
                "Failed-attempt wiping is off by default. If enabled, Locker erases this vault after the chosen number of wrong passwords. There is no undo."
            )

            if (!app.isDecoyActive) {
                SettingsSectionTitle("Danger zone")
                DangerZoneCard(
                    title = "Erase this vault",
                    description = "Permanently delete every item, file, collection, and key from this device. There is no undo and no cloud copy.",
                    actionLabel = "Erase vault",
                    onClick = { showWipeVault = true }
                )
            }
        }

        Spacer(Modifier.height(34.dp))
    }

    if (showChangePassword) {
        ChangePasswordDialog(onDismiss = { showChangePassword = false })
    }

    if (showAutoLock) {
        ChoiceDialog(
            title = "Auto-lock",
            options = autoLockOptions,
            selectedIndex = autoLockValues.indexOf(settings.autoLockSeconds).coerceAtLeast(0),
            onSelect = { index -> app.preferences.setAutoLockSeconds(autoLockValues[index]) },
            onDismiss = { showAutoLock = false }
        )
    }

    if (showClipboard) {
        ChoiceDialog(
            title = "Clear clipboard",
            options = clipboardOptions,
            selectedIndex = clipboardValues.indexOf(settings.clipboardClearSeconds).coerceAtLeast(0),
            onSelect = { index -> app.preferences.setClipboardClearSeconds(clipboardValues[index]) },
            onDismiss = { showClipboard = false }
        )
    }

    if (showDisguise) {
        ChoiceDialog(
            title = "Launcher disguise",
            options = disguiseOptions,
            selectedIndex = disguiseIds.indexOf(settings.disguiseMode).coerceAtLeast(0),
            onSelect = { index ->
                val id = disguiseIds[index]
                app.preferences.setDisguiseMode(id)
                DisguiseManager.apply(context, id, settings.appIconStyle)
            },
            onDismiss = { showDisguise = false }
        )
    }

    if (showCalculatorCode) {
        AlertDialog(
            onDismissRequest = { showCalculatorCode = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Disguise passcode") },
            text = {
                Column {
                    Text(
                        "Type this code in the calculator and press =, or long-press the title in Notes or Calendar, to reveal Locker's lock screen. Your vault password is still required afterwards.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    LockerTextField(
                        value = calculatorCode,
                        onValueChange = { calculatorCode = it.filter(Char::isDigit).take(8) },
                        placeholder = "4–8 digits",
                        label = "Passcode",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isSensitive = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (calculatorCode.length !in 4..8) {
                        android.widget.Toast.makeText(
                            context,
                            "Use 4–8 digits",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        app.preferences.setCalculatorCode(calculatorCode)
                        calculatorCode = ""
                        showCalculatorCode = false
                        android.widget.Toast.makeText(
                            context,
                            "Disguise passcode saved",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCalculatorCode = false }) { Text("Cancel") }
            }
        )
    }

    if (showDuress) {
        AlertDialog(
            onDismissRequest = { showDuress = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Set duress password") },
            text = {
                Column {
                    Text(
                        "Entering this password at the lock screen opens a separate decoy vault with harmless example entries. Your real vault is not erased, and your normal password still unlocks it. Resetting the duress password rebuilds the decoy's contents.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    LockerTextField(
                        value = duressPassword,
                        onValueChange = { duressPassword = it },
                        placeholder = "At least 10 characters",
                        label = "Duress password",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        isSensitive = true
                    )
                    Spacer(Modifier.height(12.dp))
                    LockerTextField(
                        value = duressConfirm,
                        onValueChange = { duressConfirm = it },
                        placeholder = "Repeat password",
                        label = "Confirm",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        isSensitive = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        duressPassword.length < 10 -> android.widget.Toast.makeText(
                            context,
                            "Use at least 10 characters",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        duressPassword != duressConfirm -> android.widget.Toast.makeText(
                            context,
                            "Passwords don't match",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        else -> {
                            showDuress = false
                            val value = duressPassword
                            duressPassword = ""
                            duressConfirm = ""
                            scope.launch {
                                val result = app.setDuressPassword(value.toCharArray())
                                android.widget.Toast.makeText(
                                    context,
                                    result.fold(
                                        { "Duress password set — decoy vault ready" },
                                        { it.message ?: "Could not set duress password" }
                                    ),
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }) { Text("Set password", color = BrandCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showDuress = false }) { Text("Cancel") }
            }
        )
    }

    if (showHidden) {
        AlertDialog(
            onDismissRequest = { showHidden = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Set hidden vault password") },
            text = {
                Column {
                    Text(
                        "Entering this password at the lock screen opens a separate encrypted vault. The real vault stays locked and untouched. The hidden vault has its own items, recovery key, and settings; nothing is shared. Setting the password again rebuilds it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    LockerTextField(
                        value = hiddenPassword,
                        onValueChange = { hiddenPassword = it },
                        placeholder = "At least 10 characters",
                        label = "Hidden password",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        isSensitive = true
                    )
                    Spacer(Modifier.height(12.dp))
                    LockerTextField(
                        value = hiddenConfirm,
                        onValueChange = { hiddenConfirm = it },
                        placeholder = "Repeat password",
                        label = "Confirm",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        isSensitive = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        hiddenPassword.length < 10 -> android.widget.Toast.makeText(
                            context,
                            "Use at least 10 characters",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        hiddenPassword != hiddenConfirm -> android.widget.Toast.makeText(
                            context,
                            "Passwords don't match",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        else -> {
                            showHidden = false
                            val value = hiddenPassword
                            hiddenPassword = ""
                            hiddenConfirm = ""
                            if (settings.hiddenVerifier.isNotBlank()) {
                                replaceHiddenConfirm = ""
                                scope.launch {
                                    hiddenSummary = app.hiddenSpaceSummary()
                                    pendingHiddenReplacePassword = value
                                    showReplaceHidden = true
                                }
                            } else {
                                scope.launch {
                                    val result = app.setHiddenPassword(value.toCharArray())
                                    android.widget.Toast.makeText(
                                        context,
                                        result.fold(
                                            { "Hidden vault ready" },
                                            { it.message ?: "Could not create the hidden vault" }
                                        ),
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    }
                }) { Text("Set password", color = BrandViolet) }
            },
            dismissButton = {
                TextButton(onClick = { showHidden = false }) { Text("Cancel") }
            }
        )
    }

    if (showRemoveHidden) {
        AlertDialog(
            onDismissRequest = { showRemoveHidden = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Remove hidden vault?") },
            text = {
                Column {
                    Text(
                        "This permanently erases the hidden vault and its ${hiddenSummary.items} items with ${hiddenSummary.files} encrypted files. Your real vault is unaffected. This cannot be undone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    LockerTextField(
                        value = removeHiddenConfirm,
                        onValueChange = { removeHiddenConfirm = it },
                        placeholder = "Type REMOVE to confirm",
                        label = "Confirmation"
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = removeHiddenConfirm.trim().equals("REMOVE", ignoreCase = true),
                    onClick = {
                        showRemoveHidden = false
                        scope.launch {
                            val result = app.clearHiddenPassword(confirmed = true)
                            android.widget.Toast.makeText(
                                context,
                                result.fold(
                                    { "Hidden vault removed" },
                                    { it.message ?: "Could not remove the hidden vault" }
                                ),
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                ) { Text("Remove hidden vault", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveHidden = false }) { Text("Cancel") }
            }
        )
    }

    if (showReplaceHidden) {
        AlertDialog(
            onDismissRequest = {
                showReplaceHidden = false
                pendingHiddenReplacePassword = null
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Replace hidden vault?") },
            text = {
                Column {
                    Text(
                        "Setting a new password rebuilds the hidden vault and permanently erases its current ${hiddenSummary.items} items and ${hiddenSummary.files} encrypted files. Type REPLACE to confirm.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    LockerTextField(
                        value = replaceHiddenConfirm,
                        onValueChange = { replaceHiddenConfirm = it },
                        placeholder = "Type REPLACE to confirm",
                        label = "Confirmation"
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = replaceHiddenConfirm.trim().equals("REPLACE", ignoreCase = true) &&
                        pendingHiddenReplacePassword != null,
                    onClick = {
                        showReplaceHidden = false
                        val value = pendingHiddenReplacePassword.orEmpty()
                        pendingHiddenReplacePassword = null
                        replaceHiddenConfirm = ""
                        scope.launch {
                            val result = app.setHiddenPassword(
                                value.toCharArray(),
                                confirmedReplace = true
                            )
                            android.widget.Toast.makeText(
                                context,
                                result.fold(
                                    { "Hidden vault ready" },
                                    { it.message ?: "Could not create the hidden vault" }
                                ),
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                ) { Text("Replace hidden vault", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showReplaceHidden = false
                    pendingHiddenReplacePassword = null
                    replaceHiddenConfirm = ""
                }) { Text("Cancel") }
            }
        )
    }

    if (showWipeAttempts) {
        ChoiceDialog(
            title = "Erase after failed attempts",
            options = wipeOptions,
            selectedIndex = wipeValues.indexOf(settings.wipeAfterAttempts).coerceAtLeast(0),
            onSelect = { index -> app.preferences.setWipeAfterAttempts(wipeValues[index]) },
            onDismiss = { showWipeAttempts = false }
        )
    }

    if (showWipeVault) {
        WipeVaultDialog(onDismiss = { showWipeVault = false })
    }

    if (showRecoveryKey && recoveryKeyText != null) {
        RecoveryKeyDialog(
            code = recoveryKeyText.orEmpty(),
            onDismiss = { showRecoveryKey = false }
        )
    }
}

@Composable
private fun RecoveryKeyDialog(code: String, onDismiss: () -> Unit) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val cleaned = RecoveryCodeFormat.normalize(code)
    val formatted = remember(code) { RecoveryCodeFormat.display(code) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        icon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = BrandAmber) },
        title = { Text("Your recovery key", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column {
                Text(
                    "Keep this out of screenshots and cloud notes. Anyone with this key can unlock the vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Text(
                        formatted,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            letterSpacing = 0.6.sp,
                            lineHeight = 24.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                app.secureClipboard.copy(
                    label = "Locker recovery key",
                    value = cleaned,
                    clearAfterSeconds = 120
                )
                android.widget.Toast.makeText(context, "Recovery key copied", android.widget.Toast.LENGTH_SHORT).show()
            }) {
                Text("Copy")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private fun autoLockLabel(seconds: Int): String = when (seconds) {
    0 -> "Immediately"
    30 -> "30 seconds"
    60 -> "1 minute"
    300 -> "5 minutes"
    900 -> "15 minutes"
    else -> "${seconds}s"
}

private fun clipboardLabel(seconds: Int): String = when (seconds) {
    0 -> "Never"
    15 -> "15 seconds"
    30 -> "30 seconds"
    60 -> "1 minute"
    120 -> "2 minutes"
    else -> "${seconds}s"
}

@Composable
private fun ChangePasswordDialog(onDismiss: () -> Unit) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val recoveryMode = settings.recoveryUsed
    var current by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val valid = (recoveryMode || current.isNotBlank()) &&
        newPassword.length >= 10 && newPassword == confirm

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                if (recoveryMode) "Set a new password" else "Change password",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    if (recoveryMode) {
                        "You recovered access with your recovery key. Set a new vault password now; your recovery key remains valid."
                    } else {
                        "Your items stay exactly the same. Only the key that wraps your vault changes."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                if (!recoveryMode) {
                    LockerTextField(
                        value = current,
                        onValueChange = { current = it; error = null },
                        placeholder = "Current password",
                        label = "Current password",
                        required = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        isSensitive = true
                    )
                    Spacer(Modifier.height(14.dp))
                }
                LockerTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it; error = null },
                    placeholder = "At least 10 characters",
                    label = "New password",
                    required = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                    isSensitive = true,
                    trailingContent = {
                        androidx.compose.material3.IconButton(onClick = { reveal = !reveal }) {
                            Icon(
                                if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle password visibility",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
                Spacer(Modifier.height(14.dp))
                LockerTextField(
                    value = confirm,
                    onValueChange = { confirm = it; error = null },
                    placeholder = "Repeat new password",
                    label = "Confirm new password",
                    required = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    visualTransformation = PasswordVisualTransformation(),
                    isSensitive = true
                )
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        error ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !loading,
                onClick = {
                    loading = true
                    error = null
                    scope.launch {
                        if (!recoveryMode) {
                            val master = runCatching { app.session.requireMasterKey() }.getOrNull()
                            if (master == null) {
                                loading = false
                                error = "The vault locked. Unlock it and try again."
                                return@launch
                            }
                            val verified = try {
                                withContext(Dispatchers.Default) {
                                    app.keyMaterialStore.verifyPassword(
                                        current.toCharArray(),
                                        master
                                    )
                                }
                            } finally {
                                Crypto.wipe(master)
                            }
                            if (!verified) {
                                loading = false
                                error = "The current password is incorrect."
                                return@launch
                            }
                        }
                        val result = app.session.changePassword(newPassword.toCharArray())
                        loading = false
                        when (result) {
                            is UnlockResult.Success -> {
                                if (!app.isDecoyActive && !app.isHiddenActive) {
                                    app.preferences.clearTrialState()
                                }
                                android.widget.Toast.makeText(
                                    context,
                                    "Password changed",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                                onDismiss()
                            }
                            is UnlockResult.Failure -> {
                                error = result.message
                            }
                            else -> error = "Could not change password"
                        }
                    }
                }
            ) {
                if (loading) CircularProgressIndicator(
                    modifier = Modifier.height(18.dp).padding(horizontal = 10.dp),
                    strokeWidth = 2.dp
                ) else Text("Change")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !loading) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun WipeVaultDialog(onDismiss: () -> Unit) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmation by remember { mutableStateOf("") }
    var wiping by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!wiping) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                "Erase this vault?",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Column {
                Text(
                    "Every encrypted item, file, collection, and key will be destroyed immediately. There is no backup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                LockerTextField(
                    value = confirmation,
                    onValueChange = { confirmation = it },
                    placeholder = "Type ERASE to confirm",
                    label = "Confirmation"
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = confirmation.trim() == "ERASE" && !wiping,
                onClick = {
                    wiping = true
                    scope.launch {
                        android.widget.Toast.makeText(
                            context,
                            "Vault erased",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        app.wipeVault()
                    }
                }
            ) {
                Text("Erase everything", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !wiping) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
