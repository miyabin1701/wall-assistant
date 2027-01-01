package com.radikkoplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.radikkoplayer.data.weather.HaPlace
import com.radikkoplayer.data.weather.HaSensor
import com.radikkoplayer.data.weather.HomeAssistant
import com.radikkoplayer.data.weather.SwitchBotBle
import kotlinx.coroutines.launch
import java.text.Normalizer

/**
 * 設定画面: Home Assistant（室内の温湿度）
 * URL とトークンを入れて「センサー一覧を取得」→ 場所ごとに温度・湿度センサーを選ぶ
 */
@Composable
fun HomeAssistantSettingsPane(onUserInteraction: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stored = remember { HomeAssistant.load(context) }
    fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).trim()

    var url by remember { mutableStateOf(stored.url) }
    var token by remember { mutableStateOf(stored.token) }
    val places = remember {
        mutableStateListOf<HaPlace>().apply {
            addAll(stored.places)
            while (size < HomeAssistant.MAX_PLACES) add(HaPlace())
        }
    }
    var sensors by remember { mutableStateOf<List<HaSensor>>(emptyList()) }
    var message by remember { mutableStateOf("") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Color(0xFFFF9966), unfocusedBorderColor = Color(0xFFCC99CC),
        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
        focusedLabelColor = Color(0xFFFFCC99), unfocusedLabelColor = Color(0xFFCC99CC)
    )

    // 選択や入力のたびに保存する（「保存」を押し忘れても消えないように）
    fun persist() = HomeAssistant.save(context, HomeAssistant.Config(norm(url), norm(token), places.toList()))

    fun fetchSensors() = scope.launch {
        message = "取得中…"
        HomeAssistant.listSensors(norm(url), norm(token))
            .onSuccess { sensors = it; message = "センサー ${it.size} 件"; persist() }
            .onFailure { message = "接続できません: ${it.message}" }
    }
    LaunchedEffect(Unit) { if (stored.url.isNotBlank() && stored.token.isNotBlank()) fetchSensors() }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black)
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("時計画面", color = Color(0xFFFFCC99), fontSize = 26.sp)
        var analogClock by remember { mutableStateOf(com.radikkoplayer.ui.ClockStyleSetting.analog(context)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("時計の形", color = Color.White, fontSize = 18.sp)
            FilterChip(selected = !analogClock, onClick = {
                onUserInteraction(); analogClock = false; com.radikkoplayer.ui.ClockStyleSetting.setAnalog(context, false)
            }, label = { Text("デジタル") })
            FilterChip(selected = analogClock, onClick = {
                onUserInteraction(); analogClock = true; com.radikkoplayer.ui.ClockStyleSetting.setAnalog(context, true)
            }, label = { Text("アナログ") })
        }
        var radarAlways by remember { mutableStateOf(RadarDisplaySetting.always(context)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("雨雲レーダー", color = Color.White, fontSize = 18.sp)
            FilterChip(selected = !radarAlways, onClick = {
                onUserInteraction(); radarAlways = false; RadarDisplaySetting.setAlways(context, false)
            }, label = { Text("雨雲がある時だけ") })
            FilterChip(selected = radarAlways, onClick = {
                onUserInteraction(); radarAlways = true; RadarDisplaySetting.setAlways(context, true)
            }, label = { Text("いつも") })
        }
        Text("時計と10秒ごとに入れ替えて表示します。「雨雲がある時だけ」は、レーダーに映る範囲に薄い雨雲でもあれば出します。",
            color = Color.Gray, fontSize = 14.sp)
        var zoomOffset by remember { mutableStateOf(RadarDisplaySetting.zoomOffset(context)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("地図の範囲", color = Color.White, fontSize = 18.sp)
            listOf(-1 to "もっと広く", 0 to "ふつう", 1 to "寄せる", 2 to "もっと寄せる").forEach { (v, label) ->
                FilterChip(selected = zoomOffset == v, onClick = {
                    onUserInteraction(); zoomOffset = v; RadarDisplaySetting.setZoomOffset(context, v)
                }, label = { Text(label) })
            }
        }
        Text("1段で縦横が半分（または2倍）の範囲になります。広域と詳細の両方に効きます。画素数の多いタブレットは「ふつう」でも広く映ります。",
            color = Color.Gray, fontSize = 14.sp)
        FixedLocationSettings(fieldColors, onUserInteraction)
        Divider(color = Color(0x33FFFFFF))

        Text("室内の温湿度（HOME ASSISTANT / SWITCHBOT）", color = Color(0xFFFFCC99), fontSize = 26.sp)
        Text("時刻画面に室内の温度・湿度を表示します。未設定なら屋外の値だけ表示します。選んだセンサーはその場で保存されます。",
            color = Color.Gray, fontSize = 14.sp)

        OutlinedTextField(url, { url = it }, label = { Text("URL（例: http://192.168.0.xxx:8123）") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(token, { token = it }, label = { Text("長期アクセストークン（HA のプロフィール → セキュリティで発行）") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { onUserInteraction(); fetchSensors() },
                enabled = url.isNotBlank() && token.isNotBlank()) { Text("センサー一覧を取得") }
            Text(message, color = Color(0xFF99CCFF), fontSize = 15.sp)
        }

        // SwitchBot の温湿度計は HA が無くても Bluetooth で直接読める（ペアリング不要）
        Text("SWITCHBOT（Bluetooth で直接）", color = Color(0xFFFFCC99), fontSize = 22.sp)
        Text("SwitchBot の温湿度計（屋内外用など）をタブレットが直接受信します。HA は要りません。" +
            "5分ごとに受信し、30分受信できないと表示を消します。壁を挟むと届かないことがあります。",
            color = Color.Gray, fontSize = 14.sp)
        var switchBots by remember { mutableStateOf(SwitchBotBle.all()) }
        var sbMessage by remember { mutableStateOf("") }
        fun scanSwitchBot() = scope.launch {
            sbMessage = "探しています（40秒）…"
            val n = SwitchBotBle.scanOnce(context, 40_000)
            switchBots = SwitchBotBle.all()
            sbMessage = if (n == 0) "見つかりません（電池・距離・Bluetooth を確認してください）" else "${n} 台見つかりました。下の場所で選べます"
        }
        val btPermission = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) { granted -> if (granted) scanSwitchBot() else sbMessage = "「付近のデバイス」の許可が必要です" }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                onUserInteraction()
                if (SwitchBotBle.hasPermission(context)) scanSwitchBot()
                else btPermission.launch(android.Manifest.permission.BLUETOOTH_SCAN)
            }) { Text("近くの温湿度計を探す") }
            Text(sbMessage, color = Color(0xFF99CCFF), fontSize = 15.sp)
        }
        switchBots.forEach { r ->
            Text("${r.model}  ${r.mac}  ${r.temp}°C ${r.humidity}%  電池${r.battery ?: "?"}%  電波${r.rssi}dBm",
                color = Color.White, fontSize = 15.sp)
        }
        // HA のセンサーと同じ一覧から選べるようにする
        val allSensors = sensors + switchBots.flatMap { r ->
            val name = "SwitchBot ${r.model}（${r.mac.takeLast(5)}）"
            listOf(
                HaSensor(SwitchBotBle.entityId(r.mac, "temperature"), name, "temperature", r.temp.toString(), "°C"),
                HaSensor(SwitchBotBle.entityId(r.mac, "humidity"), name, "humidity", r.humidity.toString(), "%")
            )
        }

        places.forEachIndexed { i, place ->
            Divider(color = Color(0x33FFFFFF))
            Text("場所 ${i + 1}", color = Color(0xFFFF9966), fontSize = 18.sp)
            OutlinedTextField(place.label, { places[i] = places[i].copy(label = it); persist() },
                label = { Text("表示名（例: この部屋 / 1F）") },
                modifier = Modifier.width(360.dp), singleLine = true, colors = fieldColors)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SensorPicker("温度センサー", allSensors.filter { it.deviceClass == "temperature" }, place.tempEntity,
                    Modifier.weight(1f)) { places[i] = places[i].copy(tempEntity = it); persist() }
                SensorPicker("湿度センサー", allSensors.filter { it.deviceClass == "humidity" }, place.humidityEntity,
                    Modifier.weight(1f)) { places[i] = places[i].copy(humidityEntity = it); persist() }
            }
        }

        LockSettings(onUserInteraction)
        Divider(color = Color(0x33FFFFFF))
        PanelSettings(fieldColors, onUserInteraction)

        Button(
            onClick = {
                onUserInteraction()
                persist()
                message = "保存しました（時刻画面に反映されます）"
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))
        ) { Text("保存") }

        Divider(color = Color(0x33FFFFFF))
        com.radikkoplayer.security.NightClockSettings(onUserInteraction)

        Divider(color = Color(0x33FFFFFF))
        AppVersionInfo()
    }
}

