package app.locker.vault.autofill

import android.app.PendingIntent
import android.os.Build

/** PendingIntent flags for the autofill authentication trampoline. */
internal object AutofillAuthIntentFlags {
    /**
     * Android 12+ requires the system autofill authentication flow to be able to fill in the
     * final authentication result extras into the IntentSender, so the trampoline must be
     * mutable. Older releases keep the update-current behavior without forcing mutability.
     */
    fun forSdk(sdkInt: Int): Int {
        val base = PendingIntent.FLAG_UPDATE_CURRENT
        return if (sdkInt >= Build.VERSION_CODES.S) {
            base or PendingIntent.FLAG_MUTABLE
        } else {
            base
        }
    }
}
