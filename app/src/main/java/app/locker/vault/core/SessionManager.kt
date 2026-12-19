package app.locker.vault.core

import app.locker.vault.data.EncryptedFileStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.crypto.Cipher

enum class SessionState {
    SETUP,
    RECOVERY,
    BIOMETRIC_SETUP,
    LOCKED,
    UNLOCKED
}

enum class QuietUnlockResult { Accepted, Rejected, Invalidated }

sealed interface UnlockResult {
    data object Success : UnlockResult
    data object DuressUnlocked : UnlockResult
    data object HiddenUnlocked : UnlockResult
    data object WrongCredentials : UnlockResult
    data object InvalidRecoveryKey : UnlockResult
    /** The password was verified but a lock invalidated the attempt; not a wrong guess. */
    data object LockedDuringUnlock : UnlockResult
    data class Failure(val message: String) : UnlockResult
}

/**
 * Owns the in-memory master key and the lock lifecycle. The key is zeroed whenever the
 * vault locks; nothing in this class ever writes the master key to disk unwrapped.
 */
class SessionManager(
    private val preferences: AppPreferences,
    private val keyMaterialStore: KeyMaterialStore,
    private val biometricKeyStore: BiometricKeyStore,
    private val fileStore: EncryptedFileStore,
    private val scope: CoroutineScope,
    private val failureScope: String = "main"
) {
    private val _state = MutableStateFlow(
        if (keyMaterialStore.hasVault()) SessionState.LOCKED else SessionState.SETUP
    )
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _pendingRecoveryCode = MutableStateFlow<String?>(null)
    val pendingRecoveryCode: StateFlow<String?> = _pendingRecoveryCode.asStateFlow()

    private var masterKey: ByteArray? = null
    private var lockJob: Job? = null
    private var externalHoldJob: Job? = null
    private var externalHoldCount = 0
    @Volatile
    private var appInBackground = false
    private var failedAttempts = preferences.failedAttempts(failureScope)
    @Volatile private var lockEpoch = 0

    /** A queued autofill write must not survive a lock and a later unlock. */
    internal fun autofillWriteEpoch(): Int = lockEpoch

    /** Serialises the read-modify-write of [failedAttempts] across concurrent guesses. */
    private val attemptLock = Mutex()

    /** Wired by the app container so a freshly created vault gets its starter collections. */
    var onVaultCreated: (suspend () -> Unit)? = null

    /** Wired by the app container for optional self-destruct after repeated failures. */
    var onWipeRequired: (suspend () -> Unit)? = null

    /** Wired by the app container to purge decrypted metadata from memory on lock. */
    var onLocked: (() -> Unit)? = null

    /** Wired by the app container to verify database integrity after a successful unlock. */
    var onUnlocked: (() -> Unit)? = null

    /** Wired for spaces whose lock-screen password verifier must follow a password change. */
    var onPasswordChanged: ((saltBase64: String, verifierBase64: String) -> Unit)? = null

    /** Kept for a short time after a password unlock so an automatic backup can run. */
    private var unlockPasswordCopy: CharArray? = null

    /**
     * Returns a defensive copy. Long-running writes must never hold the live session array,
     * because [lock] zeroes that array while the write may still be in flight.
     */
    fun requireMasterKey(): ByteArray =
        masterKey?.copyOf() ?: throw IllegalStateException("Vault is locked")

    /** Returns a defensive copy, or null when locked. */
    fun masterKeyOrNull(): ByteArray? = masterKey?.copyOf()

    fun hasVault(): Boolean = keyMaterialStore.hasVault()

    fun pendingRecoveryCode(): String? = _pendingRecoveryCode.value

    /** Returns the numeric recovery code while unlocked, or null if it cannot be read. */
    fun recoveryCode(): String? {
        val key = masterKey?.copyOf() ?: return null
        return try {
            keyMaterialStore.recoveryCodeCopy(key)
        } finally {
            Crypto.wipe(key)
        }
    }

    suspend fun createVault(password: CharArray): UnlockResult = withContext(Dispatchers.Default) {
        try {
            if (keyMaterialStore.hasVault()) return@withContext UnlockResult.Failure("A vault already exists")
            if (password.size < 10) {
                return@withContext UnlockResult.Failure("Use at least 10 characters for your vault password")
            }
            val created = keyMaterialStore.createVault(password)
            masterKey = created.masterKey
            _pendingRecoveryCode.value = created.recoveryCode
            // Seeding default collections is a convenience; a failure here must never make
            // the just-created vault unreachable.
            runCatching { onVaultCreated?.invoke() }
            _state.value = SessionState.RECOVERY
            UnlockResult.Success
        } catch (t: Throwable) {
            UnlockResult.Failure(t.message ?: "Could not create the vault")
        } finally {
            password.fill('\u0000')
        }
    }

    /**
     * Installs the master key and pending recovery code for a vault whose key material was just
     * adopted from a verified backup, without changing the visible session state yet. The
     * Caller must already have confirmed durable key material and installed data. Journal
     * promotion and cleanup can be retried separately from entering recovery-code setup.
     */
    fun adoptRestoredVault(masterKey: ByteArray, recoveryCode: String): UnlockResult {
        if (masterKey.size != Crypto.MASTER_KEY_BYTES) {
            Crypto.wipe(masterKey)
            return UnlockResult.Failure("Restored vault key is invalid")
        }
        lockEpoch++
        this.masterKey?.fill(0)
        this.masterKey = masterKey
        failedAttempts = 0
        _pendingRecoveryCode.value = recoveryCode
        // This counter is secondary to the completed key/data commit. A preference error
        // must not leave an already-adopted vault stuck at SETUP.
        runCatching { preferences.setFailedAttempts(0, failureScope) }
        return UnlockResult.Success
    }

    /**
     * Switches a freshly restored vault to recovery-code confirmation once its data is fully in
     * place. Only valid immediately after [adoptRestoredVault].
     */
    fun enterRestoredVaultRecovery(): UnlockResult {
        if (masterKey == null) return UnlockResult.Failure("Restored vault is not ready")
        if (_pendingRecoveryCode.value == null) {
            // The vault is committed and its key is in memory, but the one-time recovery
            // code is unavailable. Never strand it on SETUP; lock it so the new password works.
            _state.value = SessionState.LOCKED
            return UnlockResult.Success
        }
        _state.value = SessionState.RECOVERY
        return UnlockResult.Success
    }

    suspend fun unlockWithPassword(password: CharArray): UnlockResult = withContext(Dispatchers.Default) {
        val epoch = lockEpoch
        val attempt = bumpAttempt()
        try {
            val unwrapped = keyMaterialStore.unwrapWithPassword(password)
                ?: return@withContext registerFailure(attempt)
            if (lockEpoch != epoch) {
                Crypto.wipe(unwrapped)
                failedAttempts = 0
                preferences.setFailedAttempts(0, failureScope)
                return@withContext UnlockResult.LockedDuringUnlock
            }
            // After a restart, a password unlock can resume the code-saving screen for a
            // durably restored vault. Never do this from a background/quiet unlock.
            val restoredCode = runCatching {
                if (!preferences.settings.value.onboardingComplete && keyMaterialStore.hasConfirmedFreshRestoreKey()) {
                    keyMaterialStore.recoveryCodeCopy(unwrapped)
                } else null
            }.getOrNull()
            if (restoredCode != null) {
                val adopted = adoptRestoredVault(unwrapped, restoredCode)
                if (adopted is UnlockResult.Success) enterRestoredVaultRecovery() else adopted
            } else {
                rememberPasswordForBackup(password)
                completeUnlock(unwrapped, viaRecovery = false)
                UnlockResult.Success
            }
        } catch (t: Throwable) {
            UnlockResult.Failure(t.message ?: "Could not unlock")
        } finally {
            password.fill('\u0000')
        }
    }

    /**
     * Verifies a password without switching to the vault on failure. A wrong guess is still
     * counted, so a decoy or hidden lock screen cannot be turned into an unlimited oracle
     * against the real vault. The one caller that must not count immediately (the decoy screen,
     * where the same guess is also offered to the decoy vault) passes `countFailure = false` and
     * calls [registerQuietFailure] once the guess has been rejected everywhere. A correct
     * password invalidated by a concurrent lock is reported as [QuietUnlockResult.Invalidated],
     * not as a rejection, so it must not spend an attempt.
     */
    suspend fun tryUnlockQuiet(
        password: CharArray,
        countFailure: Boolean = true
    ): QuietUnlockResult = withContext(Dispatchers.Default) {
        val epoch = lockEpoch
        val outcome = try {
            val unwrapped = keyMaterialStore.unwrapWithPassword(password)
            when {
                unwrapped == null -> QuietUnlockResult.Rejected
                lockEpoch != epoch -> {
                    Crypto.wipe(unwrapped)
                    QuietUnlockResult.Invalidated
                }
                else -> {
                    rememberPasswordForBackup(password)
                    completeUnlock(unwrapped, viaRecovery = false)
                    QuietUnlockResult.Accepted
                }
            }
        } catch (_: Throwable) {
            QuietUnlockResult.Rejected
        } finally {
            password.fill('\u0000')
        }
        if (outcome == QuietUnlockResult.Rejected && countFailure) applyFailurePolicy(bumpAttempt())
        outcome
    }

    /**
     * Verifies the vault password without changing session state. Wrong guesses are counted
     * exactly like the lock screen, so a per-collection gate is not a place to brute-force the
     * password without touching erase-after-N-attempts; a correct password clears the counter it
     * just proved.
     */
    suspend fun verifyPasswordQuiet(password: CharArray): Boolean =
        withContext(Dispatchers.Default) {
            val verified = try {
                val master = keyMaterialStore.unwrapWithPassword(password)
                if (master != null) {
                    Crypto.wipe(master)
                    true
                } else {
                    false
                }
            } catch (_: Throwable) {
                false
            } finally {
                password.fill('\u0000')
            }
            if (verified) {
                resetFailedAttempts()
            } else {
                applyFailurePolicy(bumpAttempt())
            }
            verified
        }

    /**
     * Checks a password against this space's wrapped key without changing session state or
     * charging an attempt counter. Used by space-aware unlock to recognize another vault's
     * password before the real vault's failed-attempt policy is ever involved.
     */
    suspend fun matchesPasswordQuietly(password: CharArray): Boolean = withContext(Dispatchers.Default) {
        val candidate = try {
            keyMaterialStore.unwrapWithPassword(password)
        } catch (_: Throwable) {
            null
        } finally {
            password.fill('\u0000')
        }
        if (candidate != null) {
            Crypto.wipe(candidate)
            true
        } else {
            false
        }
    }

    suspend fun unlockWithRecovery(input: String): UnlockResult = withContext(Dispatchers.Default) {        val epoch = lockEpoch
        try {
            val unwrapped = keyMaterialStore.unwrapWithRecovery(input)
                ?: return@withContext UnlockResult.InvalidRecoveryKey
            if (lockEpoch != epoch) {
                Crypto.wipe(unwrapped)
                return@withContext UnlockResult.LockedDuringUnlock
            }
            preferences.setRecoveryUsed(true)
            completeUnlock(unwrapped, viaRecovery = true)
            UnlockResult.Success
        } catch (t: Throwable) {
            UnlockResult.Failure(t.message ?: "Could not verify recovery key")
        }
    }

    // --- Duress / decoy vault -------------------------------------------------

    /** True when this space has a biometric-wrapped payload (main vault only by default). */
    fun hasBiometricPayload(): Boolean = keyMaterialStore.biometricPayload() != null

    /**
     * Fast dispatcher check used by the unlock coordinator to decide whether the entered
     * password should open the decoy space. New verifiers are salted SHA-256 (they protect
     * only the fake vault dispatch, never real data); legacy Argon2 verifiers still match.
     */
    fun matchesDuressPassword(password: CharArray): Boolean {
        val settings = preferences.settings.value
        if (settings.duressVerifier.isBlank() || settings.duressSalt.isBlank()) return false
        val salt = Crypto.b64decode(settings.duressSalt) ?: return false
        val expected = Crypto.b64decode(settings.duressVerifier) ?: return false
        return if (settings.duressFastVerifier) {
            val actual = Crypto.sha256(
                salt + password.concatToString().toByteArray(Charsets.UTF_8)
            )
            try {
                // Constant-time: contentEquals short-circuits on the first differing
                // byte, which leaks how much of a guess matched.
                java.security.MessageDigest.isEqual(actual, expected)
            } finally {
                Crypto.wipe(actual)
                Crypto.wipe(expected)
            }
        } else {
            // Legacy verifiers did not store their KDF version; accept any supported set.
            for (version in listOf(1, 2)) {
                val params = Crypto.paramsFor(version) ?: continue
                val matches = try {
                    val key = Crypto.deriveKey(password, salt, params)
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
                } catch (_: Exception) {
                    false
                }
                if (matches) {
                    Crypto.wipe(expected)
                    return true
                }
            }
            Crypto.wipe(expected)
            false
        }
    }

    private fun rememberPasswordForBackup(password: CharArray) {
        unlockPasswordCopy?.fill('\u0000')
        unlockPasswordCopy = password.copyOf()
        scope.launch {
            delay(5 * 60 * 1000L)
            unlockPasswordCopy?.fill('\u0000')
            unlockPasswordCopy = null
        }
    }

    /**
     * Hands the transient password copy to the automatic backup runner and forgets it.
     * Returns null when no password is available (for example after a biometric unlock).
     */
    fun takeUnlockPasswordForBackup(): CharArray? {
        val copy = unlockPasswordCopy
        unlockPasswordCopy = null
        return copy
    }

    fun prepareBiometricEnrollmentCipher(): Cipher = biometricKeyStore.createEnrollmentCipher()

    fun completeBiometricEnrollment(cipher: Cipher): Boolean {
        val key = masterKey ?: return false
        return try {
            val ciphertext = cipher.doFinal(key)
            keyMaterialStore.storeBiometricPayload(ciphertext, cipher.iv)
            preferences.setBiometricEnabled(true)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun prepareBiometricUnlockCipher(): Cipher? {
        val payload = keyMaterialStore.biometricPayload() ?: return null
        return runCatching {
            biometricKeyStore.createUnlockCipher(payload.iv)
        }.getOrNull()
    }

    fun unlockWithBiometricCipher(cipher: Cipher): UnlockResult {
        val payload = keyMaterialStore.biometricPayload()
            ?: return UnlockResult.Failure("Biometric unlock is not set up")
        return try {
            val master = cipher.doFinal(payload.ciphertext)
            completeUnlock(master, viaRecovery = false)
            UnlockResult.Success
        } catch (_: Exception) {
            disableBiometrics()
            UnlockResult.Failure("Biometric key is no longer valid. Unlock with your password.")
        }
    }

    fun disableBiometrics() {
        keyMaterialStore.clearBiometricPayload()
        biometricKeyStore.deleteKey()
        preferences.setBiometricEnabled(false)
    }

    /** Issues a fresh recovery key. Requires an unlocked vault. */
    fun rotateRecoveryKey(): String? {
        val key = masterKey?.copyOf() ?: return null
        return try {
            keyMaterialStore.rotateRecovery(key)
        } catch (_: Exception) {
            null
        } finally {
            Crypto.wipe(key)
        }
    }

    suspend fun changePassword(newPassword: CharArray): UnlockResult {
        if (newPassword.size < 10) {
            newPassword.fill('\u0000')
            return UnlockResult.Failure("Use at least 10 characters for your new password")
        }
        val key = masterKey?.copyOf() ?: return UnlockResult.Failure("Vault is locked")
        return withContext(Dispatchers.Default) {
            try {
                keyMaterialStore.changePassword(key, newPassword)
                preferences.setRecoveryUsed(false)
                onPasswordChanged?.let { callback ->
                    val salt = Crypto.randomBytes(16)
                    val digest = Crypto.sha256(
                        salt + newPassword.concatToString().toByteArray(Charsets.UTF_8)
                    )
                    try {
                        callback(Crypto.b64encode(salt), Crypto.b64encode(digest))
                    } finally {
                        Crypto.wipe(digest)
                    }
                }
                UnlockResult.Success
            } catch (t: Throwable) {
                UnlockResult.Failure(t.message ?: "Could not change password")
            } finally {
                Crypto.wipe(key)
                newPassword.fill('\u0000')
            }
        }
    }

    fun acknowledgeRecoverySaved() {
        if (_state.value == SessionState.RECOVERY) {
            _state.value = SessionState.BIOMETRIC_SETUP
        }
    }

    fun completeOnboarding() {
        preferences.setOnboardingComplete(true)
        _pendingRecoveryCode.value = null
        if (masterKey != null) {
            _state.value = SessionState.UNLOCKED
        }
    }

    fun lock() {
        if (_state.value == SessionState.SETUP ||
            _state.value == SessionState.RECOVERY ||
            _state.value == SessionState.BIOMETRIC_SETUP
        ) {
            return
        }
        lockJob?.cancel()
        lockJob = null
        externalHoldJob?.cancel()
        externalHoldJob = null
        externalHoldCount = 0
        lockEpoch++
        masterKey?.fill(0)
        masterKey = null
        // Any player or renderer still holding an encrypted reader loses access now.
        runCatching { fileStore.closeActiveReaders() }
        unlockPasswordCopy?.fill('\u0000')
        unlockPasswordCopy = null
        _pendingRecoveryCode.value = null
        scope.launch(Dispatchers.IO) {
            runCatching { fileStore.clearSensitiveCaches() }
        }
        onLocked?.invoke()
        if (keyMaterialStore.hasVault()) {
            _state.value = SessionState.LOCKED
        }
    }

    fun onAppBackgrounded() {
        appInBackground = true
        if (_state.value != SessionState.UNLOCKED) return
        lockJob?.cancel()
        if (externalHoldCount > 0) {
            // A camera, picker, or share target is in front. Defer auto-lock so its result
            // can still be delivered; a fallback job caps the hold at ten minutes.
            return
        }
        scheduleLock()
    }

    fun onAppForegrounded() {
        appInBackground = false
        lockJob?.cancel()
        lockJob = null
    }

    /**
     * Call before launching the camera, a system picker, or an external viewer/share target.
     * The auto-lock timer is suspended until [endExternalActivity] (or a 10-minute failsafe).
     */
    fun beginExternalActivity() {
        externalHoldCount++
        lockJob?.cancel()
        lockJob = null
        if (externalHoldJob == null) {
            externalHoldJob = scope.launch {
                delay(10 * 60 * 1000L)
                externalHoldCount = 0
                externalHoldJob = null
                if (appInBackground && _state.value == SessionState.UNLOCKED) {
                    lock()
                }
            }
        }
    }

    fun endExternalActivity() {
        externalHoldCount = (externalHoldCount - 1).coerceAtLeast(0)
        if (externalHoldCount == 0) {
            externalHoldJob?.cancel()
            externalHoldJob = null
            if (appInBackground && _state.value == SessionState.UNLOCKED) {
                scheduleLock()
            }
        }
    }

    private fun scheduleLock() {
        if (_state.value != SessionState.UNLOCKED) return
        lockJob?.cancel()
        val timeoutSeconds = preferences.settings.value.autoLockSeconds
        lockJob = scope.launch {
            delay(timeoutSeconds.coerceAtLeast(0) * 1000L)
            if (_state.value == SessionState.UNLOCKED) lock()
        }
    }

    fun resetToSetup() {
        lockEpoch++
        masterKey?.fill(0)
        masterKey = null
        // Any player or renderer still holding an encrypted reader loses access now.
        runCatching { fileStore.closeActiveReaders() }
        unlockPasswordCopy?.fill('\u0000')
        unlockPasswordCopy = null
        _pendingRecoveryCode.value = null
        failedAttempts = 0
        preferences.setFailedAttempts(0, failureScope)
        onLocked?.invoke()
        _state.value = SessionState.SETUP
    }

    /**
     * Ends a just-created vault session without going through onboarding screens. Used by
     * the decoy space after its starter content has been seeded.
     */
    fun forceLocked() {
        lockEpoch++
        masterKey?.fill(0)
        masterKey = null
        // Any player or renderer still holding an encrypted reader loses access now.
        runCatching { fileStore.closeActiveReaders() }
        unlockPasswordCopy?.fill('\u0000')
        unlockPasswordCopy = null
        _pendingRecoveryCode.value = null
        failedAttempts = 0
        preferences.setFailedAttempts(0, failureScope)
        onLocked?.invoke()
        _state.value = if (keyMaterialStore.hasVault()) {
            SessionState.LOCKED
        } else {
            SessionState.SETUP
        }
    }

    private fun completeUnlock(key: ByteArray, viaRecovery: Boolean) {
        masterKey?.fill(0)
        masterKey = key
        failedAttempts = 0
        preferences.setFailedAttempts(0, failureScope)
        _state.value = SessionState.UNLOCKED
        onUnlocked?.invoke()
        // A slow unlock (Argon2) can finish after the app was backgrounded. Without this
        // the vault would remain unlocked with no auto-lock timer running.
        if (appInBackground) scheduleLock()
    }

    /**
     * Counts a wrong password that a decoy or hidden lock screen offered to the real vault and
     * that was refused by every space, so the real vault still reaches erase-after-N-attempts.
     * Callers that pass `countFailure = false` to [tryUnlockQuiet] must call this themselves.
     */
    suspend fun registerQuietFailure(onCommit: () -> Unit = {}): Int =
        withContext(Dispatchers.Default) {
            val attempt = attemptLock.withLock {
                // Consume the deferred marker and commit the increment in one non-suspending
                // section. A kill afterwards cannot leave a marker that would charge again.
                onCommit()
                val next = failedAttempts + 1
                failedAttempts = next
                preferences.setFailedAttempts(next, failureScope)
                next
            }
            applyFailurePolicy(attempt)
        }

    /**
     * Increments and commits the attempt counter before the comparison runs, so force-stopping
     * the process cannot outrun it ([AppPreferences.setFailedAttempts] commits synchronously),
     * and holds [attemptLock] so two concurrent guesses cannot lose an increment.
     */
    private suspend fun bumpAttempt(): Int = attemptLock.withLock {
        val attempt = failedAttempts + 1
        failedAttempts = attempt
        preferences.setFailedAttempts(attempt, failureScope)
        attempt
    }

    /**
     * Applies erase-after-N-attempts and progressive backoff to a failed attempt. Returns the
     * threshold that was crossed, or 0 when the vault is kept.
     */
    private suspend fun applyFailurePolicy(attempt: Int): Int {
        val threshold = preferences.settings.value.wipeAfterAttempts
        if (threshold > 0 && attempt >= threshold) {
            val wipe = onWipeRequired
            if (wipe != null) {
                // The collection gate and lock screen own the calling coroutine. Erasure
                // must finish even if that screen leaves composition mid-wipe; only the
                // threshold path is affected, ordinary wrong guesses keep their backoff.
                withContext(NonCancellable) { wipe() }
            }
            return threshold
        }
        // Gentle progressive backoff; the committed counter is the real defense.
        delay((attempt.coerceAtMost(5) * 250L))
        return 0
    }

    private fun resetFailedAttempts() {
        failedAttempts = 0
        preferences.setFailedAttempts(0, failureScope)
    }

    private suspend fun registerFailure(attempt: Int): UnlockResult {
        val threshold = applyFailurePolicy(attempt)
        return if (threshold > 0) {
            UnlockResult.Failure("Vault erased after $threshold failed attempts")
        } else {
            UnlockResult.WrongCredentials
        }
    }
}

