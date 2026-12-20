package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.protocol.QrPairingPayload
import com.example.ui.DroidCamViewModel
import com.example.ui.navigation.DroidCamNavHost
import com.example.ui.theme.DroidCamXTheme
import com.example.ui.theme.ThemePreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app name matches LensLink`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("LensLink", context.getString(R.string.app_name))
    }

    @Test
    fun `legacy theme migration and all curated themes resolve cleanly`() {
        assertEquals(ThemePreference.NIGHT, ThemePreference.fromStored("DARK"))
        assertEquals(ThemePreference.CREAM, ThemePreference.fromStored("CREAM"))
        assertEquals(ThemePreference.BLUSH, ThemePreference.fromStored("BLUSH"))
        assertEquals(ThemePreference.MINT, ThemePreference.fromStored("MINT"))
        assertEquals(ThemePreference.LIGHT, ThemePreference.fromStored("LIGHT"))
        assertEquals(ThemePreference.LIGHT, ThemePreference.fromStored("UNKNOWN"))
    }

    @Test
    fun `qr pairing uri round trip parses host port token and name`() {
        val original = QrPairingPayload(
            host = "192.168.1.42",
            port = 47471,
            token = "secret_token_abc123",
            pcName = "Studio-Desktop",
            fingerprint = "deadbeef"
        )
        val parsed = QrPairingPayload.parse(original.toUriString())
        assertNotNull(parsed)
        assertEquals("192.168.1.42", parsed!!.host)
        assertEquals(47471, parsed.port)
        assertEquals("secret_token_abc123", parsed.token)
        assertEquals("Studio-Desktop", parsed.pcName)
        assertNull(QrPairingPayload.parse("https://invalid.example.com"))

        val mixedCase = QrPairingPayload.parse("DroidCamX://PAIR?host=%20192.168.1.99%20&port=47471&token=%20tok123%20&name=MyPC")
        assertNotNull(mixedCase)
        assertEquals("192.168.1.99", mixedCase!!.host)
        assertEquals("tok123", mixedCase.token)
        assertEquals("MyPC", mixedCase.pcName)

        val newScheme = QrPairingPayload.parse("lenslink://pair?host=192.168.1.77&port=47471&token=newtok&name=LensPC")
        assertNotNull(newScheme)
        assertEquals("192.168.1.77", newScheme!!.host)
        assertEquals("newtok", newScheme.token)
        assertEquals("LensPC", newScheme.pcName)
    }

    @Test
    fun `manual ip validation rejects blank host and out of range port`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = DroidCamViewModel(app)
        assertFalse(vm.connectManual("", 47471, ""))
        assertFalse(vm.connectManual("192.168.1.10", 0, ""))
        assertFalse(vm.connectManual("192.168.1.10", 70000, ""))
    }

    @Test
    fun `navigation across studio connect history settings and theme switching works`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = DroidCamViewModel(app)

        composeTestRule.setContent {
            DroidCamXTheme {
                DroidCamNavHost(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("studio_quick_theme_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("studio_theme_blush").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("start_stop_webcam_button")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_connect").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Connect to Windows PC").assertIsDisplayed()

        // Test inline validation on invalid port
        composeTestRule.onNodeWithTag("manual_ip_input").performScrollTo().performTextReplacement("192.168.1.50")
        composeTestRule.onNodeWithTag("manual_port_input").performScrollTo().performTextReplacement("99999")
        composeTestRule.onNodeWithTag("manual_wifi_connect_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Port must be between 1 and 65535").assertIsDisplayed()

        composeTestRule.onNodeWithTag("mode_tab_usb").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("USB ADB Tunnel Status").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("mode_tab_bluetooth").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Discovery & Remote Control Mode").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_history").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Saved PCs & History").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()

        // Verify all new glass themes render and are selectable
        listOf("cream", "blush", "mint", "light", "night").forEach { key ->
            composeTestRule.onNodeWithTag("theme_chip_$key").performScrollTo().performClick()
            composeTestRule.waitForIdle()
        }
        composeTestRule.onNodeWithTag("settings_abr_switch").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h600dp-xhdpi")
    fun `tablet screen renders side-by-side studio and navigation rail`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = DroidCamViewModel(app)

        composeTestRule.setContent {
            DroidCamXTheme {
                DroidCamNavHost(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("start_stop_webcam_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_connect").assertIsDisplayed()
    }
}
