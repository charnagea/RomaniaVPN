package com.charnagea.romaniavpn

import android.net.VpnService
import android.util.Base64
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetSocketAddress
import java.net.Socket

/** Runs against a real WireGuard server that scripts/emulator_test.sh starts next to the emulator. */
@RunWith(AndroidJUnit4::class)
class TunnelTest {
    private val arguments = InstrumentationRegistry.getArguments()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
    private val vpn = app.vpn

    private fun file(name: String) = String(Base64.decode(arguments.getString(name)!!, Base64.NO_WRAP))

    private fun await(seconds: Long, what: (Status) -> Boolean): Status = runBlocking {
        withTimeout(seconds * 1000) { vpn.status.first(what) }
    }.also { Log.i("TunnelTest", "status: $it") }

    /** True if something on the internet can be reached without using the VPN's DNS. */
    private fun online(): Boolean = try {
        Socket().use { it.connect(InetSocketAddress("1.1.1.1", 443), 4_000) }
        true
    } catch (_: Exception) {
        false
    }

    @Before fun allowed() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        repeat(10) {
            if (VpnService.prepare(app) == null) return
            automation.executeShellCommand("appops set ${app.packageName} ACTIVATE_VPN allow").close()
            Thread.sleep(1_000)
        }
        assertNull("the VPN permission couldn't be granted", VpnService.prepare(app))
    }

    @Before @After fun off() {
        vpn.disconnect()
        await(10) { it == Status.Off }
    }

    @Test fun connectsAndReportsTheAddress() {
        assertNull(vpn.import(file("good")))
        assertEquals("RO-FREE#1", vpn.server.value?.label)
        repeat(3) { round ->
            vpn.connect()
            val on = await(30) { it is Status.On && it.seen != null } as Status.On
            assertNotNull("round $round", on.seen?.country)
            assertTrue(online())
            vpn.disconnect()
            await(10) { it == Status.Off }
        }
        assertTrue("normal internet is back", online())
    }

    @Test fun deadServerIsNotShownAsConnected() {
        assertTrue(online())
        assertNull(vpn.import(file("dead")))
        vpn.connect()
        await(25) { it == Status.NoAnswer }
        assertEquals("nothing may leak around the VPN", false, online())

        // Swapping in a working file while it is on should recover by itself.
        assertNull(vpn.import(file("good")))
        await(30) { it is Status.On && it.seen != null }
    }

    @Test fun cancelWhileConnecting() {
        assertNull(vpn.import(file("dead")))
        vpn.connect()
        Thread.sleep(1_500)
        vpn.disconnect()
        await(10) { it == Status.Off }
        Thread.sleep(3_000)
        assertEquals(Status.Off, vpn.status.value)
        assertTrue(online())
    }

    @Test fun keepsTheOldServerWhenANewFileIsRefused() {
        assertNull(vpn.import(file("good")))
        assertNotNull(vpn.import(file("good").replace("RO-FREE#1", "NL-FREE#1")))
        assertNotNull(vpn.import(file("good").replace(Regex("PrivateKey = .*"), "PrivateKey = nope")))
        assertEquals("RO-FREE#1", vpn.server.value?.label)
    }

    @Test fun savedFileIsEncryptedAndReadable() {
        val text = (ServerFile.check(file("good")) as ServerFile.Result.Ok).text
        ServerStore(app).save(text)
        assertEquals(text, ServerStore(app).load())
        val raw = app.noBackupFilesDir.resolve("server.bin").readBytes()
        assertTrue("PrivateKey" !in String(raw, Charsets.ISO_8859_1))
    }
}
