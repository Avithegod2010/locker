package app.locker.vault.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMediaIntegrityPolicyTest {
    @Test
    fun collectionCountUsesTheVerifierLimit() {
        val limits = BackupArchive.Limits(maxCollections = 2)
        requireBackupCollectionCount(0, limits)
        requireBackupCollectionCount(2, limits)
        assertThrows(IllegalArgumentException::class.java) {
            requireBackupCollectionCount(3, limits)
        }
    }

    @Test
    fun restoringAThumbnailRequiresAuthenticatedPlaintext() {
        assertFalse(EncryptedFileStore.isDecryptedSizeValid(0L, -1L, requireNonEmpty = true))
        assertTrue(EncryptedFileStore.isDecryptedSizeValid(1L, -1L, requireNonEmpty = true))
    }

    @Test
    fun restoringAnEmptyBodyStillHonorsExpectedSize() {
        assertTrue(EncryptedFileStore.isDecryptedSizeValid(0L, 0L, requireNonEmpty = false))
        assertFalse(EncryptedFileStore.isDecryptedSizeValid(0L, 1L, requireNonEmpty = false))
        assertFalse(EncryptedFileStore.isDecryptedSizeValid(1L, 0L, requireNonEmpty = false))
    }
}
