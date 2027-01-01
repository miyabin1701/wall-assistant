package com.radikkoplayer

import com.radikkoplayer.security.DarkSwitch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkSwitchTest {
    @Test fun darkOnlyAfterHold() {
        val d = DarkSwitch(30_000)
        assertFalse(d.update(1f, 5f, 0))
        assertTrue(d.waiting)
        assertFalse(d.check(29_999))
        assertTrue(d.check(30_000))   // センサーの値が変わらなくても、時間が来れば暗い
        assertFalse(d.waiting)
    }

    @Test fun shortDarknessIsIgnored() {
        val d = DarkSwitch(30_000)
        d.update(1f, 5f, 0)
        assertFalse(d.update(40f, 5f, 10_000))
        assertFalse(d.check(40_000))
    }

    @Test fun staysDarkUntilClearlyBright() {
        val d = DarkSwitch(30_000)
        d.update(1f, 5f, 0)
        assertTrue(d.check(30_000))
        assertTrue(d.update(10f, 5f, 31_000))   // しきい値を少し超えただけでは戻さない
        assertFalse(d.update(12f, 5f, 32_000))
    }
}
