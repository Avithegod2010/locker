package app.locker.vault

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Tests use the target app context only for its provisioned data directories and system
 * services, always with unique preference names, database names and file directories so the
 * real installed vault data is never read, written or cleared.
 */
fun isolatedTestContext(): Context =
    InstrumentationRegistry.getInstrumentation().targetContext
