package com.radikkoplayer.sip

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 通話録音の WAV を、通話が終わった後に AAC（.m4a）へ変換する（1分 1〜2MB → 約240KB）
 * - Android 標準のエンコーダだけを使う（MP3 は標準で作れないため AAC にした）
 * - 変換できたら WAV を消す。失敗したら WAV は残す（録音一覧はどちらも再生できる）
 */
object RecordingConverter {
    private const val TAG = "RecordingConverter"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun convertLater(wav: File, onDone: (() -> Unit)? = null) {
        scope.launch {
            delay(500)   // ネイティブ側が WAV を閉じ終わるのを待つ
            runCatching { convert(wav) }.onFailure { Log.w(TAG, "convert failed: ${wav.name}", it) }
            onDone?.let { launch(Dispatchers.Main) { it() } }
        }
    }

    /** 変換されずに残った WAV（変換前にアプリが落ちた等）をまとめて変換する。録音中は何もしない */
    fun convertLeftovers(dir: File, onDone: () -> Unit) {
        if (SipManager.recording.value) return
        dir.listFiles { f -> f.extension.equals("wav", true) }?.forEach { convertLater(it, onDone) }
    }

    private fun convert(wav: File) {
        if (!wav.exists()) return
        val out = File(wav.parentFile, wav.nameWithoutExtension + ".m4a")
        val part = File(wav.parentFile, out.name + ".part")
        var written = 0
        RandomAccessFile(wav, "r").use { raf ->
            val head = ByteArray(12).also { raf.readFully(it) }
            require(String(head, 0, 4, Charsets.US_ASCII) == "RIFF" && String(head, 8, 4, Charsets.US_ASCII) == "WAVE") { "not WAV" }
            var rate = 0; var channels = 0; var bits = 0
            var dataPos = -1L; var dataLen = 0L
            while (raf.filePointer + 8 <= raf.length()) {
                val id = ByteArray(4).also { raf.readFully(it) }.toString(Charsets.US_ASCII)
                val size = Integer.reverseBytes(raf.readInt()).toLong() and 0xffffffffL
                val start = raf.filePointer
                if (id == "fmt ") {
                    val b = ByteBuffer.wrap(ByteArray(16).also { raf.readFully(it) }).order(ByteOrder.LITTLE_ENDIAN)
                    b.short; channels = b.short.toInt(); rate = b.int; b.int; b.short; bits = b.short.toInt()
                } else if (id == "data") {
                    // 閉じ損ねた WAV は大きさが 0 のままなので、ファイルの残り全部を音声とみなす
                    val remain = raf.length() - start
                    dataPos = start
                    dataLen = if (size == 0L || size > remain) remain else size
                    break
                }
                raf.seek(start + size + (size and 1))
            }
            require(dataPos >= 0 && bits == 16 && channels in 1..2 && rate > 0) { "unsupported WAV: rate=$rate ch=$channels bits=$bits" }

            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 32_000 * channels)   // 通話の声なら十分
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val muxer = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1
            val info = MediaCodec.BufferInfo()
            val frameBytes = channels * 2
            val buf = ByteArray(8_192)
            var left = dataLen
            var frames = 0L
            var inputDone = false
            raf.seek(dataPos)
            try {
                while (true) {
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val ib = codec.getInputBuffer(i)!!
                            ib.clear()
                            val n = (minOf(left, minOf(ib.capacity(), buf.size).toLong()).toInt() / frameBytes) * frameBytes
                            val pts = frames * 1_000_000L / rate
                            if (n <= 0) {
                                codec.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                raf.readFully(buf, 0, n)
                                ib.put(buf, 0, n)
                                codec.queueInputBuffer(i, 0, n, pts, 0)
                                left -= n
                                frames += n / frameBytes
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                    } else if (o >= 0) {
                        val ob = codec.getOutputBuffer(o)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && track >= 0) {
                            ob.position(info.offset); ob.limit(info.offset + info.size)
                            muxer.writeSampleData(track, ob, info)
                            written++
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            } finally {
                runCatching { codec.stop() }; codec.release()
                if (written > 0) runCatching { muxer.stop() }
                muxer.release()
            }
        }
        if (written == 0) { part.delete(); Log.w(TAG, "no audio: ${wav.name}"); return }
        check(part.renameTo(out)) { "rename failed: ${part.name}" }
        wav.delete()
        Log.i(TAG, "converted ${wav.name} -> ${out.name} (${out.length()} bytes)")
    }
}
