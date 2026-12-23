package com.radikkoplayer.sip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * 着信音（self-managed の通話では Telecom は鳴らしてくれないのでアプリで鳴らす）
 * - 他の回線が通話中・保留中なら着信音の代わりにキャッチホンの割り込み音（プッ、プッ）
 * - Bluetooth ヘッドセットがつながっていればヘッドセットにも流す（タブレットから離れていても聞こえるように）
 */
object CallRinger {
    private const val TAG = "CallRinger"
    private val handler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private var speakerRing: MediaPlayer? = null   // ヘッドセットがある時の本体スピーカーの着信音
    @Volatile private var ringingChannel = -1
    @Volatile private var headsetRing: MediaPlayer? = null
    private var commDeviceSet = false
    private var audioManager: AudioManager? = null

    // 割り込み音は PJSIP の通話音声に混ぜて鳴らす（ToneGenerator だと BT ヘッドセットに届かなかった）
    private val waitingBeep = object : Runnable {
        override fun run() {
            runCatching { SipManager.nativePlayWaitingBeep() }
            handler.postDelayed(this, 2_000)
        }
    }

    fun start(context: Context, channel: Int, callWaiting: Boolean) = handler.post {
        stopInternal()
        // 鳴らす前に相手が取り消していたら鳴らさない（着信直後に CANCEL が来ると一瞬鳴っていた）
        if (SipManager.channels.value.firstOrNull { it.channel == channel }?.status != "INCOMING") return@post
        ringingChannel = channel
        try {
            if (callWaiting) {
                waitingBeep.run()
            } else {
                val remote = SipManager.channels.value.firstOrNull { it.channel == channel }?.remote.orEmpty()
                val uri = RingSounds.uriFor(context, remote)
                if (startHeadsetRing(context, uri)) {
                    // ヘッドセットに流すと通話の音の経路がヘッドセットに切り替わり、ふつうの着信音も本体から鳴らなくなる。
                    // ヘッドセットを着けていない時にも気づけるよう、本体のスピーカーを指定して鳴らす
                    startSpeakerRing(context, uri)
                } else {
                    ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                        audioAttributes = AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                        isLooping = true
                        play()
                    }
                }
            }
            Log.i(TAG, "ringing ch$channel waiting=$callWaiting")
        } catch (e: Exception) {
            Log.w(TAG, "ring failed", e)
        }
    }

    /** ヘッドセットのボタンテスト: 回線の状態を見ずに、本物の着信と同じくヘッドセットと本体で鳴らす */
    fun startTest(context: Context, channel: Int) = handler.post {
        stopInternal()
        ringingChannel = channel
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        runCatching { if (startHeadsetRing(context, uri)) startSpeakerRing(context, uri) }
            .onFailure { Log.w(TAG, "test ring failed", it) }
    }

    /** ヘッドセットと本体の両方で鳴らしているか（応答を少し待つかの判断に使う） */
    fun isDualRinging(channel: Int) = channel == ringingChannel && headsetRing != null

    /** 指定チャンネルの着信音を止める（応答・拒否・取り消し時） */
    fun stop(channel: Int) = handler.post {
        if (channel == ringingChannel) stopInternal()
    }

    private fun stopInternal() {
        if (handler.hasCallbacks(waitingBeep)) runCatching { SipManager.nativeStopWaitingBeep() }
        handler.removeCallbacks(waitingBeep)
        ringtone?.stop(); ringtone = null
        speakerRing?.let { runCatching { it.stop() }; it.release() }
        speakerRing = null
        stopHeadsetRing()
        ringingChannel = -1
    }

    private fun startSpeakerRing(context: Context, uri: android.net.Uri) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val speaker = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        speakerRing = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)   // 着信音量に従う
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            setDataSource(context, uri)
            isLooping = true
            prepare()
            speaker?.let { setPreferredDevice(it) }
            start()
        }
        Log.i(TAG, "speaker ring (preferred=${speaker != null})")
    }

    // 通話用の音声経路（SCO）を先に開いて、そこへ着信音を流す。ヘッドセットが無ければ false
    // （経路を選ぶ API は Android 12 から。11 では本体だけで鳴らす）
    private fun startHeadsetRing(context: Context, uri: android.net.Uri): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return false
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        val headset = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO } ?: return false
        audioManager = am
        commDeviceSet = am.setCommunicationDevice(headset)
        headsetRing = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            setDataSource(context, uri)
            isLooping = true
            setVolume(0.35f, 0.35f)   // 耳元で鳴るので本体より小さく
            prepare()
            start()
        }
        Log.i(TAG, "headset ring on ${headset.productName} (route=$commDeviceSet)")
        return true
    }

    private fun stopHeadsetRing() {
        headsetRing?.let { runCatching { it.stop() }; it.release() }
        headsetRing = null
        // 応答して通話になったら経路はそのまま通話に使う。応答しなかった時だけ戻す
        val inCall = SipManager.channels.value.any { it.status == "CONFIRMED" || it.status == "HOLD" }
        if (commDeviceSet && !inCall && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
            runCatching { audioManager?.clearCommunicationDevice() }
        commDeviceSet = false
    }
}
