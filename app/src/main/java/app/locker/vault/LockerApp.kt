package app.locker.vault

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.locker.vault.core.AppPreferences
import app.locker.vault.core.AutoBackupRunner
import app.locker.vault.core.BiometricKeyStore
import app.locker.vault.core.Crypto
import app.locker.vault.core.CrashReporter
import app.locker.vault.core.DisguiseManager
import app.locker.vault.core.KeyMaterialStore
import app.locker.vault.core.PlaybackMemory
import app.locker.vault.core.QuietUnlockResult
import app.locker.vault.core.SecureClipboard
import app.locker.vault.core.SessionManager
import app.locker.vault.core.SessionState
import app.locker.vault.core.TamperGuard
import app.locker.vault.core.UnlockResult
import app.locker.vault.core.VoiceRecordingController
import app.locker.vault.data.BackupManager
import app.locker.vault.data.EncryptedFileStore
import app.locker.vault.data.RestoreCoordinator
import app.locker.vault.data.TrialContent
import app.locker.vault.data.VaultDb
import app.locker.vault.data.VaultRepository
import app.locker.vault.data.VaultType
import app.locker.vault.ui.components.ThumbnailCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One independent vault: its own wrapped keys, database, and encrypted files. The main
 * space is the user's real vault; the decoy space is a separate, harmless vault opened by
 * the duress password. Neither can decrypt the other.
 */
