package com.radikkoplayer.sip

import android.media.MediaPlayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/** 通話録音の一覧（タップで再生／停止、長押しで削除） */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecordingsScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val dir = remember { SipManager.recordingDir(context) }
    var files by remember { mutableStateOf(listFiles(dir)) }
    var playing by remember { mutableStateOf<File?>(null) }
    var confirmDelete by remember { mutableStateOf<File?>(null) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }

    fun stop() {
        player[0]?.release(); player[0] = null; playing = null
    }

    fun play(file: File) {
        stop()
        player[0] = MediaPlayer().apply {
            setDataSource(file.absolutePath)
            setOnCompletionListener { stop() }
            prepare()
            // 聞き返しも本体スピーカーで（ヘッドセットがつながっていると、そちらへ回ってしまう）
            context.getSystemService(android.media.AudioManager::class.java)
                ?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
                ?.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { setPreferredDevice(it) }
            start()
        }
        playing = file
    }
    DisposableEffect(Unit) {
        RecordingConverter.convertLeftovers(dir) { if (playing == null) files = listFiles(dir) }
        onDispose { stop() }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(150.dp).height(42.dp)
                    .background(Color(0xFFFF9966), RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
            )
            Spacer(Modifier.width(10.dp))
            Text("CALL RECORDINGS", color = Color(0xFFFFCC99), fontSize = 28.sp)
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { stop(); onClose() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC99CC))
            ) { Text("電話画面へ戻る", color = Color.Black) }
        }
        Text("タップで再生／停止 ・ 長押しで削除　保存先: Android/data/${context.packageName}/files/CallRec",
            color = Color.Gray, fontSize = 14.sp)

        if (files.isEmpty()) {
            Text("録音はまだありません（通話中に「録音」ボタンで開始）", color = Color(0xFF99CCFF), fontSize = 20.sp)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(files, key = { it.name }) { file ->
                val isPlaying = playing == file
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .background(if (isPlaying) Color(0xFF334466) else Color(0xFF181822), RoundedCornerShape(14.dp))
                        .combinedClickable(
                            onClick = { if (isPlaying) stop() else runCatching { play(file) } },
                            onLongClick = { confirmDelete = file }
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (isPlaying) "■" else "▶", color = Color(0xFFFF9966), fontSize = 22.sp,
                        modifier = Modifier.width(36.dp))
                    Text(file.nameWithoutExtension, color = Color.White, fontSize = 20.sp, modifier = Modifier.weight(1f))
                    Text("${file.length() / 1024} KB", color = Color.Gray, fontSize = 16.sp)
                }
            }
        }
    }

    confirmDelete?.let { file ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("録音を削除") },
            text = { Text("${file.name} を削除しますか？（元に戻せません）") },
            confirmButton = {
                Button(onClick = {
                    if (playing == file) stop()
                    file.delete()
                    files = listFiles(dir)
                    confirmDelete = null
                }) { Text("削除") }
            },
            dismissButton = { Button(onClick = { confirmDelete = null }) { Text("やめる") } }
        )
    }
}

private fun listFiles(dir: File): List<File> =
    // 通話後に .m4a へ変換する（変換前・失敗時は .wav のまま）
    dir.listFiles { f -> f.extension.equals("wav", true) || f.extension.equals("m4a", true) }
        ?.sortedByDescending { it.name } ?: emptyList()
