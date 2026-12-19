package com.yunduo.stretchbox.adb

import org.junit.Assert.*
import org.junit.Test

class AdbEndpointTest {
    @Test fun parsesSystemAddresses() {
        assertEquals(AdbEndpoint("192.168.1.2", 37001), AdbEndpoint.parse(" 192.168.1.2:37001 "))
        assertEquals(AdbEndpoint("::1", 65535), AdbEndpoint.parse("[::1]:65535"))
        assertEquals(AdbEndpoint("fe80::123%wlan0", 1), AdbEndpoint.parse("[fe80::123%wlan0]:1"))
    }
    @Test fun rejectsMissingOrInvalidPortsAndAddressInjection() {
        for (s in listOf("", "192.168.1.2", "localhost:0", "localhost:65536", "localhost:-1", "x:123;id", "a b:123", "[::1]", "::1:5555", "x:1\n:2")) assertNull(s, AdbEndpoint.parse(s))
    }
}
