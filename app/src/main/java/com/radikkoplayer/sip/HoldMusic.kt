package com.radikkoplayer.sip

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 保留音（発信番号＝アカウントごとに設定）
 * - アプリで流す: 保留中は相手に WAV を繰り返し流す（ひかり電話ルーター直結でも鳴る）
 * - 交換機に任せる: sendonly の re-INVITE を送るだけ（FreePBX などで保留音を設定している場合）
 * - 無音: マイクを切るだけ
 * PJSIP の WAV プレーヤーは 16bit PCM しか読めないので、ユーザーが選んだ曲は 16kHz モノラルの WAV に変換して持つ
 */
object HoldMusic {
    private const val TAG = "HoldMusic"
    private const val PREFS = "sip_connection"
    const val MODE_APP = 0
    const val MODE_PBX = 1
    const val MODE_SILENT = 2
    private const val RATE = 16000
    private const val MAX_SECONDS = 300          // 取り込む長さの上限（保留音には十分）

    private fun dir(context: Context) = File(context.filesDir, "hold").apply { mkdirs() }
    private fun customFile(context: Context, slot: Int) = File(dir(context), "acc$slot.wav")
    private fun defaultFile(context: Context) = File(dir(context), "default_v1.wav")

    fun mode(context: Context, slot: Int): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("hold_mode$slot", MODE_APP)

    /** 選んだ曲の名前。空なら既定の保留音 */
    fun customName(context: Context, slot: Int): String =
        if (customFile(context, slot).exists())
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("hold_name$slot", "").orEmpty().ifBlank { "選んだ曲" }
        else ""

    fun setMode(context: Context, slot: Int, mode: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("hold_mode$slot", mode).apply()
        apply(context, slot)
    }

    /** 実際に流す WAV（選んだ曲が無ければ既定の保留音） */
    fun wavFile(context: Context, slot: Int): File =
        customFile(context, slot).takeIf { it.exists() } ?: defaultFile(context)

    fun apply(context: Context, slot: Int) =
        SipManager.nativeSetHoldMode(slot, mode(context, slot), wavFile(context, slot).absolutePath)

    fun applyAll(context: Context) {
        (0 until MAX_SIP_LINES).forEach { apply(context, it) }
        // 既定の保留音は初回だけ合成する（タブレットで数秒かかるので起動を止めないよう裏で）
        val def = defaultFile(context)
        if (!def.exists()) Thread {
            val tmp = File(def.parentFile, "default.tmp")
            writeDefault(tmp)
            tmp.renameTo(def)
        }.start()
    }

    fun resetToDefault(context: Context, slot: Int) {
        customFile(context, slot).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("hold_name$slot").apply()
        apply(context, slot)
    }

    /** 端末の音声ファイル（MP3・AAC・WAV など Android が読めるもの）を保留音として取り込む。重いので IO スレッドで呼ぶ */
    fun import(context: Context, slot: Int, uri: Uri, name: String): Boolean {
        val pcm = runCatching { decodeToMono16k(context, uri) }
            .onFailure { Log.e(TAG, "decode failed $uri", it) }.getOrNull()
        if (pcm == null || pcm.isEmpty()) return false
        val tmp = File(dir(context), "acc$slot.tmp")
        writeWav(tmp, pcm)
        val dst = customFile(context, slot)
        dst.delete()
        if (!tmp.renameTo(dst)) return false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("hold_name$slot", name).apply()
        apply(context, slot)
        Log.i(TAG, "imported acc$slot: $name (${pcm.size / RATE}s)")
        return true
    }

    // ---- 試聴（タブレットのスピーカーで鳴らす） ----
    private var preview: android.media.MediaPlayer? = null

    fun isPreviewing() = preview != null

    fun togglePreview(context: Context, slot: Int, onEnd: () -> Unit) {
        if (stopPreview()) { onEnd(); return }
        preview = android.media.MediaPlayer().apply {
            setDataSource(wavFile(context, slot).absolutePath)
            setOnCompletionListener { stopPreview(); onEnd() }
            prepare()
            start()
        }
    }

    fun stopPreview(): Boolean {
        val p = preview ?: return false
        runCatching { p.stop() }
        p.release()
        preview = null
        return true
    }

