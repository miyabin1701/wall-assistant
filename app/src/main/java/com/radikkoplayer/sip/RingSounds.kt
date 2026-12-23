package com.radikkoplayer.sip

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * 着信音の使い分け: 話したことのある番号は「安心」、それ以外は「要注意」の音で鳴らす
 * 壁のタブレットから離れていても、音だけで出てよい電話かどうかが分かるように。
 */
object RingSounds {
    private const val TAG = "RingSounds"
    private const val FILE = "ring_sounds"
    private const val KEY_SAFE = "safe_uri"
    private const val KEY_CAUTION = "caution_uri"
    private const val RATE = 16000

    /**
     * 安心して出てよい番号か
     * ブラックリスト・過去に要注意以上と判定された番号は、話したことがあっても要注意にする
     */
    fun isSafe(number: String): Boolean {
        if (number.isBlank()) return false
        when (CallHistoryStore.kindOf(number)) {
            "white" -> return true
            "black" -> return false
        }
        if (CallHistoryStore.hasRiskAtLeast(number, 2)) return false
        return IncomingCallInspector.isExtension(number) || CallHistoryStore.hasTalkedWith(number)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun cautionFile(context: Context) = File(context.filesDir, "ring_caution.wav")

    // 既定の要注意音: 端末の着信音と聞き分けやすいよう、高い音の短い断続音を合成する
    private fun defaultCaution(context: Context): Uri {
        val f = cautionFile(context)
        if (!f.exists()) {
            val pcm = ShortArray(RATE * 2)
            for (beep in 0 until 3) {
                val start = beep * RATE / 4
                val hz = if (beep == 1) 880.0 else 1320.0
                for (i in 0 until RATE / 6) {
                    val fade = minOf(1.0, i / 160.0, (RATE / 6 - i) / 160.0)
                    pcm[start + i] = (sin(2 * PI * hz * i / RATE) * 22000 * fade).toInt().toShort()
                }
            }
            HoldMusic.writeWav(f, pcm)
        }
        return Uri.fromFile(f)
    }

    private fun deviceDefault(context: Context): Uri =
        RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

    fun uri(context: Context, safe: Boolean): Uri {
        val saved = prefs(context).getString(if (safe) KEY_SAFE else KEY_CAUTION, null)
        return saved?.let(Uri::parse) ?: if (safe) deviceDefault(context) else defaultCaution(context)
    }

    /** 着信の相手に合う着信音 */
    fun uriFor(context: Context, remote: String): Uri {
        val number = IncomingCallInspector.normalizeCallerId(remote).ifBlank { CallHistoryStore.numberOf(remote) }
        val safe = isSafe(number)
        Log.i(TAG, "ring safe=$safe")
        return uri(context, safe)
    }

    fun set(context: Context, safe: Boolean, uri: Uri?) {
        prefs(context).edit().putString(if (safe) KEY_SAFE else KEY_CAUTION, uri?.toString()).apply()
    }

    fun isCustom(context: Context, safe: Boolean) = prefs(context).contains(if (safe) KEY_SAFE else KEY_CAUTION) &&
        prefs(context).getString(if (safe) KEY_SAFE else KEY_CAUTION, null) != null

    fun name(context: Context, safe: Boolean): String {
        if (!isCustom(context, safe)) return if (safe) "端末の着信音" else "断続音（既定）"
        return runCatching { RingtoneManager.getRingtone(context, uri(context, safe))?.getTitle(context) }.getOrNull() ?: "選んだ音"
    }
}

/** SIP 設定の「着信音」欄 */
@Composable
internal fun RingSoundSettings() {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    var pickingSafe by remember { mutableStateOf(true) }
    var previewing by remember { mutableStateOf<Boolean?>(null) }   // 試聴中の種類
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    val stopPreview = {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        previewing = null
    }
    DisposableEffect(Unit) { onDispose { stopPreview() } }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        @Suppress("DEPRECATION")   // 新しい書き方は API 33 から
        val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        if (uri != null) { RingSounds.set(context, pickingSafe, uri); version++ }
    }

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("着信音", color = Color(0xFFFFCC99), fontSize = 20.sp)
        listOf(true to "安心", false to "要注意").forEach { (safe, label) ->
            key(safe, version) {
                val custom = remember { RingSounds.isCustom(context, safe) }
                val name = remember { RingSounds.name(context, safe) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(label, color = Color.White, fontSize = 18.sp, modifier = Modifier.width(90.dp))
                    Text(name, color = Color(0xFF99CCFF), modifier = Modifier.width(300.dp), maxLines = 1)
                    Button(onClick = {
                        stopPreview()
                        pickingSafe = safe
                        picker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, RingSounds.uri(context, safe)))
                    }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("音を選ぶ") }
                    if (custom) Button(onClick = { stopPreview(); RingSounds.set(context, safe, null); version++ },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("既定に戻す") }
                    Button(onClick = {
                        val starting = previewing != safe
                        stopPreview()
                        if (starting) {
                            player = runCatching {
                                MediaPlayer().apply {
                                    setAudioAttributes(AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                                    setDataSource(context, RingSounds.uri(context, safe))
                                    isLooping = true
                                    prepare()
                                    start()
                                }
                            }.getOrNull()
                            if (player != null) previewing = safe
                        }
                    }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) {
                        Text(if (previewing == safe) "■ 止める" else "▶ 試聴")
                    }
                }
            }
        }
        Text("安心: 話したことのある番号（発信・応答の履歴あり）、内線、ホワイトリスト。" +
            "要注意: 初めての番号、非通知、ブラックリスト、過去に要注意以上と判定された番号。" +
            "履歴は新しい順に200件までなので、それより前にしか話していない番号は要注意になります。",
            color = Color.Gray, fontSize = 13.sp)
    }
}
