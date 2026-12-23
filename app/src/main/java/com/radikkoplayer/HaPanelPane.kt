package com.radikkoplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.radikkoplayer.data.weather.HomeAssistant
import com.radikkoplayer.data.weather.IndoorReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** HAパネルの色（LCARS 風） */
private object PanelColors {
    val frame = Color(0xFFFF9966)
    val frame2 = Color(0xFFCC99CC)
    val frame3 = Color(0xFF9999FF)
    val label = Color(0xFFFFCC99)
    val on = Color(0xFFFFCC66)
    val off = Color(0xFF554477)
    val run = Color(0xFF99CCFF)
    val ok = Color(0xFF66DD99)
    val warn = Color(0xFFFF6655)
    val dim = Color(0xFF888888)
}

/**
 * HAパネル: 室内の温湿度・鍵・選んだセンサーとボタンを LCARS 風に並べる。
 * 鍵は「閉める」に加えて、このタブレットで許可した時だけ「開ける」も出す（家の中の壁のタブレット用）。
 * 並べる項目は「時計・HA設定」の「HAパネル」で選ぶ
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HaPanelPane(onUserInteraction: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ha = HomeAssistant
    val configured = remember { ha.load(context).let { it.url.isNotBlank() && it.token.isNotBlank() } }

    var indoor by remember { mutableStateOf<List<IndoorReading>>(emptyList()) }
    var items by remember { mutableStateOf<List<HomeAssistant.EntityState>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    // 押した項目と時刻（HA の状態が変わるまで「…」を出す）
    val pressed = remember { mutableStateMapOf<String, Long>() }
    // 確認中の鍵と、開けるなら true
    var confirmLock by remember { mutableStateOf<Pair<HomeAssistant.EntityState, Boolean>?>(null) }
    // 開ける指示を出した鍵（pressed のうち、開けている途中のもの）
    val unlocking = remember { mutableStateMapOf<String, Boolean>() }
    val unlockAllowed = remember { ha.unlockAllowed(context) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        while (true) {
            indoor = ha.indoor(context)
            val wanted = ha.lockEntities(context) + ha.panelEntities(context)
            if (configured && wanted.isNotEmpty()) {
                ha.states(context, wanted.distinct())
                    .onSuccess { items = it; error = "" }
                    .onFailure { error = "HOME ASSISTANT に接続できません: ${it.message}" }
            }
            val now = System.currentTimeMillis()
            // 鍵は状態の反映に1分ほどかかるので長めに待つ
            pressed.filter { (e, t) ->
                now - t > (if (e.startsWith("lock.")) 120_000 else 15_000) ||
                    (e.startsWith("lock.") && items.any {
                        it.entity == e && it.state == (if (unlocking[e] == true) "unlocked" else "locked")
                    })
            }.keys.forEach { pressed.remove(it); unlocking.remove(it) }
            delay(if (pressed.isEmpty()) 10_000 else 3_000)
        }
    }

    fun press(e: HomeAssistant.EntityState) {
        onUserInteraction()
        pressed[e.entity] = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            if (!ha.press(context, e.entity)) pressed.remove(e.entity)
            delay(1_500)
            refreshKey++
        }
    }

    val locks = items.filter { it.domain == "lock" }
    val sensors = items.filter { it.domain == "sensor" || it.domain == "binary_sensor" }
    val buttons = items.filter { it.domain != "lock" && it.domain != "sensor" && it.domain != "binary_sensor" }

    Row(Modifier.fillMaxSize().background(Color.Black).padding(12.dp)) {
        // ── 左の柱（上下の肘でつなぐ）
        Column(Modifier.width(150.dp).fillMaxHeight()) {
            Box(Modifier.fillMaxWidth().height(80.dp)
                .background(PanelColors.frame, RoundedCornerShape(topStart = 48.dp)))
            Spacer(Modifier.height(6.dp))
            SideBlock("01-室内", PanelColors.frame2, 70.dp)
            SideBlock("02-鍵", PanelColors.frame3, 70.dp)
            SideBlock("03-計測", PanelColors.frame, 70.dp)
            SideBlock("04-操作", PanelColors.frame2, 70.dp)
            Box(Modifier.fillMaxWidth().weight(1f).background(PanelColors.frame3))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(80.dp)
                .background(PanelColors.frame, RoundedCornerShape(bottomStart = 48.dp)))
        }
        Column(Modifier.fillMaxSize()) {
            // ── 上の梁
            Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(48.dp).fillMaxHeight().background(PanelColors.frame))
                Spacer(Modifier.width(12.dp))
                Text("HOME ASSISTANT", color = PanelColors.label, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f).height(18.dp).background(PanelColors.frame2))
                Spacer(Modifier.width(6.dp))
                Box(Modifier.width(60.dp).height(18.dp).background(PanelColors.frame3, RoundedCornerShape(topEnd = 9.dp, bottomEnd = 9.dp)))
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, top = 16.dp, end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (!configured) {
                    Text("「時計・HA設定」で HOME ASSISTANT の URL とトークンを入れてください。", color = PanelColors.warn, fontSize = 20.sp)
                }
                if (error.isNotBlank()) Text(error, color = PanelColors.warn, fontSize = 18.sp)

                if (indoor.isNotEmpty()) {
                    SectionTitle("室内")
                    Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                        indoor.forEach { r ->
                            Column {
                                Text(r.label, color = PanelColors.frame2, fontSize = 18.sp)
                                Text(
                                    (r.temp?.let { "%.1f°C".format(it) } ?: "--.-°C") + "  " +
                                        (r.humidity?.let { "%.0f%%".format(it) } ?: "--%"),
                                    color = Color.White, fontSize = 44.sp
                                )
                            }
                        }
                    }
                }

                if (locks.isNotEmpty()) {
                    SectionTitle("鍵")
                    locks.forEach { l ->
                        val opening = (l.entity in pressed && unlocking[l.entity] == true) || l.state == "unlocking"
                        val locking = (l.entity in pressed && unlocking[l.entity] != true) || l.state == "locking"
                        val (text, color) = when {
                            opening -> "開けています…" to PanelColors.run
                            locking -> "閉めています…" to PanelColors.run
                            l.state == "locked" -> "施錠" to PanelColors.ok
                            l.state == "unlocked" || l.state == "open" -> "開いています" to PanelColors.frame
                            l.state == "jammed" -> "途中で止まりました" to PanelColors.warn
                            else -> "鍵と通信できません" to PanelColors.dim
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Text(l.name, color = Color.White, fontSize = 24.sp, modifier = Modifier.widthIn(min = 200.dp))
                            Text(text, color = color, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            val busy = locking || opening || l.state == "unavailable"
                            if (l.state != "locked" && !busy) {
                                Pill("施錠する", PanelColors.frame) { onUserInteraction(); confirmLock = l to false }
                            }
                            if (unlockAllowed && l.state == "locked" && !busy) {
                                Pill("解錠する", PanelColors.frame2) { onUserInteraction(); confirmLock = l to true }
                            }
                        }
                    }
                }

                if (sensors.isNotEmpty()) {
                    SectionTitle("計測")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        sensors.forEach { s ->
                            Column(Modifier.background(Color(0xFF1A1A22), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(s.name, color = PanelColors.frame2, fontSize = 16.sp, maxLines = 1)
                                Text(sensorText(s), color = Color.White, fontSize = 30.sp)
                            }
                        }
                    }
                }

                if (buttons.isNotEmpty()) {
                    SectionTitle("操作")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        buttons.forEach { b ->
                            val busy = b.entity in pressed
                            val isToggle = b.domain in listOf("switch", "light", "fan", "input_boolean")
                            val color = when {
                                b.state == "unavailable" -> PanelColors.dim
                                busy -> PanelColors.run
                                !isToggle -> PanelColors.frame
                                b.state == "on" -> PanelColors.on
                                else -> PanelColors.off
                            }
                            val sub = when {
                                busy -> "…"
                                isToggle -> if (b.state == "on") "入" else if (b.state == "off") "切" else b.state
                                else -> ""
                            }
                            Pill(if (sub.isEmpty()) b.name else "${b.name}  $sub", color,
                                textColor = if (color == PanelColors.off) Color.White else Color.Black,
                                enabled = !busy && b.state != "unavailable") { press(b) }
                        }
                    }
                }

                if (configured && locks.isEmpty() && sensors.isEmpty() && buttons.isEmpty()) {
                    Text("「時計・HA設定」の「HAパネル」で、ここに出す項目を選んでください。", color = PanelColors.dim, fontSize = 18.sp)
                }
            }
        }
    }

    confirmLock?.let { (l, open) ->
        AlertDialog(
            onDismissRequest = { confirmLock = null },
            title = { Text(if (open) "鍵を開けますか？" else "鍵を閉めますか？") },
            text = { Text("${l.name} を${if (open) "開け" else "閉め"}ます。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLock = null
                    pressed[l.entity] = System.currentTimeMillis()
                    unlocking[l.entity] = open
                    scope.launch(Dispatchers.IO) {
                        val ok = if (open) HomeAssistant.unlock(context, l.entity) else HomeAssistant.lock(context, l.entity)
                        if (!ok) { pressed.remove(l.entity); unlocking.remove(l.entity) }
                    }
                }) { Text(if (open) "開ける" else "閉める") }
            },
            dismissButton = { TextButton(onClick = { confirmLock = null }) { Text("やめる") } }
        )
    }
}

private fun sensorText(s: HomeAssistant.EntityState): String = when {
    s.state == "unavailable" || s.state == "unknown" -> "---"
    s.domain == "binary_sensor" -> if (s.state == "on") "検知" else "なし"
    else -> s.state.toDoubleOrNull()?.let { v ->
        (if (v == Math.floor(v) && kotlin.math.abs(v) < 1e6) v.toLong().toString() else "%.1f".format(v)) + s.unit
    } ?: (s.state + s.unit)
}

@Composable
private fun SideBlock(text: String, color: Color, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height).padding(bottom = 6.dp).background(color),
        contentAlignment = Alignment.BottomEnd) {
        Text(text, color = Color.Black, fontSize = 16.sp, modifier = Modifier.padding(end = 10.dp, bottom = 4.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = PanelColors.label, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).height(6.dp).background(PanelColors.frame3.copy(alpha = 0.6f), RoundedCornerShape(3.dp)))
    }
}

/** 両端が丸いボタン */
@Composable
private fun Pill(
    text: String, color: Color, textColor: Color = Color.Black,
    enabled: Boolean = true, onClick: () -> Unit
) {
    Box(
        Modifier.heightIn(min = 64.dp).widthIn(min = 180.dp)
            .background(color, RoundedCornerShape(32.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Text(text, color = textColor, fontSize = 22.sp, textAlign = TextAlign.End, maxLines = 2)
    }
}
