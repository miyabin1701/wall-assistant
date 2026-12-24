package com.radikkoplayer.practice

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 畳を払う音・手拍子のような「一瞬で大きくなって、すぐ消える音」を見つける（10ms ごとに判定）
 *
 * 1. 立ち上がり: 直前 30ms より RISE_DB 以上、周りの音（背景）より sensitivityDb 以上大きい
 * 2. 消え方: 立ち上がりから 100〜150ms 後には、山より DECAY_DB 以上小さくなっている
 *
 * 人の声（読み上げ）は立ち上がりがゆるやかで、母音が続くので 2 で外れる。
 * 見つけたら、立ち上がりの時刻（ミリ秒）を返す。
 */
class TapDetector(
    var sensitivityDb: Double = 25.0,
    private val sampleRate: Int = 16_000,
) {
    data class Frame(val db: Double, val background: Double)

    val frameSize: Int get() = sampleRate / 100     // 10ms

    /** これまでに渡した長さ（ms）。見つけた時刻と同じ物差し */
    val elapsedMs: Long get() = frameNo * 10

    private var background = -70.0
    private val recent = DoubleArray(3) { -90.0 }   // 直前 30ms
    private var recentPos = 0
    private var frameNo = 0L

    private var onsetFrame = -1L                    // 立ち上がりのフレーム（-1 は待機中）
    private var peak = -90.0
    private var tailSum = 0.0
    private var tailCount = 0

    /** 1フレーム（10ms、16bit PCM）を渡す。叩いた音を見つけたら、その立ち上がりの時刻（ms）を返す */
    fun process(pcm: ShortArray, len: Int): Pair<Frame, Long?> {
        var sum = 0.0
        for (i in 0 until len) { val x = pcm[i].toDouble(); sum += x * x }
        val rms = if (len > 0) sqrt(sum / len) else 0.0
        val db = 20 * log10(max(rms, 1.0) / 32768.0)
        val frame = Frame(db, background)
        val now = frameNo++
        var hit: Long? = null

        if (onsetFrame < 0) {
            val before = recent.max()
            if (db - before >= RISE_DB && db - background >= sensitivityDb && db > MIN_DB) {
                onsetFrame = now
                peak = db
                tailSum = 0.0
                tailCount = 0
            } else {
                // 背景は静かな方へ早めに、うるさい方へはゆっくり追う
                background += (db - background) * (if (db < background) 0.1 else 0.003)
            }
        } else {
            val age = now - onsetFrame
            if (age <= PEAK_FRAMES) peak = max(peak, db)
            if (age in TAIL_FROM..TAIL_TO) { tailSum += db; tailCount++ }
            if (age >= TAIL_TO) {
                if (tailCount > 0 && tailSum / tailCount <= peak - DECAY_DB) hit = onsetFrame * 10
                onsetFrame = -1
            }
        }
        recent[recentPos] = db
        recentPos = (recentPos + 1) % recent.size
        return frame to hit
    }

    companion object {
        const val RISE_DB = 12.0       // 直前 30ms からの立ち上がり
        const val DECAY_DB = 12.0      // 山からの下がり方
        const val MIN_DB = -55.0       // これより小さい音は相手にしない
        const val PEAK_FRAMES = 3L     // 山を探す長さ（30ms）
        const val TAIL_FROM = 10L      // 消え方を見る範囲（100〜150ms）
        const val TAIL_TO = 15L
    }
}

/**
 * 「パン、パン」（2 回続けて叩く）を見つける。
 * 2 回の間が 150〜900ms で、1 回目の前に 1 秒以上何も鳴っていない時だけ。
 */
class DoubleTap {
    private var last = Long.MIN_VALUE / 2
    private var beforeLast = Long.MIN_VALUE / 2

    /** 叩いた音の時刻（ms）を渡す。2 回続けて叩いた 2 回目なら true */
    fun onTap(t: Long): Boolean {
        val gap = t - last
        val quietBefore = last - beforeLast
        beforeLast = last
        last = t
        if (gap in 150..900 && quietBefore >= 1000) {
            reset()
            return true
        }
        return false
    }

    fun reset() {
        last = Long.MIN_VALUE / 2
        beforeLast = Long.MIN_VALUE / 2
    }
}
