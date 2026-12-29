package com.radikkoplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpChangeWatchTest {
    @Test fun firstAddressIsNotAChange() = assertFalse(IpChangeWatch().changed("192.168.0.20"))

    @Test fun sameAddressIsNotAChange() {
        val w = IpChangeWatch()
        w.changed("192.168.0.20")
        assertFalse(w.changed("192.168.0.20"))
    }

    @Test fun newAddressIsAChangeOnce() {
        val w = IpChangeWatch()
        w.changed("192.168.0.20")
        assertTrue(w.changed("192.168.0.21"))
        assertFalse(w.changed("192.168.0.21"))
    }

    @Test fun addressMissingWhileSwitchingIsIgnored() {
        val w = IpChangeWatch()
        w.changed("192.168.0.20")
        assertFalse(w.changed(null))
        assertTrue(w.changed("192.168.0.21"))
    }

    @Test fun sameAddressAfterDropIsNotAChange() {
        val w = IpChangeWatch()
        w.changed("192.168.0.20")
        w.changed(null)
        assertFalse(w.changed("192.168.0.20"))
    }
}
