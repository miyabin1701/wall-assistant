package com.radikkoplayer.climate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.radikkoplayer.data.weather.HomeAssistant
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Peach = Color(0xFFFFCC99)
private val Blue = Color(0xFF99CCFF)
private val Panel = Color(0xFF16131C)
private val Danger = Color(0xFFFF6666)

/** 自動エアコンの設定画面（部屋ごとに冷房・暖房の 2 段階の温度、使うセンサーとスクリプト） */
@Composable
fun AutoClimatePane(onUserInteraction: () -> Unit = {}) {
    val context = LocalContext.current
    var s by remember { mutableStateOf(AutoClimateSettings.load(context)) }
    fun update(new: AutoClimateSettings) {
        s = new
        AutoClimateSettings.save(context, new)
        AutoClimate.apply(context)
        onUserInteraction()
    }
    fun updateRoom(i: Int, room: RoomClimate) = update(s.copy(rooms = s.rooms.toMutableList().also { it[i] = room }))

    // 選択肢: HA の温度センサー・明るさセンサー・スクリプト
    var temps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var lights by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var scripts by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var haError by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        HomeAssistant.listEntities(context, "sensor.", "°C").onSuccess { temps = it }
            .onFailure { haError = "Home Assistant に接続できません（「時計・HA設定」で URL とトークンを設定してください）" }
        HomeAssistant.listEntities(context, "sensor.", "lx").onSuccess { lights = it }
        HomeAssistant.listEntities(context, "script.").onSuccess { scripts = it }
        AutoClimate.refreshNow()
    }

    val status by AutoClimate.status.collectAsState()
    val log by AutoClimate.log.collectAsState()
    val timeFmt = remember { SimpleDateFormat("M/d HH:mm", Locale.JAPAN) }

    Column(
        Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(150.dp).height(42.dp).background(Color(0xFF6699CC), RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)))
            Spacer(Modifier.width(10.dp))
            Text("AUTO CLIMATE", color = Peach, fontSize = 28.sp)
            Spacer(Modifier.width(24.dp))
            Switch(checked = s.enabled, onCheckedChange = { update(s.copy(enabled = it)) })
            Text(if (s.enabled) "自動エアコンを使う" else "使わない", color = Color.White, fontSize = 18.sp)
        }
        Text("室温が設定を越えたらエアコンを入れます。1段階目は越えた時に1回だけ（自分で消したら、温度が戻ってまた越えるまで入れません）。" +
            "2段階目（危険温度）は、消されても${s.resendMinutes}分ごとに入れ直します。",
            color = Color.Gray, fontSize = 14.sp)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("操作のしかた", color = Blue)
            FilterChip(selected = s.backend == "homeassistant", onClick = { update(s.copy(backend = "homeassistant")) },
                label = { Text("Home Assistant") })
            FilterChip(selected = false, onClick = {}, enabled = false, label = { Text("ラトックに直接（準備中）") })
        }
        if (haError.isNotEmpty()) Text(haError, color = Danger, fontSize = 14.sp)

        s.rooms.forEachIndexed { i, room ->
            RoomCard(room, status[i], temps, lights, scripts, timeFmt,
                onChange = { updateRoom(i, it) },
                onSend = { AutoClimate.sendManual(i, it); onUserInteraction() })
        }

        Section("共通") {
            ChipRow("危険温度の入れ直し間隔", listOf(15, 30, 60), s.resendMinutes, { "${it}分" }) { update(s.copy(resendMinutes = it)) }
            ChipRow("効いたか確かめるまで", listOf(10, 20, 30), s.checkMinutes, { "${it}分" }) { update(s.copy(checkMinutes = it)) }
            Text("入れてから確かめるまでの間に温度が %.1f℃ 以上動かなければ 1 回送り直し、それでもだめなら通知します。".format(s.effectDegrees),
                color = Color.Gray, fontSize = 13.sp)
        }

        Section("記録") {
            if (log.isEmpty()) Text("まだありません", color = Color.Gray)
            log.forEach { e -> Text("${timeFmt.format(Date(e.time))}  ${e.room}  ${e.text}", color = Color.White, fontSize = 14.sp) }
        }
    }
}

