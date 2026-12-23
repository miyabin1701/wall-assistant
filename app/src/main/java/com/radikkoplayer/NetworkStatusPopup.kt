package com.radikkoplayer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Wi-Fi（ネットワーク）切断中のお知らせ。どの画面・時計表示の上にも出す
 * - 切断中: 「Wi-Fi が切断されました　再接続中…」と経過時間
 * - 復帰: 「再接続しました」を3秒出して消す
 * 画面の上の方にカードで出すだけで、下の操作は妨げない
 */
@Composable
fun NetworkStatusPopup() {
    val online by NetworkMonitor.online.collectAsState()
    var offlineSince by remember { mutableStateOf<Long?>(null) }
    var showRecovered by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableStateOf(0L) }

    LaunchedEffect(online) {
        if (!online) {
            showRecovered = false
            val since = System.currentTimeMillis()
            offlineSince = since
            while (true) {
                elapsedSec = (System.currentTimeMillis() - since) / 1000
                delay(1000)
            }
        } else if (offlineSince != null) {
            offlineSince = null
            showRecovered = true
            delay(3000)
            showRecovered = false
        }
    }

    Box(Modifier.fillMaxSize().padding(top = 90.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(visible = !online || showRecovered, enter = fadeIn(), exit = fadeOut()) {
            val color = if (online) Color(0xFF44AA66) else Color(0xFFCC4444)
            Row(
                modifier = Modifier
                    .background(Color(0xEE101018), RoundedCornerShape(24.dp))
                    .border(3.dp, color, RoundedCornerShape(24.dp))
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!online) {
                    CircularProgressIndicator(color = color, strokeWidth = 4.dp, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(18.dp))
                    Column {
                        Text("Wi-Fi が切断されました　再接続中…", color = Color.White, fontSize = 26.sp)
                        Text(
                            "切断から ${elapsedSec / 60}分${elapsedSec % 60}秒　電話の着信・ラジオは復帰まで使えません",
                            color = Color(0xFFBBBBCC), fontSize = 16.sp
                        )
                    }
                } else {
                    Text("✓ 再接続しました", color = Color.White, fontSize = 26.sp)
                }
            }
        }
    }
}
