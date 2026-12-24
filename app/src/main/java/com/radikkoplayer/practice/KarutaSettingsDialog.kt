package com.radikkoplayer.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** かるた練習の設定（通常再生の「練習設定」ボタンから） */
@Composable
fun KarutaSettingsDialog(
    settings: KarutaSettings,
    onChange: (KarutaSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    // 試し: 叩いた・手を叩いたら 1.5 秒「検出」を出す
    var lastTap by remember { mutableStateOf(0L) }
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { KarutaListener.taps.collect { lastTap = it } }
    LaunchedEffect(lastTap) {
        if (lastTap == 0L) return@LaunchedEffect
        flash = true; delay(1500); flash = false
    }
    val level by KarutaListener.level.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる", fontSize = 20.sp) } },
        title = { Text("かるた練習の設定", fontSize = 24.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ランダム再生で百人一首を読ませる時の設定です。", fontSize = 16.sp, color = Color.Gray)

                Heading("一時停止")
                SwitchRow("払い（畳を叩く音）で一時停止", settings.slapPause) { onChange(settings.copy(slapPause = it)) }

                Heading("再開")
                SwitchRow("リモコン（Bluetooth リモートシャッター）", settings.remote) { onChange(settings.copy(remote = it)) }
                if (settings.remote) Note("ボタンを押すたびに一時停止・再開します。タブレットの Bluetooth 設定で、先にリモコンをつないでください。")
                SwitchRow("手拍子 2 回（パン、パン）", settings.clap) { onChange(settings.copy(clap = it)) }
                if (settings.clap) Note("止まってから 2.5 秒たち、1 秒ほど静かになった後の「パン、パン」で再開します。")
                SwitchRow("決めた秒数で自動", settings.autoResume) { onChange(settings.copy(autoResume = it)) }
                if (settings.autoResume) {
                    SecondsSlider("再開まで", settings.autoResumeSec, 3..60) { onChange(settings.copy(autoResumeSec = it)) }
                    Note("止まっている間にもう一度払うと、そこから数え直します。")
                }
                Note("画面の「再開 ▶」ボタンはいつでも使えます。")

                Heading("曲間の待ち")
                SecondsSlider("次を読むまで", settings.gapSec, 0..30) { onChange(settings.copy(gapSec = it)) }
                Note("1 首読み終えてから、次を読み始めるまでの秒数です（0 は待ちなし）。待っている間の払いでも一時停止します。")

                Heading("音")
                SwitchRow("出だしを欠けさせない", settings.keepAlive) { onChange(settings.copy(keepAlive = it)) }
                Note("練習中は、曲間や一時停止中も聞こえない音を流し続けて、タブレットのアンプや Bluetooth スピーカーを起こしておきます。読み上げの最初（息の音・最初の子音）が欠けにくくなります。")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dolby Atmos・イコライザーなどのサウンド効果は、出だしの小さな音を変えてしまいます。練習の時は端末の設定で切ってください（アプリからは切れません）。",
                        fontSize = 14.sp, color = Color.Gray, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Text("サウンド設定を開く", fontSize = 16.sp) }
                }

                if (settings.usesMic) {
                    Heading("マイクの感度")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("感度", fontSize = 18.sp, modifier = Modifier.width(80.dp))
                        // 右ほど小さな音でも反応（周りの音より何 dB 大きければ叩いたとみなすか）
                        Slider(
                            value = (50 - settings.sensitivityDb).toFloat(),
                            onValueChange = { onChange(settings.copy(sensitivityDb = 50 - it.roundToInt())) },
                            valueRange = 10f..40f,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Note("右ほど小さな音でも反応します。読み上げの声で止まる時は左へ、払っても止まらない時は右へ。")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val lv = level
                        Text(
                            if (lv == null) "マイク: 準備中" else "今の音 %.0f dB（周り %.0f dB）".format(lv.db, lv.background),
                            fontSize = 16.sp, modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier.background(if (flash) Color(0xFFFFCC66) else Color(0xFFCCCCCC))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text(if (flash) "検出！" else "試しに叩く", fontSize = 18.sp, color = Color.Black) }
                    }
                    Note("マイクは、再生中とこの画面を開いている間だけ使います（画面の隅に緑の点が出ます）。通話中は使いません。")
                }
            }
        },
    )
}

@Composable
private fun Heading(text: String) {
    Spacer(Modifier.height(4.dp))
    Text(text, fontSize = 20.sp, color = Color(0xFFFF9966))
}

@Composable
private fun Note(text: String) = Text(text, fontSize = 14.sp, color = Color.Gray)

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 18.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SecondsSlider(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label $value 秒", fontSize = 18.sp, modifier = Modifier.width(170.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
            modifier = Modifier.weight(1f),
        )
    }
}
