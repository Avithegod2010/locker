package app.locker.vault

import app.locker.vault.network.UpdateClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateClientTest {
    @Test
    fun newerPatchIsDetected() {
        assertTrue(UpdateClient.isNewer("1.12.1", "1.12.0"))
        assertTrue(UpdateClient.isNewer("v1.13.0", "1.12.9"))
        assertTrue(UpdateClient.isNewer("2.0.0", "1.99.99"))
    }

    @Test
    fun sameOrOlderIsNotNewer() {
        assertFalse(UpdateClient.isNewer("1.12.0", "1.12.0"))
        assertFalse(UpdateClient.isNewer("1.11.9", "1.12.0"))
        assertFalse(UpdateClient.isNewer("v1.11.0", "1.12.0"))
    }

    @Test
    fun malformedVersionsAreNotNewer() {
        assertFalse(UpdateClient.isNewer("", "1.12.0"))
        assertFalse(UpdateClient.isNewer("latest", "1.12.0"))
    }
}