@Composable
private fun RoomCard(
    room: RoomClimate, st: AutoClimate.RoomStatus?,
    temps: List<Pair<String, String>>, lights: List<Pair<String, String>>, scripts: List<Pair<String, String>>,
    timeFmt: SimpleDateFormat, onChange: (RoomClimate) -> Unit, onSend: (AcAction) -> Unit
) {
    Section(room.name) {
        Text(
            "室温 ${st?.temp?.let { "%.1f℃".format(it) } ?: "--"}　明るさ ${st?.light?.let { "%.0f lx".format(it) } ?: "--"}　${st?.text.orEmpty()}",
            color = if (st?.text?.startsWith("危険") == true) Danger else Color.White, fontSize = 18.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EntityPicker("温度センサー", temps, room.tempEntity, Modifier.weight(1f)) { onChange(room.copy(tempEntity = it)) }
            EntityPicker("明るさセンサー（任意）", lights, room.lightEntity, Modifier.weight(1f)) { onChange(room.copy(lightEntity = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EntityPicker("冷房を入れるスクリプト", scripts, room.coolScript, Modifier.weight(1f)) { onChange(room.copy(coolScript = it)) }
            EntityPicker("暖房を入れるスクリプト", scripts, room.heatScript, Modifier.weight(1f)) { onChange(room.copy(heatScript = it)) }
            EntityPicker("止めるスクリプト", scripts, room.offScript, Modifier.weight(1f)) { onChange(room.copy(offScript = it)) }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = room.coolEnabled, onCheckedChange = { onChange(room.copy(coolEnabled = it)) })
            Text("冷房", color = Blue, fontSize = 18.sp)
        }
        if (room.coolEnabled) {
            TempSlider("1段階目（1回入れる）", room.cool1, 20f..35f) { onChange(room.copy(cool1 = it, cool2 = maxOf(room.cool2, it + 1))) }
            TempSlider("2段階目・危険（入れ直す）", room.cool2, 22f..40f) { onChange(room.copy(cool2 = it, cool1 = minOf(room.cool1, it - 1))) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = room.heatEnabled, onCheckedChange = { onChange(room.copy(heatEnabled = it)) })
            Text("暖房", color = Peach, fontSize = 18.sp)
        }
        if (room.heatEnabled) {
            TempSlider("1段階目（1回入れる）", room.heat1, 5f..25f) { onChange(room.copy(heat1 = it, heat2 = minOf(room.heat2, it - 1))) }
            TempSlider("2段階目・危険（入れ直す）", room.heat2, 0f..20f) { onChange(room.copy(heat2 = it, heat1 = maxOf(room.heat1, it + 1))) }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = room.auto1, onCheckedChange = { onChange(room.copy(auto1 = it)) })
            Text(if (room.auto1) "1段階目の自動 ON" else "1段階目の自動 OFF（危険温度だけ入れる）", color = Color.White)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (room.dangerActive()) {
                Text("危険温度の自動: ON", color = Color.White)
                OutlinedButton(onClick = {
                    onChange(room.copy(dangerPausedUntil = System.currentTimeMillis() + AutoClimateSettings.DANGER_PAUSE_MS))
                }) { Text("危険温度の自動も24時間止める") }
            } else {
                Text("危険温度の自動: ${timeFmt.format(Date(room.dangerPausedUntil))} まで停止中", color = Danger)
                Button(onClick = { onChange(room.copy(dangerPausedUntil = 0L)) }) { Text("すぐ再開") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("試しに送る", color = Color.Gray, modifier = Modifier.align(Alignment.CenterVertically))
            OutlinedButton(onClick = { onSend(AcAction.COOL) }, enabled = room.coolScript.isNotBlank()) { Text("冷房") }
            OutlinedButton(onClick = { onSend(AcAction.HEAT) }, enabled = room.heatScript.isNotBlank()) { Text("暖房") }
            OutlinedButton(onClick = { onSend(AcAction.OFF) }, enabled = room.offScript.isNotBlank()) { Text("停止") }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = Peach, fontSize = 22.sp)
        content()
    }
}

/** 0.5℃ 刻みの温度スライダー（指を離した時に保存） */
@Composable
private fun TempSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, modifier = Modifier.width(260.dp))
        Slider(value = v, onValueChange = { v = Math.round(it * 2) / 2f }, onValueChangeFinished = { onChange(v) },
            valueRange = range, modifier = Modifier.weight(1f))
        Text("%.1f℃".format(v), color = Peach, fontSize = 20.sp, modifier = Modifier.width(100.dp))
    }
}

@Composable
private fun <T> ChipRow(label: String, options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Color.White, modifier = Modifier.width(260.dp))
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(text(o)) }) }
    }
}

/** HA のエンティティを選ぶドロップダウン（一覧に無い保存済みの値もそのまま表示） */
@Composable
private fun EntityPicker(title: String, options: List<Pair<String, String>>, selected: String, modifier: Modifier, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == selected }?.second ?: selected.ifBlank { "（使わない）" }
    Column(modifier) {
        Text(title, color = Color.Gray, fontSize = 13.sp)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(label, maxLines = 1) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("（使わない）") }, onClick = { onSelect(""); open = false })
                options.forEach { (id, name) ->
                    DropdownMenuItem(text = { Text("$name  [$id]") }, onClick = { onSelect(id); open = false })
                }
            }
        }
    }
}