    // ---- 既定の保留音: オルゴール風の短い自作フレーズ（約11秒で繰り返し。著作権の心配なし） ----
    private fun writeDefault(file: File) {
        val beat = 0.35
        val melody = intArrayOf(
            72, 76, 79, 76, 74, 77, 81, 79, 76, 74, 72, 74, 76, 0, 0, 0,
            69, 72, 76, 72, 74, 77, 79, 77, 76, 74, 71, 74, 72, 0, 0, 0
        )
        val bass = intArrayOf(48, 50, 45, 48, 45, 50, 43, 48)   // 4拍ごと
        val total = (melody.size * beat * RATE).toInt()
        val mix = DoubleArray(total)
        fun bell(midi: Int, startSec: Double, decay: Double, gain: Double) {
            val f = 440.0 * 2.0.pow((midi - 69) / 12.0)
            val start = (startSec * RATE).toInt()
            for (i in 0 until total) {
                val t = i.toDouble() / RATE
                // 曲の最後で鳴り終わらなかった余韻は頭に回して、繰り返しのつなぎ目を自然にする
                val idx = (start + i) % total
                val env = exp(-t / decay) * (1 - exp(-t * 400))
                if (t > 0.05 && env < 0.001) break
                mix[idx] += gain * env * (sin(2 * PI * f * t) + 0.25 * sin(4 * PI * f * t) + 0.08 * sin(6 * PI * f * t))
            }
        }
        melody.forEachIndexed { i, m -> if (m > 0) bell(m, i * beat, 0.5, 0.30) }
        bass.forEachIndexed { i, m -> bell(m, i * 4 * beat, 1.2, 0.22) }
        val peak = mix.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-9)
        val pcm = ShortArray(total) { (mix[it] / peak * 0.45 * Short.MAX_VALUE).roundToInt().toShort() }
        writeWav(file, pcm)
    }

    internal fun writeWav(file: File, pcm: ShortArray) {
        val data = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        pcm.forEach { data.putShort(it) }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size * 2); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(pcm.size * 2)
        }
        RandomAccessFile(file, "rw").use { it.setLength(0); it.write(header.array()); it.write(data.array()) }
    }

    /** MediaCodec でデコードし、モノラルに混ぜて 16kHz へ間引き／補間する */
    internal fun decodeToMono16k(context: Context, uri: Uri): ShortArray? {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: run { extractor.release(); return null }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()

        var srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var floatPcm = false
        val mono = FloatArrayBuilder()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        while (!outputDone && mono.size < srcRate.toLong() * MAX_SECONDS) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(inIdx)!!, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, 10_000)
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val of = codec.outputFormat
                srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                floatPcm = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            } else if (outIdx >= 0) {
                val buf = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.LITTLE_ENDIAN)
                buf.position(info.offset); buf.limit(info.offset + info.size)
                if (floatPcm) {
                    val fb = buf.asFloatBuffer()
                    while (fb.remaining() >= channels) {
                        var s = 0f; repeat(channels) { s += fb.get() }; mono.add(s / channels)
                    }
                } else {
                    val sb = buf.asShortBuffer()
                    while (sb.remaining() >= channels) {
                        var s = 0f; repeat(channels) { s += sb.get() / 32768f }; mono.add(s / channels)
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }
        codec.stop(); codec.release(); extractor.release()

        val src = mono.toArray()
        if (src.isEmpty()) return null
        val outLen = (src.size.toLong() * RATE / srcRate).toInt()
        val step = srcRate.toDouble() / RATE
        // 電話の音量に合わせて少し下げる（大きすぎる曲で相手が驚かないように）
        return ShortArray(outLen) { i ->
            val pos = i * step
            val a = pos.toInt().coerceAtMost(src.size - 1)
            val v = if (step > 1) {
                // 間引く時は区間の平均を取って折り返し雑音を減らす
                val end = ((i + 1) * step).toInt().coerceIn(a + 1, src.size)
                var s = 0f; for (k in a until end) s += src[k]; s / (end - a)
            } else {
                val b = (a + 1).coerceAtMost(src.size - 1)
                src[a] + (src[b] - src[a]) * (pos - a).toFloat()
            }
            (v * 0.6f * Short.MAX_VALUE).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private class FloatArrayBuilder {
        private var data = FloatArray(1 shl 16)
        var size = 0; private set
        fun add(v: Float) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }
        fun toArray() = data.copyOf(size)
    }
}
