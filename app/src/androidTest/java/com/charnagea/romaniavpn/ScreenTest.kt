package com.charnagea.romaniavpn

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Takes a picture of every state of the screen. */
@RunWith(AndroidJUnit4::class)
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private data class Look(val status: Status, val server: Server?, val note: Note? = null)

    @Test fun everyState() {
        val ro = Server("RO-FREE#7")
        val looks = linkedMapOf(
            "1-setup" to Look(Status.Off, null),
            "2-setup-wrong-file" to Look(Status.Off, null, Note("NL-FREE#3 isn't in Romania. Pick a server whose name starts with RO.", true)),
            "3-off" to Look(Status.Off, ro, Note("Server added. You can delete the file from Downloads now.", false)),
            "4-on" to Look(Status.On(PublicIp("192.0.2.44", "RO")), ro),
            "5-not-romania" to Look(Status.On(PublicIp("192.0.2.44", "NL")), ro),
            "6-no-answer" to Look(Status.NoAnswer, ro),
            "7-failed" to Look(Status.Failed("Couldn't find the server. Check that the phone is online."), Server(null)),
        )
        var look by mutableStateOf(looks.values.first())
        var taps = 0
        rule.activityRule.scenario.onActivity { }
        rule.setContent { AppTheme { MainScreen(look.status, look.server, look.note, { taps++ }, {}, {}, {}) } }
        val folder = File(rule.activity.getExternalFilesDir(null), "screens").apply { mkdirs() }
        for ((name, next) in looks) {
            look = next
            rule.waitForIdle()
            val image = rule.onRoot().captureToImage().asAndroidBitmap()
            File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        look = looks.getValue("4-on")
        rule.onNodeWithText("Your IP is Romanian", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Turn off").performClick()
        assertEquals(1, taps)
    }
}
