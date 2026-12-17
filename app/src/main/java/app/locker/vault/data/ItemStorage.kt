package app.locker.vault.data

import app.locker.vault.core.Crypto
import org.json.JSONObject

/**
 * Maps an item to the encrypted blob that currently stores its body. Older items have no
 * blobId and keep using the item id, so no format migration is needed. A replaced photo or
 * video points at a freshly named blob, which lets the database pointer commit before the
 * old blob is deleted.
 */
internal object ItemStorage {
    private val VALID_BLOB_ID = Regex("[A-Za-z0-9_-]{1,128}")

    fun isValidBlobId(value: String?): Boolean =
        value != null && VALID_BLOB_ID.matches(value)

    fun normalizeBlobId(value: String?): String =
        if (isValidBlobId(value)) value!! else ""

    fun storageId(itemId: String, blobId: String?): String =
        if (isValidBlobId(blobId)) blobId!! else itemId

    fun fileStem(storageId: String): String =
        storageId.replace(Regex("[^A-Za-z0-9_-]"), "_")

    fun fileName(storageId: String, extension: String): String =
        "${fileStem(storageId)}.$extension"

    fun itemAad(id: String, type: String): ByteArray =
        "locker:item:$id:$type".toByteArray(Charsets.UTF_8)

    /**
     * Reads the storage id from an encrypted item row without exposing any other field.
     * Falls back to the item id when the row is legacy, unreadable or has an unsafe blob id.
     */
    fun storageIdOf(row: ItemRow, masterKey: ByteArray): String {
        val plaintext = Crypto.decrypt(masterKey, row.payload, itemAad(row.id, row.type))
            ?: return row.id
        return try {
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            storageId(row.id, json.optString("blobId"))
        } catch (_: Exception) {
            row.id
        } finally {
            Crypto.wipe(plaintext)
        }
    }

    /**
     * Backups keep their file records keyed by item id, so a restored item always uses the
     * canonical item-id filename. Clearing the replacement pointer on the copied row keeps
     * that contract without changing the archive format.
     */
    fun normalizeForRestore(row: ItemRow, masterKey: ByteArray): ItemRow {
        val plaintext = Crypto.decrypt(masterKey, row.payload, itemAad(row.id, row.type))
            ?: return row
        try {
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            if (json.optString("blobId").isEmpty()) return row
            json.put("blobId", "")
            val payload = Crypto.encrypt(
                masterKey,
                json.toString().toByteArray(Charsets.UTF_8),
                itemAad(row.id, row.type)
            )
            return row.copy(payload = payload)
        } catch (_: Exception) {
            return row
        } finally {
            Crypto.wipe(plaintext)
        }
    }
}