/**
 * アプリの版。不具合の報告で、元の版か改造版かを見分けるために出す。
 * コミットしていない変更があるソースからビルドした時は「改造版」と出る（build.gradle.kts で決める）。
 * 改造しても、この表示は消さないこと
 */
@Composable
fun AppVersionInfo() {
    val b = com.radikkoplayer.BuildConfig.VERSION_NAME
    val commit = com.radikkoplayer.BuildConfig.GIT_COMMIT
    val date = com.radikkoplayer.BuildConfig.BUILD_DATE
    Text("アプリの版", color = Color(0xFFFFCC99), fontSize = 20.sp)
    Text("ウォールアシスタント $b（コミット $commit、ビルド $date）", color = Color.White, fontSize = 15.sp)
    if (com.radikkoplayer.BuildConfig.GIT_MODIFIED) {
        Text("改造版: 元のソースから変更してビルドしています。不具合は、元の版でも起きるか確かめてから報告してください。",
            color = Color(0xFFFF9966), fontSize = 15.sp)
    }
}

/** 天気・雨雲の位置を GPS でなく固定の位置にする設定。入力のたびに保存する */
@Composable
private fun FixedLocationSettings(fieldColors: TextFieldColors, onUserInteraction: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(FixedLocation.enabled(context)) }
    var lat by remember { mutableStateOf(FixedLocation.lat(context).toString()) }
    var lon by remember { mutableStateOf(FixedLocation.lon(context).toString()) }
    fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).trim()
    val latValue = norm(lat).toDoubleOrNull()?.takeIf { it in 20.0..46.0 }
    val lonValue = norm(lon).toDoubleOrNull()?.takeIf { it in 122.0..154.0 }
    fun persist() {
        onUserInteraction()
        if (latValue != null && lonValue != null) FixedLocation.save(context, enabled, latValue, lonValue)
        else if (!enabled) FixedLocation.save(context, false, FixedLocation.lat(context), FixedLocation.lon(context))
    }
    // 数値が正しくなった時・ON/OFF を変えた時に保存する
    LaunchedEffect(enabled, latValue, lonValue) { persist() }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("位置", color = Color.White, fontSize = 18.sp)
        FilterChip(selected = !enabled, onClick = { enabled = false }, label = { Text("GPS") })
        FilterChip(selected = enabled, onClick = { enabled = true }, label = { Text("固定の位置を使う") })
    }
    if (enabled) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(lat, { lat = it }, label = { Text("緯度（例: 35.6812）") }, singleLine = true,
                isError = latValue == null, colors = fieldColors, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(lon, { lon = it }, label = { Text("経度（例: 139.7671）") }, singleLine = true,
                isError = lonValue == null, colors = fieldColors, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FixedLocation.presets.forEach { (name, p) ->
                OutlinedButton(onClick = { lat = p.first.toString(); lon = p.second.toString() }) { Text(name) }
            }
        }
    }
    Text("天気と雨雲レーダーの場所です。「固定の位置を使う」にすると GPS を使わず、入れた緯度・経度の天気を出します" +
        "（地図アプリで場所を長押しすると緯度・経度がわかります）。", color = Color.Gray, fontSize = 14.sp)
}

