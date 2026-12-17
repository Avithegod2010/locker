package app.locker.vault

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.locker.vault.core.AppPreferences
import app.locker.vault.core.BiometricKeyStore
import app.locker.vault.core.KeyMaterialStore
import app.locker.vault.core.QuietUnlockResult
import app.locker.vault.core.SessionManager
import app.locker.vault.core.SessionState
import app.locker.vault.core.UnlockResult
import app.locker.vault.data.EncryptedFileStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device tests for SessionManager using the instrumentation test APK's own context so the
 * user's real vault preferences/files are never read, created or cleared.
 */
@RunWith(AndroidJUnit4::class)
class SessionManagerInstrumentedTest {
    private lateinit var context: Context
    private lateinit var scope: CoroutineScope
    private lateinit var prefs: AppPreferences
    private lateinit var keyStore: KeyMaterialStore
    private lateinit var fileStore: EncryptedFileStore
    private lateinit var session: SessionManager
    private lateinit var suffix: String
    private lateinit var keyPrefsName: String
    private lateinit var settingsPrefsName: String
    private lateinit var filesDirName: String

    @Before
    fun setUp() {
        context = isolatedTestContext()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        suffix = UUID.randomUUID().toString().replace("-", "").take(10)
        keyPrefsName = "itest_session_key_$suffix"
        settingsPrefsName = "itest_session_settings_$suffix"
        filesDirName = "itest_session_files_$suffix"
        prefs = AppPreferences(context, settingsPrefsName)
        keyStore = KeyMaterialStore(context, keyPrefsName)
        fileStore = EncryptedFileStore(context, filesDirName)
        session = SessionManager(
            preferences = prefs,
            keyMaterialStore = keyStore,
            biometricKeyStore = BiometricKeyStore(context),
            fileStore = fileStore,
            scope = scope,
            failureScope = "test_$suffix"
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        runCatching { keyStore.wipe() }
        context.getSharedPreferences(keyPrefsName, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(settingsPrefsName, Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, filesDirName).deleteRecursively()
    }

    private suspend fun createLockedVault(password: String) {
        val created = session.createVault(password.toCharArray())
        assertTrue(created is UnlockResult.Success)
        session.forceLocked()
        assertEquals(SessionState.LOCKED, session.state.value)
    }

    @Test
    fun failedPasswordAttemptsIncrementCommitAndResetAfterSuccess() = runBlocking {
        val password = "correct-horse-battery"
        createLockedVault(password)

        val wrong = session.tryUnlockQuiet("wrong-password-123".toCharArray())
        assertEquals(QuietUnlockResult.Rejected, wrong)
        assertEquals(1, prefs.failedAttempts("test_$suffix"))
        assertEquals(SessionState.LOCKED, session.state.value)

        val accepted = session.tryUnlockQuiet(password.toCharArray())
        assertEquals(QuietUnlockResult.Accepted, accepted)
        assertEquals(SessionState.UNLOCKED, session.state.value)
        assertEquals(0, prefs.failedAttempts("test_$suffix"))

        session.lock()
        assertEquals(SessionState.LOCKED, session.state.value)
    }

    @Test
    fun quietPasswordProbeDoesNotUnlockOrChargeAnAttempt() = runBlocking {
        val password = "correct-horse-battery"
        createLockedVault(password)

        assertTrue(session.matchesPasswordQuietly(password.toCharArray()))
        assertFalse(session.matchesPasswordQuietly("not-the-password".toCharArray()))
        assertEquals(SessionState.LOCKED, session.state.value)
        assertEquals(0, prefs.failedAttempts("test_$suffix"))
    }

    @Test
    fun unlockCompletingWhileBackgroundedSchedulesAutoLock() = runBlocking {
        val password = "correct-horse-battery"
        createLockedVault(password)
        prefs.setAutoLockSeconds(0)

        session.onAppBackgrounded()
        val accepted = session.tryUnlockQuiet(password.toCharArray())
        assertEquals(QuietUnlockResult.Accepted, accepted)
        withTimeout(5_000) {
            while (session.state.value != SessionState.LOCKED) {
                delay(10)
            }
        }
        assertEquals(SessionState.LOCKED, session.state.value)
    }

    @Test
    fun quietFailureHonorsEraseThresholdOnlyWhenCrossed() = runBlocking {
        val password = "correct-horse-battery"
        createLockedVault(password)
        prefs.setWipeAfterAttempts(2)
        var wipes = 0
        session.onWipeRequired = { wipes++ }

        val first = session.registerQuietFailure()
        val second = session.registerQuietFailure()

        assertEquals(0, first)
        assertEquals(2, second)
        assertEquals(1, wipes)
        assertEquals(2, prefs.failedAttempts("test_$suffix"))
    }
}