class VaultSpace(
    context: Context,
    val id: String,
    private val preferences: AppPreferences,
    val biometricKeyStore: BiometricKeyStore,
    scope: CoroutineScope,
    private val secureClipboard: SecureClipboard,
    prefsName: String,
    dbName: String,
    dirName: String
) {
    private val appContext = context.applicationContext
    val keyMaterialStore = KeyMaterialStore(appContext, prefsName)
    val fileStore = EncryptedFileStore(appContext, dirName)
    val database = VaultDb(appContext, dbName)
    private val tamperGuard = TamperGuard(appContext, dbName)
    val session = SessionManager(
        preferences = preferences,
        keyMaterialStore = keyMaterialStore,
        biometricKeyStore = biometricKeyStore,
        fileStore = fileStore,
        scope = scope,
        failureScope = id
    )
    val repository = VaultRepository(
        context = appContext,
        db = database,
        files = fileStore,
        session = session,
        preferences = preferences
    )
    /** One restore, backup or wipe per space at a time. */
    val restoreMutex = Mutex()

    val backupManager = BackupManager(
        context = appContext,
        db = database,
        files = fileStore,
        repository = repository,
        session = session,
        preferences = preferences,
        operationMutex = restoreMutex
    )
    val autoBackup = AutoBackupRunner(
        context = appContext,
        preferences = preferences,
        backupManager = backupManager,
        session = session
    )

    val restoreCoordinator = RestoreCoordinator(
        context = appContext,
        spaceId = id,
        db = database,
        files = fileStore,
        repository = repository,
        session = session,
        keyMaterialStore = keyMaterialStore,
        preferences = preferences,
        operationMutex = restoreMutex
    )

    /**
     * Collection ids unlocked for this session only. Never persisted: locking the vault wipes
     * the set, so reopening the app always starts with every locked collection sealed.
     */
    val unlockedCollections = MutableStateFlow<Set<String>>(emptySet())

    fun unlockCollection(collectionId: String) {
        unlockedCollections.value = unlockedCollections.value + collectionId
    }

    fun sealCollection(collectionId: String) {
        unlockedCollections.value = unlockedCollections.value - collectionId
    }

    init {
        session.onVaultCreated = { repository.seedDefaults() }
        session.onLocked = {
            unlockedCollections.value = emptySet()
            repository.clearInMemory()
            ThumbnailCache.clear()
            secureClipboard.clear()
            scope.launch(Dispatchers.IO) {
                runCatching { tamperGuard.record(database) }
            }
        }
        session.onUnlocked = {
            scope.launch(Dispatchers.IO) {
                val intact = runCatching { tamperGuard.verify(database) }.getOrDefault(true)
                if (!intact) preferences.setTamperDetected(true)
            }
        }
    }

    suspend fun wipeData() {
        repository.wipeAllData()
        keyMaterialStore.wipe()
        fileStore.wipeAll()
        tamperGuard.reset()
        session.resetToSetup()
    }

    suspend fun wipeContentsForSetup() {
        repository.wipeAllData()
        keyMaterialStore.wipe()
        fileStore.wipeAll()
        tamperGuard.reset()
    }

    fun lockIfUnlocked() {
        if (session.state.value == SessionState.UNLOCKED) session.lock()
    }
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val preferences = AppPreferences(appContext)
    val biometricKeyStore = BiometricKeyStore(appContext)
    val secureClipboard = SecureClipboard(appContext, appScope)
    val playback = PlaybackMemory(appContext)
    val voiceRecording = VoiceRecordingController(appContext)

    /** Content sent to Locker through the Android share sheet, waiting for the UI. */
    val pendingShare = MutableStateFlow<app.locker.vault.core.SharedContent?>(null)

    /** URIs handed from the share sheet to the multi-file import screen. */
    val pendingImport = MutableStateFlow<List<android.net.Uri>>(emptyList())

    /** A shortcut route to open once the vault is unlocked. */
    val pendingRoute = MutableStateFlow<String?>(null)

    /** A search query handed to the home screen (smart folders). */
    val pendingSearch = MutableStateFlow<String?>(null)

    val mainSpace: VaultSpace = createSpace(
        MAIN_ID,
        MAIN_KEY_PREFS,
        "vault.db",
        "vault"
    )
    private var decoySpace: VaultSpace? = null
    private var hiddenSpace: VaultSpace? = null

    private val _activeSpace = MutableStateFlow(mainSpace)
    val activeSpace: StateFlow<VaultSpace> = _activeSpace.asStateFlow()
    val isDecoyActive: Boolean get() = _activeSpace.value.id == DECOY_ID
    val isHiddenActive: Boolean get() = _activeSpace.value.id == HIDDEN_ID

    /** True while the sample-only trial is still protected by the public demonstration password. */
    val isSampleOnly: Boolean
        get() = !isDecoyActive && !isHiddenActive &&
            preferences.settings.value.trialVault && preferences.settings.value.trialSampleOnly

    // The UI reads these delegates, so every screen follows the active space.
    val session: SessionManager get() = _activeSpace.value.session
    val keyMaterialStore: KeyMaterialStore get() = _activeSpace.value.keyMaterialStore
    val fileStore: EncryptedFileStore get() = _activeSpace.value.fileStore
    val database: VaultDb get() = _activeSpace.value.database
    val repository: VaultRepository get() = _activeSpace.value.repository
    val backupManager: BackupManager get() = _activeSpace.value.backupManager
    val autoBackup: AutoBackupRunner get() = _activeSpace.value.autoBackup
    val restoreCoordinator: RestoreCoordinator get() = _activeSpace.value.restoreCoordinator

    /** Session-scoped unlock set for locked collections; see [CollectionLocks]. */
    val unlockedCollections: StateFlow<Set<String>>
        get() = _activeSpace.value.unlockedCollections

    fun unlockCollection(collectionId: String) {
        _activeSpace.value.unlockCollection(collectionId)
    }

    fun sealCollection(collectionId: String) {
        _activeSpace.value.sealCollection(collectionId)
    }

    private val startupRecoveryMutex = Mutex()

    init {
        mainSpace.session.onWipeRequired = { wipeVault() }
        // A restore can be interrupted by process death. Finish or reverse it before any
        // screen reads vault data; the main space is the only one that accepts restores.
        appScope.launch(Dispatchers.IO) {
            clearSensitiveCaches()
            recoverMainVault()
        }
    }

    val vaultRecoveryState get() = mainSpace.restoreCoordinator.recoveryState

    fun retryVaultRecovery() {
        appScope.launch(Dispatchers.IO) { recoverMainVault() }
    }

    private suspend fun recoverMainVault() = startupRecoveryMutex.withLock {
        val restored = mainSpace.restoreMutex.withLock {
            mainSpace.restoreCoordinator.recoverIfNeeded(markReady = false).isSuccess
        }
        if (!restored) return@withLock
        // This can trigger a wipe, which acquires restoreMutex itself. Keep the startup gate
        // closed, but release restoreMutex before applying the interrupted lockout attempt.
        if (preferences.pendingMainAttempt()) {
            mainSpace.session.registerQuietFailure { preferences.setPendingMainAttempt(false) }
        }
        mainSpace.restoreCoordinator.markRecoveryReady()
    }

    private fun createSpace(
        id: String,
        prefsName: String,
        dbName: String,
        dirName: String
    ): VaultSpace {
        val space = VaultSpace(
            context = appContext,
            id = id,
            preferences = preferences,
            biometricKeyStore = biometricKeyStore,
            scope = appScope,
            secureClipboard = secureClipboard,
            prefsName = prefsName,
            dbName = dbName,
            dirName = dirName
        )
        if (id == DECOY_ID) {
            space.session.onWipeRequired = {
                space.wipeData()
                if (isDecoyActive) {
                    _activeSpace.value = mainSpace
                }
            }
        }
        if (id == HIDDEN_ID) {
            space.session.onWipeRequired = {
                space.wipeData()
                preferences.clearHiddenCredentials()
                if (isHiddenActive) {
                    _activeSpace.value = mainSpace
                }
            }
        }
        return space
    }

    private fun ensureDecoySpace(): VaultSpace =
        decoySpace ?: createSpace(
            DECOY_ID,
            DECOY_KEY_PREFS,
            "vault_decoy.db",
            "vault_decoy"
        ).also { decoySpace = it }

    private fun ensureHiddenSpace(): VaultSpace =
        hiddenSpace ?: createSpace(
            HIDDEN_ID,
            HIDDEN_KEY_PREFS,
            "vault_hidden.db",
            "vault_hidden"
        ).apply {
            session.onPasswordChanged = { salt, verifier ->
                preferences.setHiddenCredentials(salt, verifier)
                preferences.setHiddenFastVerifier(true)
            }
        }.also { hiddenSpace = it }

    /**
     * Tries the real vault first, then the independent decoy vault. The decoy can also be
     * opened when its in-app password was changed away from the configured duress password.
     */
    suspend fun unlockWithPassword(password: CharArray): UnlockResult =
        withContext(Dispatchers.Default) {
            val main = mainSpace
            val duressConfigured = preferences.settings.value.duressVerifier.isNotBlank()
            val hiddenConfigured = preferences.settings.value.hiddenVerifier.isNotBlank()
            val decoy = if (duressConfigured || decoySpace != null) ensureDecoySpace() else null
            val hidden = if (hiddenConfigured || hiddenSpace != null) ensureHiddenSpace() else null

            if (!isDecoyActive && !isHiddenActive) {
                if (duressConfigured &&
                    main.session.matchesDuressPassword(password.copyOf()) &&
                    decoy != null
                ) {
                    if (!decoy.keyMaterialStore.hasVault()) {
                        createDecoyVault(decoy, password.copyOf())
                    }
                    val decoyAttempt = decoy.session.unlockWithPassword(password.copyOf())
                    if (decoyAttempt is UnlockResult.Success) {
                        switchTo(decoy)
                        password.fill('\u0000')
                        return@withContext UnlockResult.DuressUnlocked
                    }
                }

                if (hiddenConfigured &&
                    matchesHiddenPassword(password) &&
                    hidden != null
                ) {
                    if (!hidden.keyMaterialStore.hasVault()) {
                        createHiddenVault(hidden, password.copyOf())
                    }
                    val hiddenAttempt = hidden.session.unlockWithPassword(password.copyOf())
                    password.fill('\u0000')
                    return@withContext when (hiddenAttempt) {
                        is UnlockResult.Success -> {
                            switchTo(hidden)
                            UnlockResult.HiddenUnlocked
                        }
                        is UnlockResult.Failure -> hiddenAttempt
                        else -> UnlockResult.WrongCredentials
                    }
                }
            }

            if (isDecoyActive) {
                // The real password still opens the real vault from the decoy lock screen.
                // Persist the attempt before testing it so a kill during the handoff cannot
                // erase the rejection; a space that accepts it clears the flag without charge.
                preferences.setPendingMainAttempt(true)
                when (main.session.tryUnlockQuiet(password.copyOf(), countFailure = false)) {
                    QuietUnlockResult.Accepted -> {
                        preferences.setPendingMainAttempt(false)
                        switchTo(main)
                        password.fill('\u0000')
                        return@withContext UnlockResult.Success
                    }
                    QuietUnlockResult.Invalidated -> {
                        preferences.setPendingMainAttempt(false)
                        password.fill('\u0000')
                        return@withContext UnlockResult.LockedDuringUnlock
                    }
                    QuietUnlockResult.Rejected -> Unit
                }
                val decoyAttempt = decoy?.session?.unlockWithPassword(password.copyOf())
                password.fill('\u0000')
                // Only a real rejection spends a main attempt. An invalidated unlock is not
                // a wrong guess and must not authorise the destructive main policy.
                if (decoyAttempt !is UnlockResult.Success &&
                    decoyAttempt !is UnlockResult.LockedDuringUnlock
                ) {
                    // The marker is consumed inside the lock, before the counter commits.
                    main.session.registerQuietFailure { preferences.setPendingMainAttempt(false) }
                } else {
                    preferences.setPendingMainAttempt(false)
                }
                return@withContext when (decoyAttempt) {
                    is UnlockResult.Failure -> decoyAttempt
                    UnlockResult.LockedDuringUnlock -> decoyAttempt
                    else -> UnlockResult.WrongCredentials
                }
            }

            if (isHiddenActive) {
                preferences.setPendingMainAttempt(true)
                when (main.session.tryUnlockQuiet(password.copyOf(), countFailure = false)) {
                    QuietUnlockResult.Accepted -> {
                        preferences.setPendingMainAttempt(false)
                        switchTo(main)
                        password.fill('\u0000')
                        return@withContext UnlockResult.Success
                    }
                    QuietUnlockResult.Invalidated -> {
                        preferences.setPendingMainAttempt(false)
                        password.fill('\u0000')
                        return@withContext UnlockResult.LockedDuringUnlock
                    }
                    QuietUnlockResult.Rejected -> Unit
                }
                val hiddenAttempt = hidden?.session?.unlockWithPassword(password.copyOf())
                password.fill('\u0000')
                if (hiddenAttempt !is UnlockResult.Success &&
                    hiddenAttempt !is UnlockResult.LockedDuringUnlock
                ) {
                    main.session.registerQuietFailure { preferences.setPendingMainAttempt(false) }
                } else {
                    preferences.setPendingMainAttempt(false)
                }
                return@withContext when (hiddenAttempt) {
                    is UnlockResult.Failure -> hiddenAttempt
                    UnlockResult.LockedDuringUnlock -> hiddenAttempt
                    else -> UnlockResult.WrongCredentials
                }
            }

            val mainAttempt = main.session.unlockWithPassword(password.copyOf())
            if (mainAttempt is UnlockResult.Success) {
                switchTo(main)
                password.fill('\u0000')
                return@withContext mainAttempt
            }

            if (decoy != null && decoy.keyMaterialStore.hasVault()) {
                // A decoy password changed inside the decoy vault still opens it.
                val decoyAttempt = decoy.session.unlockWithPassword(password.copyOf())
                if (decoyAttempt is UnlockResult.Success) {
                    switchTo(decoy)
                    password.fill('\u0000')
                    return@withContext UnlockResult.DuressUnlocked
                }
            }

            password.fill('\u0000')
            mainAttempt
        }

    private fun matchesHiddenPassword(password: CharArray): Boolean {
        val settings = preferences.settings.value
        if (settings.hiddenVerifier.isBlank() || settings.hiddenSalt.isBlank()) return false
        val salt = Crypto.b64decode(settings.hiddenSalt) ?: return false
        val expected = Crypto.b64decode(settings.hiddenVerifier) ?: return false
        return try {
            if (settings.hiddenFastVerifier) {
                val actual = Crypto.sha256(
                    salt + password.concatToString().toByteArray(Charsets.UTF_8)
                )
                try {
                    // Constant-time: contentEquals short-circuits on the first differing byte.
                    java.security.MessageDigest.isEqual(actual, expected)
                } finally {
                    Crypto.wipe(actual)
                }
            } else {
                val key = Crypto.deriveKey(password, salt, Crypto.currentKdfParams)
                val actual = try {
                    Crypto.sha256(key)
                } finally {
                    Crypto.wipe(key)
                }
                try {
                    java.security.MessageDigest.isEqual(actual, expected)
                } finally {
                    Crypto.wipe(actual)
                }
            }
        } catch (_: Exception) {
            false
        } finally {
            Crypto.wipe(expected)
        }
    }

    private fun switchTo(space: VaultSpace) {
        listOfNotNull(mainSpace, decoySpace, hiddenSpace).forEach { candidate ->
            if (candidate !== space) candidate.lockIfUnlocked()
        }
        _activeSpace.value = space
    }

    private suspend fun createDecoyVault(space: VaultSpace, password: CharArray): Boolean =
        runCatching {
            space.wipeContentsForSetup()
            val created = space.session.createVault(password)
            if (created !is UnlockResult.Success) error("Could not create the decoy vault")
            seedDecoyVault(space.repository)
            space.repository.clearInMemory()
            space.session.forceLocked()
            true
        }.getOrDefault(false).also { password.fill('\u0000') }

    /** Creates an empty hidden vault; the user fills it while it is the active space. */
    private suspend fun createHiddenVault(space: VaultSpace, password: CharArray): Boolean =
        runCatching {
            space.wipeContentsForSetup()
            val created = space.session.createVault(password)
            if (created !is UnlockResult.Success) error("Could not create the hidden vault")
            space.repository.clearInMemory()
            space.session.forceLocked()
            true
        }.getOrDefault(false).also { password.fill('\u0000') }

    /** Configures (or rotates) the duress password and rebuilds the decoy vault. */
    suspend fun setDuressPassword(password: CharArray): Result<Unit> =
        withContext(Dispatchers.Default) {
            runCatching {
                require(!isDecoyActive) { "Switch to the main vault first" }
                require(mainSpace.session.masterKeyOrNull() != null) { "Unlock the vault first" }
                if (password.size < 10) {
                    error("Use at least 10 characters for the duress password")
                }
                val master = mainSpace.session.masterKeyOrNull()
                    ?: error("Unlock the vault first")
                val candidate = password.copyOf()
                val sameAsVault = try {
                    mainSpace.keyMaterialStore.verifyPassword(candidate, master)
                } finally {
                    Crypto.wipe(master)
                    candidate.fill('\u0000')
                }
                if (sameAsVault) {
                    error("Choose a duress password that differs from your vault password")
                }
                val decoy = ensureDecoySpace()
                if (!createDecoyVault(decoy, password.copyOf())) {
                    error("Could not create the decoy vault")
                }
                val salt = Crypto.randomBytes(16)
                val digest = Crypto.sha256(
                    salt + password.concatToString().toByteArray(Charsets.UTF_8)
                )
                preferences.setDuressCredentials(
                    Crypto.b64encode(salt),
                    Crypto.b64encode(digest)
                )
                preferences.setDuressFastVerifier(true)
                Crypto.wipe(digest)
            }.also { password.fill('\u0000') }
        }

    suspend fun clearDuressPassword(): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            require(!isDecoyActive) { "Switch to the main vault first" }
            decoySpace?.wipeData()
            decoySpace = null
            preferences.clearDuressCredentials()
        }
    }

    /** Creates or replaces a separate hidden vault, unlocked by its own password. */
    suspend fun setHiddenPassword(password: CharArray): Result<Unit> =
        withContext(Dispatchers.Default) {
            runCatching {
                require(!isDecoyActive && !isHiddenActive) { "Switch to the main vault first" }
                require(mainSpace.session.masterKeyOrNull() != null) { "Unlock the vault first" }
                if (password.size < 10) {
                    error("Use at least 10 characters for the hidden password")
                }
                val master = mainSpace.session.masterKeyOrNull()
                    ?: error("Unlock the vault first")
                val sameAsVault = try {
                    mainSpace.keyMaterialStore.verifyPassword(password, master)
                } finally {
                    Crypto.wipe(master)
                }
                if (sameAsVault) {
                    error("Choose a hidden password that differs from your vault password")
                }
                if (mainSpace.session.matchesDuressPassword(password.copyOf())) {
                    error("Choose a hidden password that differs from the duress password")
                }
                val hidden = ensureHiddenSpace()
                if (!createHiddenVault(hidden, password.copyOf())) {
                    error("Could not create the hidden vault")
                }
                val salt = Crypto.randomBytes(16)
                val digest = Crypto.sha256(
                    salt + password.concatToString().toByteArray(Charsets.UTF_8)
                )
                preferences.setHiddenCredentials(
                    Crypto.b64encode(salt),
                    Crypto.b64encode(digest)
                )
                preferences.setHiddenFastVerifier(true)
                Crypto.wipe(digest)
            }.also { password.fill('\u0000') }
        }

    suspend fun clearHiddenPassword(): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            require(!isDecoyActive && !isHiddenActive) { "Switch to the main vault first" }
            hiddenSpace?.wipeData()
            hiddenSpace = null
            preferences.clearHiddenCredentials()
        }
    }

    /** Full wipe: every configured space (loaded or not), biometric key, preferences, and memory. */
    suspend fun wipeVault() = mainSpace.restoreMutex.withLock {
        mainSpace.wipeData()
        // A fresh process can unlock main directly by biometrics or recovery, leaving the
        // alternate spaces unloaded. A full wipe must still erase their persisted data, so
        // enumerate the configured targets instead of only the objects already in memory.
        // Never let a failure to construct an alternate space abort the rest of the wipe.
        runCatching {
            if (preferences.settings.value.duressVerifier.isNotBlank() ||
                KeyMaterialStore(appContext, DECOY_KEY_PREFS).hasVault()
            ) {
                (decoySpace ?: ensureDecoySpace()).wipeData()
            }
        }
        runCatching {
            if (preferences.settings.value.hiddenVerifier.isNotBlank() ||
                KeyMaterialStore(appContext, HIDDEN_KEY_PREFS).hasVault()
            ) {
                (hiddenSpace ?: ensureHiddenSpace()).wipeData()
            }
        }
        decoySpace = null
        hiddenSpace = null
        biometricKeyStore.deleteKey()
        preferences.reset()
        playback.clearAll()
        _activeSpace.value = mainSpace
    }

    fun clearSensitiveCaches() {
        runCatching { mainSpace.fileStore.clearSensitiveCaches() }
        runCatching { decoySpace?.fileStore?.clearSensitiveCaches() }
        runCatching { hiddenSpace?.fileStore?.clearSensitiveCaches() }
    }

    /**
     * Seed a just-created trial vault with clearly tagged sample items. The trial uses a public
     * password, so the content is invented, backdated, and tagged [TrialContent.TAG].
     */
    suspend fun seedTrialContent() {
        val repository = mainSpace.repository
        repository.refresh()
        if (repository.items.value.any { TrialContent.TAG in it.tags }) return
        val day = 24 * 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        TrialContent.samples.forEach { sample ->
            val created = now - sample.daysAgo * day
            repository.createTextItem(
                type = sample.type,
                title = sample.title,
                body = sample.body,
                username = sample.username,
                password = sample.password,
                location = sample.location,
                website = sample.website,
                fields = sample.fields,
                tags = listOf(TrialContent.TAG),
                createdAt = created,
                updatedAt = created
            )
        }
    }

    /** Harmless, lived-in starter content for a freshly created decoy vault. */
    private suspend fun seedDecoyVault(repository: VaultRepository) {
        val day = 24 * 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        repository.createTextItem(
            type = VaultType.NOTE,
            title = "Grocery list",
            body = "Milk\nEggs\nBread\nCoffee beans\nLaundry detergent",
            createdAt = now - 2 * day,
            updatedAt = now - 2 * day
        )
        repository.createTextItem(
            type = VaultType.NOTE,
            title = "Warranty receipts",
            body = "Laptop — bought last spring, 2-year cover\nHeadphones — 1-year cover\nKeep receipts in the desk drawer.",
            createdAt = now - 150 * day,
            updatedAt = now - 140 * day
        )
        repository.createTextItem(
            type = VaultType.SECRET,
            title = "Home Wi-Fi",
            username = "home",
            password = "sunflower-2021",
            website = "192.168.1.1",
            createdAt = now - 240 * day,
            updatedAt = now - 240 * day
        )
        repository.createTextItem(
            type = VaultType.SECRET,
            title = "Streaming subscription",
            username = "family@example.com",
            password = "MovieNight!24",
            website = "https://stream.example.com",
            createdAt = now - 95 * day,
            updatedAt = now - 95 * day
        )
        repository.createTextItem(
            type = VaultType.THING,
            title = "Gym membership",
            location = "Wallet",
            body = "Renews in March. Locker key tag is in the front pocket.",
            fields = listOf(
                app.locker.vault.data.CustomField("Member number", "G-20418"),
                app.locker.vault.data.CustomField("Renews", "March")
            ),
            createdAt = now - 180 * day,
            updatedAt = now - 180 * day
        )
        repository.createTextItem(
            type = VaultType.THING,
            title = "Passport",
            location = "Bedroom safe",
            body = "Keep the physical document in the safe with the travel folder.",
            fields = listOf(
                app.locker.vault.data.CustomField("Expires", "2031"),
                app.locker.vault.data.CustomField("Number", "P-882103")
            ),
            createdAt = now - 420 * day,
            updatedAt = now - 420 * day
        )
        repository.createTextItem(
            type = VaultType.THING,
            title = "Car insurance",
            location = "Glove box",
            body = "Policy and roadside assistance number.",
            fields = listOf(
                app.locker.vault.data.CustomField("Policy", "CI-55219"),
                app.locker.vault.data.CustomField("Roadside", "1800-555-0142")
            ),
            createdAt = now - 120 * day,
            updatedAt = now - 120 * day
        )
        repository.createTextItem(
            type = VaultType.NOTE,
            title = "Travel plans",
            body = "Long weekend in September.\nBook the train by August.\nWater the plants before leaving.",
            createdAt = now - 28 * day,
            updatedAt = now - 28 * day
        )
    }

    /**
     * Called by the autofill unlock activity after the real vault key has been verified. It
     * guarantees datasets are built from the main vault, never from a decoy or hidden space.
     */
    fun activateMainAfterUnlock() {
        listOfNotNull(decoySpace, hiddenSpace).forEach { it.lockIfUnlocked() }
        _activeSpace.value = mainSpace
    }

    fun lockNow() {
        session.lock()
    }

    private companion object {
        const val MAIN_ID = "main"
        const val DECOY_ID = "decoy"
        const val HIDDEN_ID = "hidden"
        const val MAIN_KEY_PREFS = "locker_key_material"
        const val DECOY_KEY_PREFS = "locker_key_material_decoy"
        const val HIDDEN_KEY_PREFS = "locker_key_material_hidden"
    }
}

class LockerApp : Application(), DefaultLifecycleObserver {
    lateinit var container: AppContainer
        private set

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                container.session.lock()
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            // Casting or plugging in an external display is a capture risk.
            container.session.lock()
        }

        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) = Unit
    }

    override fun onCreate() {
        super<Application>.onCreate()
        CrashReporter.install(this)
        container = AppContainer(this)
        // Keep a chosen launcher disguise in sync after updates or restores.
        DisguiseManager.ensureApplied(this, container.preferences.settings.value.disguiseMode, container.preferences.settings.value.appIconStyle)
        // Remove any decrypted share/camera leftovers from a previous process.
        container.clearSensitiveCaches()
        container.voiceRecording.cleanupStaleCaptures()
        container.appScope.launch {
            container.mainSpace.repository.purgeExpiredTrash()
        }
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(
            displayListener,
            Handler(Looper.getMainLooper())
        )
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        container.session.onAppForegrounded()
    }

    override fun onStop(owner: LifecycleOwner) {
        container.session.onAppBackgrounded()
    }
}
