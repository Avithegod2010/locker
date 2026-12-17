package app.locker.vault

import android.app.PendingIntent
import android.os.Build
import app.locker.vault.autofill.AutofillAuthIntentFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillAuthIntentFlagsTest {
    @Test
    fun `android 12 and newer use a mutable update-current pending intent`() {
        for (sdk in listOf(Build.VERSION_CODES.S, Build.VERSION_CODES.S_V2, 35, 37)) {
            val flags = AutofillAuthIntentFlags.forSdk(sdk)
            assertTrue(flags and PendingIntent.FLAG_MUTABLE != 0)
            assertTrue(flags and PendingIntent.FLAG_IMMUTABLE == 0)
            assertTrue(flags and PendingIntent.FLAG_UPDATE_CURRENT != 0)
        }
    }

    @Test
    fun `older releases keep update-current without forcing mutability`() {
        for (sdk in listOf(26, 29, 30)) {
            val flags = AutofillAuthIntentFlags.forSdk(sdk)
            assertEquals(PendingIntent.FLAG_UPDATE_CURRENT, flags)
            assertTrue(flags and PendingIntent.FLAG_MUTABLE == 0)
        }
    }
}
