// PlaybackOutput.kt
package com.radikkoplayer.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 再生の出す先（通常再生・時刻再生で別々に選ぶ）
 *
 * - SPEAKER: タブレットのスピーカー（ヘッドセットがつながっていても本体で鳴らす。これまでの動き）
 * - BLUETOOTH: その時つながっている Bluetooth の機器（ヘッドセット・放送設備の BT 入力など。同時に1台だけ）
 */
enum class PlaybackOutput(val label: String) {
    SPEAKER("タブレット"),
    BLUETOOTH("Bluetooth");

    companion object {
        private const val PREFS = "playback_output"

        fun get(context: Context, source: String): PlaybackOutput =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(source, null)
                ?.let { name -> entries.firstOrNull { it.name == name } } ?: SPEAKER

        fun set(context: Context, source: String, output: PlaybackOutput) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(source, output.name).apply()
        }

        /** 出す先の機器（Bluetooth を選んでいてつながっていない時は null） */
        fun device(context: Context, output: PlaybackOutput): AudioDeviceInfo? {
            val devices = context.getSystemService(AudioManager::class.java)
                ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: return null
            return when (output) {
                SPEAKER -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                BLUETOOTH -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            }
        }
    }
}

/** Bluetooth を選んでいるのにつながっていない時のお知らせ（1つだけ。出ている間に何度来ても重ねない） */
object PlaybackOutputNotice {
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun show(text: String) { _message.value = text }
    fun dismiss() { _message.value = null }
}

/** 画面の一番上に置くお知らせ（MainActivity から） */
@Composable
fun PlaybackOutputNoticePopup() {
    val text by PlaybackOutputNotice.message.collectAsState()
    val msg = text ?: return
    AlertDialog(
        onDismissRequest = { },
        title = { Text("Bluetooth がつながっていません") },
        text = { Text(msg, fontSize = 18.sp) },
        confirmButton = { TextButton(onClick = { PlaybackOutputNotice.dismiss() }) { Text("OK", fontSize = 18.sp) } }
    )
}

/** 出す先の切り替えボタン（通常再生・時刻再生の画面に置く） */
@Composable
fun PlaybackOutputSelector(source: String) {
    val context = LocalContext.current
    var output by remember { mutableStateOf(PlaybackOutput.get(context, source)) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("出力", color = Color(0xFFFF9966), fontSize = 16.sp)
        PlaybackOutput.entries.forEach { o ->
            val selected = o == output
            Button(
                onClick = {
                    output = o
                    PlaybackOutput.set(context, source, o)
                    PlaybackManager.getInstance(context).applyOutput()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selected) Color(0xFF9999FF) else Color(0xFF333344),
                    contentColor = if (selected) Color.Black else Color.LightGray
                )
            ) { Text(o.label, fontSize = 16.sp) }
        }
    }
}
