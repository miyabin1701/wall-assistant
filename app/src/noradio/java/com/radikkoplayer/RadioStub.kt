package com.radikkoplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.radikkoplayer.playback.PlaybackManager
import com.radikkoplayer.SimplePlugin

// ラジオ本体（src/radio）が無い時に使う代替。他の画面から呼ばれる入口だけを持つ

/** メニューに出す名前 */
const val RADIO_LABEL = "ラジオ"

object RadioSession {
    fun updateStationPlayTimeAndSwitch(stationId: String) { }
}

class RadioScreen : SimplePlugin {
    override val id = "ラジオ"
    override fun onUnload() { }
}

@Composable
fun RadioPane(playbackManager: PlaybackManager, onUserInteraction: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("このビルドにはラジオは含まれていません", color = Color.Gray)
    }
}
