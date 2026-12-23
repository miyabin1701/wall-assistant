package com.radikkoplayer.security

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * ガラスの割れる音などの「高い音を含む衝撃音」を見つける（20ms ごとに判定）
 * 1. 立ち上がり: 周りの音（背景）より sensitivityDb 以上大きく、高い音の割合も多い
 * 2. 続き: その後 0.3 秒の間に高い音を含む大きめの音（破片の音・響き）が続く
 * ドアを閉める音のような低い「ドン」は高い音が少ないので通りにくい。
 * 物を落とした音など、誤検知はゼロにはならない
 */
class GlassBreakDetector(var sensitivityDb: Double = 30.0) {
    data class Frame(val db: Double, val hf: Double, val background: Double)

    private var background = -70.0
    private var onsetFrames = 0        // 立ち上がりからの経過フレーム（0 = 待機中）
    private var tailHits = 0

    /** 1フレーム（16bit PCM）を解析し、検知したら true */
    fun process(pcm: ShortArray, len: Int): Pair<Frame, Boolean> {
        var sum = 0.0
        var diffSum = 0.0
        var prev = pcm[0].toDouble()
        for (i in 0 until len) {
            val x = pcm[i].toDouble()
            sum += x * x
            val d = x - prev
            diffSum += d * d
            prev = x
        }
        val rms = sqrt(sum / len)
        val db = 20 * log10(max(rms, 1.0) / 32768.0)
        // 1つ前との差のエネルギー比: 低い音ほど 0 に近く、高い音ほど大きい（白色雑音で約 0.5）
        val hf = if (sum > 0) (diffSum / (4 * sum)).coerceIn(0.0, 1.0) else 0.0
        val frame = Frame(db, hf, background)

        var detected = false
        if (onsetFrames == 0) {
            if (db - background >= sensitivityDb && db > -40 && hf > 0.25) {
                onsetFrames = 1
                tailHits = 0
            } else {
                // 背景はゆっくり追う（大きな音に引っ張られないよう上がる時はさらに遅く）
                background += (db - background) * (if (db > background) 0.005 else 0.02)
            }
        } else {
            onsetFrames++
            if (db - background >= sensitivityDb - 15 && hf > 0.2) tailHits++
            if (tailHits >= 4) { detected = true; onsetFrames = 0 }
            else if (onsetFrames > 15) onsetFrames = 0   // 0.3 秒続かなければ一発音として捨てる
        }
        return frame to detected
    }
}
