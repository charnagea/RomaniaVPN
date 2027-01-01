package com.charnagea.romaniavpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private fun file(name: String? = "RO-FREE#7", allowed: String = "0.0.0.0/0, ::/0", extra: String = "") = """
        [Interface]
        # Key for phone
        # VPN Accelerator = on
        PrivateKey = AAAA
        Address = 10.2.0.2/32
        DNS = 10.2.0.1
        $extra

        [Peer]
        ${if (name == null) "" else "# $name"}
        PublicKey = BBBB
        AllowedIPs = $allowed
        Endpoint = 192.0.2.1:51820
    """.trimIndent()

    private fun ok(text: String) = ServerFile.check(text) as ServerFile.Result.Ok
    private fun rejected(text: String) = (ServerFile.check(text) as ServerFile.Result.Rejected).why

    @Test fun acceptsRomanianServers() {
        assertEquals("RO-FREE#7", ok(file()).label)
        assertEquals("RO#12", ok(file("RO#12")).label)
        assertEquals("RO#12-TOR", ok(file("RO#12-TOR")).label)
        assertEquals("CH-RO#1", ok(file("CH-RO#1")).label)
    }

    @Test fun rejectsOtherCountries() {
        for (name in listOf("NL-FREE#3", "US-FREE#14", "US-NY#45", "CH-NL#1", "JP-FREE#2")) {
            assertTrue(name, rejected(file(name)).startsWith("$name isn't in Romania"))
        }
    }

    @Test fun acceptsFilesWithoutAName() = assertNull(ok(file(null)).label)

    @Test fun surviveWindowsLineEndsAndByteOrderMark() {
        assertEquals("RO-FREE#7", ok("\uFEFF" + file().replace("\n", "\r\n")).label)
    }

    @Test fun rejectsWrongFiles() {
        assertTrue(rejected("client\ndev tun\nremote 1.2.3.4 1194").contains("OpenVPN"))
        assertTrue(rejected("hello").contains("isn't a WireGuard file"))
        assertTrue(rejected("").contains("isn't a WireGuard file"))
        assertTrue(rejected("[Interface]\nPrivateKey = A").contains("no server"))
    }

    @Test fun rejectsPartialTunnels() {
        assertTrue(rejected(file(allowed = "10.2.0.0/24")).contains("part of your traffic"))
    }

    @Test fun rejectsSeveralServers() {
        assertTrue(rejected(file() + "\n[Peer]\nPublicKey = C\nAllowedIPs = 10.0.0.0/8\nEndpoint = 192.0.2.2:1").contains("2 servers"))
    }

    @Test fun dropsDesktopOnlyLines() {
        val text = ok(file(extra = "PostUp = iptables -A x\nTable = off")).text
        assertFalse(text.contains("PostUp"))
        assertFalse(text.contains("Table"))
        assertTrue(text.contains("PrivateKey = AAAA"))
    }

    @Test fun readsTheTraceAnswer() {
        val body = "fl=1\nh=www.cloudflare.com\nip=192.0.2.44\nts=1.2\nloc=RO\ntls=TLSv1.3\nwarp=off\n"
        assertEquals(PublicIp("192.0.2.44", "RO"), parseTrace(body))
        assertEquals(PublicIp("2001:db8::1", null), parseTrace("ip=2001:db8::1\nloc=XX"))
        assertEquals(PublicIp("192.0.2.44", null), parseTrace("ip=192.0.2.44\nloc=T1"))
        assertNull(parseTrace("<html>login</html>"))
    }

    @Test fun saysWhenTheIpIsNotRomanian() {
        assertEquals("Your IP is Romanian" to "192.0.2.44", describe(Status.On(PublicIp("192.0.2.44", "RO"))))
        assertTrue(describe(Status.On(PublicIp("192.0.2.44", "NL"))).second.contains("Netherlands"))
        assertEquals("Connected", describe(Status.On(null)).first)
    }
}
