package com.radikkoplayer

import com.radikkoplayer.ui.rainColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NightRainColorTest {
    private fun mix(base: Int, rain: Int): Int {
        var out = 0xFF shl 24
        for (s in intArrayOf(16, 8, 0)) out = out or (((((base shr s) and 0xFF) * 0.4f) + ((rain shr s) and 0xFF) * 0.6f).toInt() shl s)
        return out
    }

    @Test fun noRainIsTransparent() = assertEquals(0, rainColor(0xFFEEDDCC.toInt(), 0xFFEEDDCC.toInt()))

    @Test fun recoversRainColor() {
        // 気象庁の凡例に近い色（弱い雨の水色〜強い雨の赤）
        for (base in listOf(0xFFFFFFFF.toInt(), 0xFFBED2FF.toInt(), 0xFF333333.toInt()))
            for (rain in listOf(0xFFA0D2FF.toInt(), 0xFF218CFF.toInt(), 0xFFFAF500.toInt(), 0xFFFF2800.toInt())) {
                val got = rainColor(base, mix(base, rain))
                for (s in intArrayOf(16, 8, 0))
                    assertTrue(Math.abs(((got shr s) and 0xFF) - ((rain shr s) and 0xFF)) <= 2)
            }
    }
}
