package com.yunduo.stretchbox.adb

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress

class AdbDiscoveryTest {
    @Test fun choosesALocalAddressEvenWhenFirstAdvertisementIsRemote() {
        val other = InetAddress.getByName("192.0.2.1")
        val ipv4 = InetAddress.getByName("127.0.0.1")
        val ipv6 = InetAddress.getByName("::1")
        val hosts = listOf(other, ipv6, ipv4)
        assertEquals(AdbEndpoint("127.0.0.1", 37551), AdbMdns.chooseLocal(hosts, 37551) { it != other })
        assertEquals(ipv6.hostAddress, AdbMdns.chooseLocal(hosts, 37551) { it == ipv6 }?.host)
        assertNull(AdbMdns.chooseLocal(hosts, 37551) { false })
        assertNull(AdbMdns.chooseLocal(hosts, 0) { true })
    }
}
