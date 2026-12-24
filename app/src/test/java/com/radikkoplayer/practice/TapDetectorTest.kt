package com.radikkoplayer.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class TapDetectorTest {
    private val rate = 16_000

    /** 音（-1..1 の関数）を 10ms ずつ渡し、見つけた時刻（ms）を返す */
    private fun run(seconds: Double, sensitivity: Double = 25.0, signal: (Double) -> Double): List<Long> {
        val d = TapDetector(sensitivity, rate)
        val n = (seconds * rate).toInt()
        val frame = ShortArray(d.frameSize)
        val hits = mutableListOf<Long>()
        val rnd = Random(1)
        var i = 0
        while (i + frame.size <= n) {
            for (k in frame.indices) {
                val t = (i + k).toDouble() / rate
                val x = signal(t) + rnd.nextDouble(-1.0, 1.0) * 0.0005   // 静かな部屋の雑音（約 -70dB）
                frame[k] = (x.coerceIn(-1.0, 1.0) * 32767).toInt().toShort()
            }
            d.process(frame, frame.size).second?.let { hits += it }
            i += frame.size
        }
        return hits
    }

    /** 払い・手拍子: at 秒で一瞬大きくなり、約 30ms で消える雑音 */
    private fun tap(t: Double, at: Double, amp: Double = 0.5): Double {
        if (t < at) return 0.0
        val noise = sin(t * 12345.678) * sin(t * 7777.7)   // 決まった形の雑音
        return amp * exp(-(t - at) / 0.03) * noise
    }

    /** 読み上げの声に似た音: ゆっくり立ち上がり、母音が続く（200Hz と倍音、50ms で立ち上がる） */
    private fun voice(t: Double, from: Double, to: Double, amp: Double = 0.4): Double {
        if (t < from || t > to) return 0.0
        val env = min(1.0, (t - from) / 0.05) * min(1.0, (to - t) / 0.05)
        return amp * env * (0.6 * sin(2 * PI * 200 * t) + 0.3 * sin(2 * PI * 400 * t) + 0.1 * sin(2 * PI * 600 * t))
    }

    @Test fun findsOneTap() {
        val hits = run(3.0) { t -> tap(t, 2.0) }
        assertEquals(1, hits.size)
        assertTrue("時刻 ${hits[0]}", hits[0] in 1990L..2020L)
    }

    @Test fun ignoresSustainedVoice() {
        // 1〜2.5 秒と 3〜4 秒に声（読み上げ）
        val hits = run(5.0) { t -> voice(t, 1.0, 2.5) + voice(t, 3.0, 4.0) }
        assertTrue("声で反応した: $hits", hits.isEmpty())
    }

    @Test fun findsTapDuringVoice() {
        // 声の最中に払い（声より大きい）
        val hits = run(5.0) { t -> voice(t, 1.0, 4.0, amp = 0.05) + tap(t, 2.5, amp = 0.8) }
        assertEquals("$hits", 1, hits.size)
    }

    @Test fun quietTapIgnoredWithLowSensitivity() {
        val soft = run(3.0, sensitivity = 40.0) { t -> tap(t, 2.0, amp = 0.01) }
        assertTrue(soft.isEmpty())
        val sensitive = run(3.0, sensitivity = 15.0) { t -> tap(t, 2.0, amp = 0.01) }
        assertEquals(1, sensitive.size)
    }

    @Test fun findsTwoClaps() {
        val hits = run(4.0) { t -> tap(t, 2.0) + tap(t, 2.35) }
        assertEquals("$hits", 2, hits.size)
    }

    @Test fun doubleTapNeedsQuietBeforeAndShortGap() {
        val d = DoubleTap()
        assertFalse(d.onTap(10_000))
        assertTrue(d.onTap(10_350))          // 静かな後の 2 回
        assertFalse(d.onTap(20_000))
        assertFalse(d.onTap(21_500))         // 間が長すぎ
        assertFalse(d.onTap(30_000))
        assertFalse(d.onTap(30_050))         // 間が短すぎ（同じ音の響き）
        // 続けて叩いている最中（1 回目の前が静かでない）は数えない
        val e = DoubleTap()
        assertFalse(e.onTap(1_000))
        assertFalse(e.onTap(1_100))
        assertFalse(e.onTap(1_400))
    }
}
