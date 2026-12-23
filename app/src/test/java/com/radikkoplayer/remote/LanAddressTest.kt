package com.radikkoplayer.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanAddressTest {
    @Test fun acceptsLan() {
        listOf("192.168.0.22", "10.1.2.3", "172.16.0.1", "172.31.255.255", "127.0.0.1", "169.254.1.1",
            "::1", "fe80::1", "fd12:3456::1").forEach { assertTrue(it, isLanAddress(it)) }
    }

    @Test fun rejectsWan() {
        listOf("8.8.8.8", "172.32.0.1", "100.64.0.1", "2001:4860:4860::8888", "", "example.com")
            .forEach { assertFalse(it, isLanAddress(it)) }
    }
}
