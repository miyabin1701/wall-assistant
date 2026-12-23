package com.radikkoplayer.security

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.util.Log
import com.radikkoplayer.data.weather.HomeAssistant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * 警報音を外部スピーカーで鳴らす（タブレット本体のスピーカーでは鳴らさない＝場所を悟られにくくする）
 * - Bluetooth スピーカー: 設定で選んだ機器がつながっている時だけ、その機器に出す
 *   途中で切れても Android が本体スピーカーへ切り替えて鳴らさないよう、出力先が違えば即止める。
 *   つながり直したら次の段階から鳴らし直す
 * - Google Home など: Home Assistant の media_player にタブレットの窓口の URL を渡して再生させる
 * - 最初は小さく、止められなければ 10 秒ごとに大きくする
 */
object AlarmPlayer {
    private const val TAG = "AlarmPlayer"
    private const val RATE = 16_000
    private const val ROUND_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var track: AudioTrack? = null
    @Volatile private var btLevel = 0f
    private var btAddress = ""
    private var deviceCallback: AudioDeviceCallback? = null
    private var musicVolumeBefore = -1
    private val haVolumeBefore = mutableMapOf<String, Double>()

    /** Google Home に渡すサイレン音の合言葉（鳴らしている間だけ有効） */
    @Volatile var castKey: String? = null
        private set

    /** サイレン音（ウー・ウーと上下する音を 6 秒） */
    val sirenPcm: ShortArray by lazy {
        val n = RATE * 6
        var phase = 0.0
        ShortArray(n) { i ->
            val t = i.toDouble() / RATE
            val f = 900 + 500 * sin(2 * PI * 0.5 * t)       // 2 秒周期で 400〜1400Hz
            phase += 2 * PI * f / RATE
            (sin(phase) * 26000).toInt().toShort()
        }
    }

    /** Google Home 向けの WAV ファイル */
    val sirenWav: ByteArray by lazy {
        val data = ByteBuffer.allocate(sirenPcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        sirenPcm.forEach { data.putShort(it) }
        val out = ByteArrayOutputStream()
        fun le32(v: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
        fun le16(v: Int) = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array()
        out.write("RIFF".toByteArray()); out.write(le32(36 + data.capacity())); out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); out.write(le32(16)); out.write(le16(1)); out.write(le16(1))
        out.write(le32(RATE)); out.write(le32(RATE * 2)); out.write(le16(2)); out.write(le16(16))
        out.write("data".toByteArray()); out.write(le32(data.capacity())); out.write(data.array())
        out.toByteArray()
    }

    val playing get() = job?.isActive == true

    /** 選んだ BT スピーカーが今つながっていれば、その出力先 */
    fun btDevice(context: Context, address: String): AudioDeviceInfo? {
        if (address.isBlank()) return null
        return context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP && it.address.equals(address, true) }
    }

    /**
     * 鳴らし始める
     * @param castUrl Google Home に再生させる URL の頭（例 http://192.168.0.20:8765/alarm.wav）。null なら使わない
     */
    fun start(context: Context, settings: SecuritySettings, castUrl: String?) {
        if (playing) return
        val app = context.applicationContext
        castKey = java.util.UUID.randomUUID().toString().replace("-", "")
        job = scope.launch {
            var level = settings.startVolume.coerceIn(0.05f, 1f)
            btAddress = settings.btAddress
            if (btAddress.isNotBlank()) watchBtDevice(app)
            val players = settings.haPlayers
            if (players.isNotEmpty() && castUrl != null) {
                players.forEach { e -> (HomeAssistant.attribute(app, e, "volume_level") as? Number)?.let { haVolumeBefore[e] = it.toDouble() } }
            }
            while (isActive) {
                Log.i(TAG, "alarm round volume=$level")
                btLevel = level
                if (btAddress.isNotBlank()) {
                    val bt = btDevice(app, btAddress)
                    if (track == null && bt != null) startBt(app, bt)
                    else if (track == null) Log.w(TAG, "BT speaker not connected")
                    else checkRoute(app)
                }
                if (players.isNotEmpty() && castUrl != null) {
                    val ids = JSONArray(players)
                    HomeAssistant.callService(app, "media_player", "volume_set",
                        JSONObject().put("entity_id", ids).put("volume_level", level.toDouble()))
                    HomeAssistant.callService(app, "media_player", "play_media",
                        JSONObject().put("entity_id", ids)
                            .put("media_content_id", "$castUrl?k=$castKey&r=${System.currentTimeMillis()}")
                            .put("media_content_type", "music"))
                }
                delay(ROUND_MS)
                if (settings.escalate) level = (level + 0.15f).coerceAtMost(1f)
            }
        }
    }