/** 時計画面に出す鍵を選ぶ（Home Assistant の lock.*）。選ぶたびに保存する */
@Composable
private fun LockSettings(onUserInteraction: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var options by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val selected = remember { mutableStateListOf<String>().apply { addAll(HomeAssistant.lockEntities(context)) } }
    var message by remember { mutableStateOf("") }
    fun fetch() = scope.launch {
        HomeAssistant.listEntities(context, "lock.")
            .onSuccess { options = it; message = if (it.isEmpty()) "鍵が見つかりません" else "鍵 ${it.size} 件" }
            .onFailure { message = "接続できません: ${it.message}" }
    }
    LaunchedEffect(Unit) { if (HomeAssistant.load(context).url.isNotBlank()) fetch() }
    // HA に鍵（lock.*）が無ければ、この項目ごと出さない
    if (options.isEmpty() && selected.isEmpty()) return

    Divider(color = Color(0x33FFFFFF))
    Text("玄関の鍵", color = Color(0xFFFF9966), fontSize = 18.sp)
    Text("選んだ鍵の状態（施錠・開いている）を時計画面の右上とHAパネルに出します。開いている時は、そこを押すと閉められます。",
        color = Color.Gray, fontSize = 14.sp)
    var unlockAllowed by remember { mutableStateOf(HomeAssistant.unlockAllowed(context)) }
    // 開ける設定は、鍵を選んだ時だけ出す
    if (selected.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("このタブレットから開ける", color = Color.White, fontSize = 18.sp)
        FilterChip(selected = !unlockAllowed, onClick = {
            onUserInteraction(); unlockAllowed = false; HomeAssistant.setUnlockAllowed(context, false)
        }, label = { Text("できない") })
        FilterChip(selected = unlockAllowed, onClick = {
            onUserInteraction(); unlockAllowed = true; HomeAssistant.setUnlockAllowed(context, true)
        }, label = { Text("できる") })
    }
    if (selected.isNotEmpty()) Text("「できる」にすると、HAパネルに「解錠する」ボタンが出ます（押すと確認が出ます）。設定はこのタブレットだけに保存されます。" +
        "家の中に置いたタブレットだけで「できる」にしてください。",
        color = Color.Gray, fontSize = 14.sp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { onUserInteraction(); fetch() }) { Text("鍵の一覧を取得") }
        Text(message, color = Color(0xFF99CCFF), fontSize = 15.sp)
    }
    // 一覧に無くなった鍵も、選んだままなら出しておく（外す操作ができるように）
    (options.map { it.first } + selected).distinct().forEach { entity ->
        val name = options.firstOrNull { it.first == entity }?.second ?: entity
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = entity in selected, onCheckedChange = { on ->
                onUserInteraction()
                if (on) selected.add(entity) else selected.remove(entity)
                HomeAssistant.setLockEntities(context, selected.toList())
            })
            Text("$name  [$entity]", color = Color.White, fontSize = 15.sp)
        }
    }
}

