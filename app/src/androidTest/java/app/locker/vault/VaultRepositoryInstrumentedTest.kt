package app.locker.vault

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.locker.vault.core.AppPreferences
import app.locker.vault.core.BiometricKeyStore
import app.locker.vault.core.KeyMaterialStore
import app.locker.vault.core.SessionManager
import app.locker.vault.data.EncryptedFileStore
import app.locker.vault.data.ItemRow
import app.locker.vault.data.VaultDb
import app.locker.vault.data.VaultRepository
import app.locker.vault.data.VaultType
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Device tests for VaultDb, VaultRepository and the staged media replacement path. */
@RunWith(AndroidJUnit4::class)
class VaultRepositoryInstrumentedTest {
    private lateinit var context: Context
    private lateinit var scope: CoroutineScope
    private lateinit var prefs: AppPreferences
    private lateinit var keyStore: KeyMaterialStore
    private lateinit var db: VaultDb
    private lateinit var fileStore: EncryptedFileStore
    private lateinit var session: SessionManager
    private lateinit var repository: VaultRepository
    private lateinit var suffix: String
    private lateinit var keyPrefsName: String
    private lateinit var settingsPrefsName: String
    private lateinit var filesDirName: String
    private lateinit var dbName: String
    private val scratchFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = isolatedTestContext()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        suffix = UUID.randomUUID().toString().replace("-", "").take(10)
        keyPrefsName = "itest_repo_key_$suffix"
        settingsPrefsName = "itest_repo_settings_$suffix"
        filesDirName = "itest_repo_files_$suffix"
        dbName = "itest_repo_vault_$suffix.db"
        context.getDatabasePath(dbName).parentFile?.mkdirs()
        prefs = AppPreferences(context, settingsPrefsName)
        keyStore = KeyMaterialStore(context, keyPrefsName)
        db = VaultDb(context, dbName)
        fileStore = EncryptedFileStore(context, filesDirName)
        session = SessionManager(
            preferences = prefs,
            keyMaterialStore = keyStore,
            biometricKeyStore = BiometricKeyStore(context),
            fileStore = fileStore,
            scope = scope,
            failureScope = "repo_$suffix"
        )
        repository = VaultRepository(context, db, fileStore, session, prefs)
    }

    @After
    fun tearDown() {
        scope.cancel()
        runCatching { db.closeDatabase() }
        context.deleteDatabase(dbName)
        context.getSharedPreferences(keyPrefsName, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(settingsPrefsName, Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, filesDirName).deleteRecursively()
        scratchFiles.forEach { it.delete() }
    }

    private suspend fun unlockFreshVault() {
        val created = session.createVault("correct-horse-battery".toCharArray())
        assertTrue(created is app.locker.vault.core.UnlockResult.Success)
        session.completeOnboarding()
        assertEquals(app.locker.vault.core.SessionState.UNLOCKED, session.state.value)
    }

    @Test
    fun vaultDbKeepsOpaqueRowsAndClearsAllTables() = runBlocking {
        val payload = ByteArray(32) { it.toByte() }
        db.insertItemRow(ItemRow("opaque", "NOTE", 10, 20, null, payload))
        val rows = db.readItems()
        assertEquals(1, rows.size)
        assertEquals("opaque", rows.single().id)
        assertEquals("NOTE", rows.single().type)
        assertArrayEquals(payload, rows.single().payload)

        db.setItemDeleted("opaque", 99)
        assertEquals(99L, db.readItems().single().deletedAt)

        db.clearAll()
        assertTrue(db.readItems().isEmpty())
    }

    @Test
    fun repositoryCreatesUpdatesAndEncryptsTextItems() = runBlocking {
        unlockFreshVault()
        val created = repository.createTextItem(
            type = VaultType.SECRET,
            title = "Bank",
            username = "user",
            password = "first-password"
        ).getOrThrow()
        assertEquals("Bank", repository.items.value.single().title)

        val updated = repository.updateItem(
            created.copy(password = "second-password", title = "Bank updated")
        ).getOrThrow()
        assertEquals("Bank updated", updated.title)
        assertEquals("second-password", repository.items.value.single().password)
        assertEquals(1, updated.passwordHistory.size)
        assertEquals("first-password", updated.passwordHistory.single().password)

        repository.deleteForever(updated).getOrThrow()
        assertTrue(repository.items.value.isEmpty())
    }

    @Test
    fun mediaReplacementIsStagedAndFailedReplacementKeepsLiveBody() = runBlocking {
        unlockFreshVault()
        val item = repository.createTextItem(type = VaultType.FILE, title = "Clip").getOrThrow()
        val firstSource = scratchFile("first.bin", "first-media-body".toByteArray())
        val first = repository.replaceMediaFile(item.id, Uri.fromFile(firstSource)).getOrThrow()
        assertTrue(first.blobId.isNotBlank())
        assertArrayEquals("first-media-body".toByteArray(), repository.readImage(first))

        val failed = repository.replaceMediaFile(
            item.id,
            Uri.fromFile(File(context.cacheDir, "missing-$suffix.bin"))
        )
        assertTrue(failed.isFailure)
        repository.refresh()
        val afterFailure = repository.items.value.single { it.id == item.id }
        assertEquals(first.blobId, afterFailure.blobId)
        assertTrue(fileStore.rawFile(item.id, first.blobId).exists())
        assertArrayEquals("first-media-body".toByteArray(), repository.readImage(afterFailure))

        val secondSource = scratchFile("second.bin", "second-media-body".toByteArray())
        val second = repository.replaceMediaFile(item.id, Uri.fromFile(secondSource)).getOrThrow()
        assertNotEquals(first.blobId, second.blobId)
        assertFalse(fileStore.rawFile(item.id, first.blobId).exists())
        assertTrue(fileStore.rawFile(item.id, second.blobId).exists())
        assertArrayEquals("second-media-body".toByteArray(), repository.readImage(second))

        repository.deleteForever(second).getOrThrow()
        assertFalse(fileStore.rawFile(item.id, second.blobId).exists())
        assertNull(repository.items.value.firstOrNull { it.id == item.id })
    }

    private fun scratchFile(name: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "repo_scratch_$suffix").apply { mkdirs() }
        val file = File(dir, name).apply { writeBytes(bytes) }
        scratchFiles += file
        return file
    }

    @Test
    fun vaultDbTransactionRollsBackAllRowsOnFailure() = runBlocking {
        val payload = ByteArray(32) { 7 }
        val failed = runCatching {
            db.transaction {
                db.insertItemRow(ItemRow("rolled-back", "NOTE", 1, 1, null, payload))
                error("simulated failure")
            }
        }.isFailure
        assertTrue(failed)
        assertTrue(db.readItems().isEmpty())

        db.transaction {
            db.insertItemRow(ItemRow("committed", "NOTE", 1, 1, null, payload))
        }
        assertEquals(listOf("committed"), db.readItems().map { it.id })
    }

    @Test
    fun staleSnapshotsDoNotClobberNewerFieldsOrResurrectTrash() = runBlocking {
        unlockFreshVault()
        val created = repository.createTextItem(
            type = VaultType.SECRET,
            title = "Original",
            password = "password-1"
        ).getOrThrow()
        val stale = repository.items.value.single { it.id == created.id }

        repository.toggleFavorite(stale).getOrThrow()
        val afterFavorite = repository.items.value.single { it.id == created.id }
        assertTrue(afterFavorite.favorite)

        val conflict = repository.updateItem(stale.copy(title = "Stale edit"))
        assertTrue(conflict.isFailure)
        repository.refresh()
        assertEquals("Original", repository.items.value.single { it.id == created.id }.title)
        assertTrue(repository.items.value.single { it.id == created.id }.favorite)

        repository.softDelete(stale).getOrThrow()
        assertTrue(repository.items.value.single { it.id == created.id }.deletedAt != null)
        val resurrect = repository.updateItem(stale.copy(title = "Zombie"))
        assertTrue(resurrect.isFailure)
        repository.refresh()
        val trashed = repository.items.value.single { it.id == created.id }
        assertTrue(trashed.deletedAt != null)
        assertEquals("Original", trashed.title)
    }

    @Test
    fun recursiveRestoreAndDeleteCoverEveryDescendantAndEmptyTrashUsesExactIds() = runBlocking {
        unlockFreshVault()
        val root = repository.createTextItem(VaultType.NOTE, "Root").getOrThrow()
        val child = repository.createTextItem(VaultType.NOTE, "Child", parentId = root.id).getOrThrow()
        val grandchild = repository.createTextItem(
            VaultType.NOTE,
            "Grandchild",
            parentId = child.id
        ).getOrThrow()
        repository.softDelete(root).getOrThrow()
        assertTrue(repository.items.value.filter { it.id in setOf(root.id, child.id, grandchild.id) }
            .all { it.deletedAt != null })

        repository.restore(root).getOrThrow()
        assertTrue(repository.items.value.filter { it.id in setOf(root.id, child.id, grandchild.id) }
            .all { it.deletedAt == null })

        repository.softDelete(root).getOrThrow()
        val other = repository.createTextItem(VaultType.NOTE, "Other").getOrThrow()
        repository.softDelete(other).getOrThrow()
        assertEquals(1, repository.emptyTrash(listOf(other.id)).getOrThrow())
        assertTrue(repository.items.value.none { it.id == other.id })
        assertTrue(repository.items.value.first { it.id == grandchild.id }.deletedAt != null)

        repository.deleteForever(root).getOrThrow()
        assertTrue(repository.items.value.none { it.id in setOf(root.id, child.id, grandchild.id) })
    }
}