    /**
     * BT スピーカーに出す。出力先が本当にそのスピーカーだと確かめるまでは音量 0 で再生しておき、
     * 違う所（本体スピーカー）に出ていたら鳴らさずに止める
     */
    @Synchronized
    private fun startBt(context: Context, device: AudioDeviceInfo) {
        val am = context.getSystemService(AudioManager::class.java)
        // BT スピーカー側の音量はタブレットの音楽の音量で決まるので最大にし、段階は再生の音量で付ける
        if (musicVolumeBefore < 0) musicVolumeBefore = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0) }
        val pcm = sirenPcm
        track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build().apply {
                write(pcm, 0, pcm.size)
                setLoopPoints(0, pcm.size, -1)
                setPreferredDevice(device)
                setVolume(0f)
                addOnRoutingChangedListener(AudioRouting.OnRoutingChangedListener { checkRoute(context) }, null)
                play()
            }
        Log.i(TAG, "BT alarm on ${device.productName}")
        checkRoute(context)
    }

    /** 出力先が選んだ BT スピーカーなら音量を付け、違えば（本体スピーカーなど）即止める */
    @Synchronized
    private fun checkRoute(context: Context) {
        val t = track ?: return
        val routed = t.routedDevice
        when {
            routed == null -> t.setVolume(0f)       // まだ決まっていない（決まれば呼び直される）
            routed.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP && routed.address.equals(btAddress, true) -> t.setVolume(btLevel)
            else -> {
                Log.w(TAG, "alarm routed to ${routed.productName} type=${routed.type}, not the BT speaker -> stop")
                releaseBt(context)
            }
        }
    }

    /** BT の音を止めて、上げた音楽の音量を元に戻す（本体スピーカーで大きな音が出ないように） */
    @Synchronized
    private fun releaseBt(context: Context) {
        track?.runCatching { setVolume(0f); stop(); release() }
        track = null
        if (musicVolumeBefore >= 0) {
            runCatching { context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_MUSIC, musicVolumeBefore, 0) }
            musicVolumeBefore = -1
        }
    }

    /** BT スピーカーが外れたらすぐ止める。つながり直したら次の段階で鳴らし直す */
    private fun watchBtDevice(context: Context) {
        val am = context.getSystemService(AudioManager::class.java)
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                if (removed.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP && it.address.equals(btAddress, true) }) {
                    Log.w(TAG, "BT speaker disconnected during alarm -> stop BT output")
                    releaseBt(context)
                }
            }
        }
        deviceCallback = cb
        am.registerAudioDeviceCallback(cb, android.os.Handler(android.os.Looper.getMainLooper()))
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        job?.cancel(); job = null
        castKey = null
        deviceCallback?.let { app.getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(it) }
        deviceCallback = null
        releaseBt(app)
        val settings = SecuritySettings.load(app)
        if (settings.haPlayers.isNotEmpty()) scope.launch {
            HomeAssistant.callService(app, "media_player", "media_stop", JSONObject().put("entity_id", JSONArray(settings.haPlayers)))
            haVolumeBefore.forEach { (e, v) ->
                HomeAssistant.callService(app, "media_player", "volume_set", JSONObject().put("entity_id", e).put("volume_level", v))
            }
            haVolumeBefore.clear()
        }
    }
}