/** HAパネルに出す項目を選ぶ。選んだ順に並ぶ。選ぶたびに保存する */
@Composable
private fun PanelSettings(fieldColors: TextFieldColors, onUserInteraction: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var options by remember { mutableStateOf<List<HomeAssistant.EntityState>>(emptyList()) }
    val selected = remember { mutableStateListOf<String>().apply { addAll(HomeAssistant.panelEntities(context)) } }
    var message by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    fun save() = HomeAssistant.setPanelEntities(context, selected.toList())
    fun fetch() = scope.launch {
        HomeAssistant.states(context)
            .onSuccess { all ->
                options = all.filter { it.domain in HomeAssistant.PANEL_DOMAINS }
                message = "${options.size} 件"
            }
            .onFailure { message = "接続できません: ${it.message}" }
    }
    LaunchedEffect(Unit) { if (HomeAssistant.load(context).url.isNotBlank()) fetch() }
    fun nameOf(entity: String) = options.firstOrNull { it.entity == entity }?.name ?: entity

    Text("HAパネル", color = Color(0xFFFF9966), fontSize = 18.sp)
    var shown by remember { mutableStateOf(HomeAssistant.panelShown(context)) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("画面の一覧に出す", color = Color.White, fontSize = 18.sp)
        FilterChip(selected = shown, onClick = {
            onUserInteraction(); shown = true; HomeAssistant.setPanelShown(context, true)
        }, label = { Text("出す") })
        FilterChip(selected = !shown, onClick = {
            onUserInteraction(); shown = false; HomeAssistant.setPanelShown(context, false)
        }, label = { Text("出さない") })
    }
    Text("「画面: HAパネル」に並べる項目です。センサーは値の表示、スイッチ・照明は入/切、スクリプト・シーン・ボタンは実行します。" +
        "上で選んだ鍵もパネルに出ます（閉めるだけ）。",
        color = Color.Gray, fontSize = 14.sp)
    Text("⚠ 鍵を開ける自動化のきっかけになっているスイッチ（非常用解錠のスイッチなど）は選ばないでください。誰でも押せてしまいます。",
        color = Color(0xFFFF7766), fontSize = 14.sp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { onUserInteraction(); fetch() }) { Text("項目の一覧を取得") }
        Text(message, color = Color(0xFF99CCFF), fontSize = 15.sp)
    }

    if (selected.isNotEmpty()) Text("選んだ項目（この順に並びます）", color = Color.White, fontSize = 16.sp)
    selected.toList().forEachIndexed { i, entity ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = i > 0, onClick = {
                onUserInteraction(); selected.removeAt(i); selected.add(i - 1, entity); save()
            }) { Text("↑") }
            OutlinedButton(enabled = i < selected.size - 1, onClick = {
                onUserInteraction(); selected.removeAt(i); selected.add(i + 1, entity); save()
            }) { Text("↓") }
            OutlinedButton(onClick = { onUserInteraction(); selected.remove(entity); save() }) { Text("外す") }
            Text("${nameOf(entity)}  [$entity]", color = Color.White, fontSize = 15.sp)
        }
    }

    if (options.isNotEmpty()) {
        OutlinedTextField(query, { query = it }, label = { Text("絞り込み（名前・entity_id の一部）") },
            modifier = Modifier.width(420.dp), singleLine = true, colors = fieldColors)
        val q = Normalizer.normalize(query, Normalizer.Form.NFKC).trim().lowercase()
        val shown = options.filter { it.entity !in selected }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.entity.contains(q) }
        shown.take(60).forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onUserInteraction(); selected.add(e.entity); save() }) { Text("追加") }
                Text("${e.name}  ${e.state}${e.unit}  [${e.entity}]", color = Color.White, fontSize = 15.sp)
            }
        }
        if (shown.size > 60) Text("ほか ${shown.size - 60} 件（絞り込んでください）", color = Color.Gray, fontSize = 14.sp)
    }
}

@Composable
private fun SensorPicker(
    title: String, options: List<HaSensor>, selected: String,
    modifier: Modifier, onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.entityId == selected }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    current != null -> "$title: ${current.name}（${current.state}${current.unit}）"
                    selected.isNotBlank() -> "$title: $selected"
                    else -> "$title: 未選択"
                },
                color = Color.White, fontSize = 15.sp, maxLines = 1
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("（使わない）") }, onClick = { onSelect(""); open = false })
            options.forEach { s ->
                DropdownMenuItem(
                    text = { Text("${s.name}  ${s.state}${s.unit}  [${s.entityId}]") },
                    onClick = { onSelect(s.entityId); open = false }
                )
            }
        }
    }
}
