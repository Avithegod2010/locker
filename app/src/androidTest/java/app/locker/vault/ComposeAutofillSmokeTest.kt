package app.locker.vault

import android.app.PendingIntent
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.locker.vault.autofill.AutofillAuthIntentFlags
import app.locker.vault.core.AppSettings
import app.locker.vault.ui.theme.LockerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeAutofillSmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun lockerThemeRendersAndPrimaryButtonIsClickable() {
        var clicked = false
        composeRule.setContent {
            LockerTheme(AppSettings()) {
                Button(onClick = { clicked = true }) { Text("Unlock and fill") }
            }
        }
        composeRule.onNodeWithText("Unlock and fill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(clicked)
    }

    @Test
    fun autofillAuthenticationIntentAllowsSystemFillOnDevice() {
        val flags = AutofillAuthIntentFlags.forSdk(Build.VERSION.SDK_INT)
        assertTrue(flags and PendingIntent.FLAG_UPDATE_CURRENT != 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertTrue(flags and PendingIntent.FLAG_MUTABLE != 0)
            assertTrue(flags and PendingIntent.FLAG_IMMUTABLE == 0)
        }
    }
}
