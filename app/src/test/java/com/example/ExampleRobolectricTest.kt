package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.protocol.QrPairingPayload
import com.example.ui.DroidCamViewModel
import com.example.ui.navigation.DroidCamNavHost
import com.example.ui.theme.DroidCamXTheme
import org.junit.Assert.assertEquals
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
    fun `app name matches DroidCamX`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("DroidCamX", context.getString(R.string.app_name))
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
    }

    @Test
    fun `navigation across studio connect history and settings works`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = DroidCamViewModel(app)

        composeTestRule.setContent {
            DroidCamXTheme {
                DroidCamNavHost(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("start_stop_webcam_button")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_connect").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Connect to Windows PC").assertIsDisplayed()

        composeTestRule.onNodeWithTag("mode_tab_usb").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("USB ADB Tunnel Status").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("mode_tab_bluetooth").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Discovery & Remote Control Mode").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_history").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Saved PCs & History").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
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
