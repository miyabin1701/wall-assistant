package com.radikkoplayer.security

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.radikkoplayer.data.weather.HomeAssistant
import com.radikkoplayer.remote.RemoteControl
import com.radikkoplayer.sip.SipForegroundService
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Peach = Color(0xFFFFCC99)
private val Blue = Color(0xFF99CCFF)
private val Panel = Color(0xFF16131C)

/** 防犯の設定画面（暗い時の異常音検知 → 録画・外部スピーカーで警報） */
@SuppressLint("MissingPermission")
@Composable
fun SecuritySettingsPane(onUserInteraction: () -> Unit = {}) {
    val context = LocalContext.current
    var s by remember { mutableStateOf(SecuritySettings.load(context)) }
    fun update(new: SecuritySettings) {
        s = new
        SecuritySettings.save(context, new)
        SecurityWatch.apply(context)
        RemoteControl.apply(context)      // Google Home へ警報音を配信する窓口
        onUserInteraction()
    }

    // この画面を開いている間は明るくても音のレベルを表示する（感度の調整用）
    DisposableEffect(Unit) {
        SecurityWatch.apply(context)
        SecurityWatch.monitorForSettings = true
        SecurityWatch.updateListening()
        onDispose {
            SecurityWatch.monitorForSettings = false
            SecurityWatch.updateListening()
        }
    }

    val lux by SecurityWatch.lux.collectAsState()
    val armed by SecurityWatch.armed.collectAsState()
    val level by SecurityWatch.level.collectAsState()
    val lastEvent by SecurityWatch.lastEvent.collectAsState()
    val alarm by SecurityWatch.alarm.collectAsState()
    val timeFmt = remember { SimpleDateFormat("M/d HH:mm:ss", Locale.JAPAN) }

    var cameraOk by remember { mutableStateOf(SecurityRecorder.permitted(context)) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        cameraOk = it
        SipForegroundService.start(context)   // 常駐サービスにカメラ種別を付け直す（裏からでも録画できるように）
    }

    // 警報先の候補: ペアリング済みのオーディオ機器と、HA のスピーカー
    val btOk = context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    val btDevices = remember(btOk) {
        if (!btOk) emptyList() else runCatching {
            context.getSystemService(BluetoothManager::class.java).adapter.bondedDevices
                .filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO }
                .map { it.address to (it.name ?: it.address) }
        }.getOrDefault(emptyList())
    }
    var haPlayers by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var haError by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        HomeAssistant.listMediaPlayers(context)
            .onSuccess { haPlayers = it }
            .onFailure { haError = "Home Assistant のスピーカー一覧を取れません（HA設定を確認）" }
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(150.dp).height(42.dp).background(Color(0xFFCC4455), RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)))
            Spacer(Modifier.width(10.dp))
            Text("SECURITY", color = Peach, fontSize = 28.sp)
            Spacer(Modifier.width(24.dp))
            Switch(checked = s.enabled, onCheckedChange = {
                update(s.copy(enabled = it))
                if (it && !cameraOk) cameraPermission.launch(Manifest.permission.CAMERA)
            })
            Text(if (s.enabled) "暗い時に見張る" else "使わない", color = Color.White, fontSize = 18.sp)
        }
        if (alarm) {
            Button(onClick = { SecurityWatch.stopAlarm() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC3333))) {
                Text("警報を止める", fontSize = 20.sp)
            }
        }

        // ---- 明るさ ----
        Section("明るさ") {
            Text("いまの明るさ: ${if (lux < 0) "--" else "%.1f lx".format(lux)}　" +
                if (!s.enabled) "" else if (armed) "● 見張り中" else "待機中（暗さが30秒続くと見張り開始）",
                color = if (armed) Color(0xFFFF6666) else Color.White, fontSize = 18.sp)
            LabeledSlider("暗いとみなす明るさ", s.darkLux, 0f..50f, "%.0f lx 以下".format(s.darkLux)) {
                update(s.copy(darkLux = it))
            }
        }

        // ---- 音 ----
        Section("音の検知（ガラスの割れる音など）") {
            val over = level.db - level.background
            Text("音: %.0f dB（周りの音 %.0f dB、差 %+.0f dB）高音の割合 %.0f%%".format(level.db, level.background, over, level.hf * 100),
                color = Color.White, fontSize = 16.sp)
            LinearProgressIndicator(
                progress = { (over / 50.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                color = if (over >= s.sensitivityDb) Color(0xFFFF6666) else Color(0xFF66CCFF)
            )
            LabeledSlider("感度（周りより何 dB 大きい音で反応）", s.sensitivityDb, 15f..45f,
                "%.0f dB（小さいほど敏感）".format(s.sensitivityDb)) { update(s.copy(sensitivityDb = it)) }
            Text(lastEvent?.let { "最後の検知: ${timeFmt.format(Date(it.time))}" + (it.file?.let { f -> "　録画 $f" } ?: "") } ?: "検知の記録なし",
                color = Peach, fontSize = 16.sp)
            Text("この画面を開いている間は明るくても音を判定します（検知しても警報は鳴らしません）。手を叩く・物を落とすなどで反応を確かめてください。",
                color = Color.Gray, fontSize = 13.sp)
        }

        // ---- 録画 ----
        Section("録画") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("検知から", color = Color.White)
                listOf(30, 60, 120).forEach { sec ->
                    FilterChip(selected = s.recordSeconds == sec, onClick = { update(s.copy(recordSeconds = sec)) }, label = { Text("${sec}秒") })
                }
                if (!cameraOk) Button(onClick = { cameraPermission.launch(Manifest.permission.CAMERA) }) { Text("カメラを許可") }
            }
            Text("録画は PC の操作画面（防犯）から見られます。保存先: Android/data/${context.packageName}/files/SecurityRec",
                color = Color.Gray, fontSize = 13.sp)
        }

        // ---- 警報 ----
        Section("警報（外部スピーカーだけで鳴らす）") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(checked = s.alarmEnabled, onCheckedChange = { update(s.copy(alarmEnabled = it)) })
                Text(if (s.alarmEnabled) "警報を鳴らす" else "鳴らさない（録画と通知だけ・誤報の様子見）", color = Color.White)
            }
            Text("Bluetooth スピーカー", color = Blue)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = s.btAddress.isBlank(), onClick = { update(s.copy(btAddress = "")) }, label = { Text("使わない") })
                btDevices.forEach { (addr, name) ->
                    FilterChip(selected = s.btAddress == addr, onClick = { update(s.copy(btAddress = addr)) }, label = { Text(name) })
                }
            }
            Text("ヘッドセットを選ぶと耳元で鳴るので、スピーカーを選んでください。つながっていない時は鳴りません（タブレットでは鳴らしません）。",
                color = Color.Gray, fontSize = 13.sp)
            Text("Google Home など（Home Assistant 経由）", color = Blue)
            if (haError.isNotEmpty()) Text(haError, color = Color.Gray, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                haPlayers.forEach { (id, name) ->
                    val on = id in s.haPlayers
                    FilterChip(selected = on, onClick = {
                        update(s.copy(haPlayers = if (on) s.haPlayers - id else s.haPlayers + id))
                    }, label = { Text(name) })
                }
            }
            LabeledSlider("最初の音量", s.startVolume * 100, 5f..100f, "%.0f%%".format(s.startVolume * 100)) {
                update(s.copy(startVolume = it / 100))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(checked = s.escalate, onCheckedChange = { update(s.copy(escalate = it)) })
                Text("止められなければ10秒ごとに大きくする", color = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { SecurityWatch.trigger() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF885533))) { Text("検知テスト（録画・警報）") }
                Button(onClick = { SecurityWatch.stopAlarm() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("警報を止める") }
            }
        }

        // ---- 画面 ----
        Section("画面（タブレットの場所を悟られないように）") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(checked = s.darkScreen, onCheckedChange = { update(s.copy(darkScreen = it)) })
                Text(if (s.darkScreen) "見張り中は暗い時計だけにする（触ると1分だけ戻る）" else "見張り中も画面はそのまま",
                    color = Color.White)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    LabeledSlider("暗い時計の明るさ", s.nightBrightness * 100, 0f..30f, "%.0f%%".format(s.nightBrightness * 100)) {
                        update(s.copy(nightBrightness = it / 100))
                        SecurityWatch.previewNightClock()
                    }
                }
                Button(onClick = { SecurityWatch.previewNightClock() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("20秒試す") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("警報を止める暗証番号", color = Color.White, modifier = Modifier.width(300.dp))
                OutlinedTextField(
                    value = s.disarmPin,
                    onValueChange = { v -> if (v.length <= 8 && v.all { it.isDigit() }) update(s.copy(disarmPin = v)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.width(200.dp)
                )
            }
            Text("警報中も暗い時計のまま見た目を変えません。止めるには画面を3秒長押し → 暗い色の数字で暗証番号を入力（3回間違えると1分受け付けません）。" +
                if (s.disarmPin.isBlank()) "　※暗証番号が未設定なので、今は3秒長押しだけで止まります。" else "",
                color = if (s.disarmPin.isBlank()) Color(0xFFFF9966) else Color.Gray, fontSize = 13.sp)
            Text("PC の操作画面（防犯）からも止められます。", color = Color.Gray, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = Peach, fontSize = 20.sp)
        content()
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, modifier = Modifier.width(300.dp))
        Slider(value = v, onValueChange = { v = it }, onValueChangeFinished = { onChange(v) },
            valueRange = range, modifier = Modifier.weight(1f))
        Text(valueText, color = Peach, modifier = Modifier.width(200.dp))
    }
}

/** 暗くした画面を、触ってからこの時間だけ普通に戻す */
private const val REVEAL_MS = 60_000L
/** 警報中に解除の入力を出すための長押し時間 */
private const val HOLD_MS = 3_000L

/** 暗い時計で雨雲を出す間の、画面の明るさの下限 */
private const val RADAR_MIN_BRIGHTNESS = 0.04f

/**
 * タブレットの場所を悟られないための暗い時計（どの画面よりも上に出す）
 * ただの置き時計に見えるよう、時刻と日付だけを暗く表示する。警報中も見た目は変えない
 * - 見張り中（暗い間）: 暗い時計。触ると 1 分だけ普通の画面に戻る
 * - 警報中: 触っても戻らない。3 秒長押しで暗い色の暗証番号入力が出る（暗証番号なしなら長押しで止まる）
 * - 通話中は見張り中でも出さない（警報中は除く）
 */
@Composable
fun SecurityAlarmOverlay() {
    val alarm by SecurityWatch.alarm.collectAsState()
    val armed by SecurityWatch.armed.collectAsState()
    val s by SecurityWatch.currentSettings.collectAsState()
    val lastTouch by SecurityWatch.lastTouch.collectAsState()
    val channels by com.radikkoplayer.sip.SipManager.channels.collectAsState()
    val inCall = channels.any { it.status != "IDLE" }

    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(lastTouch) {
        val left = lastTouch + REVEAL_MS - System.currentTimeMillis()
        if (left > 0) { revealed = true; delay(left) }
        revealed = false
    }
    val preview by SecurityWatch.preview.collectAsState()
    val dark by SecurityWatch.dark.collectAsState()
    val guard = s.enabled && s.darkScreen && armed
    val black = alarm || preview || (guard && !inCall && !revealed)
    // 防犯を使わない「暗い部屋での表示」は、画面はそのままで明るさだけ下げる
    val dimPreview by SecurityWatch.dimPreview.collectAsState()
    val dimOnly = !black && (dimPreview || (s.nightClock && dark && !inCall && !revealed))
    LaunchedEffect(dimOnly) { SecurityWatch.dimmed.value = dimOnly }
    // 雨雲レーダーは地図だけ暗い色にする。その分、出している間は画面を少し明るくして雨雲の色を見やすくする
    val radarShown by SecurityWatch.radarShown.collectAsState()
    val level = s.nightBrightness.coerceIn(0f, 1f)
        .let { if (dimOnly && radarShown) (it * 3).coerceIn(RADAR_MIN_BRIGHTNESS, 1f) else it }

    // 画面の明るさをこのアプリの間だけ最低にする（システムの明るさ設定は変えない）
    val activity = LocalContext.current as? Activity
    DisposableEffect(black || dimOnly, activity, level) {
        fun setBrightness(v: Float) {
            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = v } }
        }
        setBrightness(if (black || dimOnly) level else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        onDispose { setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    }
    if (!black) return

    var keypad by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf("") }
    var fails by remember { mutableIntStateOf(0) }
    var lockedUntil by remember { mutableLongStateOf(0L) }
    LaunchedEffect(alarm) { if (!alarm) { keypad = false; entered = ""; fails = 0 } }
    // 入力が止まったら隠す
    LaunchedEffect(keypad, entered) {
        if (keypad) { delay(20_000); keypad = false; entered = "" }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(alarm, s.disarmPin) {
            awaitEachGesture {
                awaitFirstDown()
                // 指を離さずに HOLD_MS 押し続けたら長押し（見張り中の普通のタッチは MainActivity 側で画面を戻す）
                val up = withTimeoutOrNull(HOLD_MS) { waitForUpOrCancellation() }
                if (up == null && alarm && System.currentTimeMillis() >= lockedUntil) {
                    if (s.disarmPin.isBlank()) SecurityWatch.stopAlarm() else keypad = true
                }
            }
        },
        contentAlignment = Alignment.Center
    ) {
        if (keypad) {
            val dim = Color(0xFF3A3A3A)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("●".repeat(entered.length).ifEmpty { " " }, color = dim, fontSize = 32.sp)
                listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("C", "0", "")).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { key ->
                            Box(
                                Modifier.size(100.dp).background(Color(0xFF0C0C0C), RoundedCornerShape(50))
                                    .pointerInput(key) {
                                        detectTapGestures {
                                            when (key) {
                                                "" -> Unit
                                                "C" -> entered = ""
                                                else -> {
                                                    entered += key
                                                    if (entered.length >= s.disarmPin.length) {
                                                        if (entered == s.disarmPin) {
                                                            SecurityWatch.stopAlarm()
                                                        } else if (++fails >= 3) {
                                                            // 当てずっぽうで止められないよう、3 回間違えたら 1 分受け付けない
                                                            fails = 0
                                                            lockedUntil = System.currentTimeMillis() + 60_000
                                                            keypad = false
                                                        }
                                                        entered = ""
                                                    }
                                                }
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) { Text(key, color = dim, fontSize = 36.sp) }
                        }
                    }
                }
            }
        } else {
            NightClock()
        }
    }
}

/**
 * 暗い時計（通常の時計画面と同じ書式で、時刻と日付だけ）
 * 通常の時計画面と同じく 10 秒ごとに雨雲レーダーと入れ替える（設定に従い、雨雲がある時だけ／いつも）
 */
@Composable
private fun NightClock() {
    var showRadar by remember { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        while (true) {
            com.radikkoplayer.ui.refreshRadarInBackground(context)
            val now = java.time.LocalTime.now()
            delay(((now.nano / 1_000_000 + 5_000) % 10_000).toLong())
            if (((now.second + 5) / 10) % 2 == 0 && com.radikkoplayer.ui.RadarDisplaySetting.shouldShow(context)) {
                showRadar = true
                delay(10_000)
                showRadar = false
            }
        }
    }
    if (showRadar) com.radikkoplayer.ui.RadarMapRenderer() else NightClockFace()
}

@Composable
private fun NightClockFace() {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val dateFmt = remember { SimpleDateFormat("yyyy/MM/dd (EEE)", Locale.getDefault()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(1000) }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(timeFmt.format(Date(now)), fontSize = 250.sp, color = Color(0xFFDDDDDD))
        Spacer(Modifier.height(16.dp))
        Text(dateFmt.format(Date(now)), fontSize = 64.sp, color = Color(0xFFAAAAAA))
    }
}

/** 明るさを測る物を選ぶ: このタブレットか、HA の照度センサー（照度センサーが無い・アプリから読めないタブレット用） */
@Composable
private fun LuxSourcePicker(entity: String, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    var sensors by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(Unit) { sensors = HomeAssistant.listLuxSensors(context).getOrDefault(emptyList()) }
    // HA に届かない時も、今選んでいる物は出しておく
    val choices = listOf("" to "このタブレット") + sensors +
        (if (entity.isNotBlank() && sensors.none { it.first == entity }) listOf(entity to entity) else emptyList())
    Text("明るさを測る物", color = Color.White, fontSize = 18.sp)
    choices.forEach { (id, name) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = id == entity, onClick = { onSelect(id) })
            Text(if (id.isBlank()) name else "$name（$id）", color = Color.White, fontSize = 16.sp)
        }
    }
    Text("タブレットの明るさが「--」のままの機種では、Home Assistant の照度センサーを選んでください。", color = Color.Gray, fontSize = 14.sp)
}

/** 部屋が暗い間は、画面を暗くする設定（防犯とは別に使える。明るさの値は防犯と共通） */
@Composable
fun NightClockSettings(onUserInteraction: () -> Unit) {
    val context = LocalContext.current
    var s by remember { mutableStateOf(SecuritySettings.load(context)) }
    val lux by SecurityWatch.lux.collectAsState()
    fun update(n: SecuritySettings) { onUserInteraction(); s = n; SecuritySettings.save(context, n); SecurityWatch.apply(context) }

    Text("暗い部屋での表示", color = Color(0xFFFFCC99), fontSize = 26.sp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Switch(checked = s.nightClock, onCheckedChange = { update(s.copy(nightClock = it)) })
        Text(if (s.nightClock) "部屋が暗い間は、画面を暗くする" else "使わない（部屋が暗くても画面はそのまま）", color = Color.White, fontSize = 18.sp)
    }
    if (s.nightClock) {
        LuxSourcePicker(s.luxEntity) { update(s.copy(luxEntity = it)) }
        LabeledSlider("暗いとみなす明るさ", s.darkLux, 0f..50f, "%.0f lx 以下".format(s.darkLux)) { update(s.copy(darkLux = it)) }
        LabeledSlider("暗い時の画面の明るさ", s.nightBrightness * 100, 0f..30f, "%.0f%%".format(s.nightBrightness * 100)) { update(s.copy(nightBrightness = it / 100)) }
        Button(onClick = { onUserInteraction(); SecurityWatch.previewDim() },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("20秒試す") }
        Text("今の明るさ: ${if (lux < 0) "--" else "%.0f lx".format(lux)}　暗さが30秒続くと切り替わり、明るくなると戻ります。触ると1分だけ普通の明るさに戻ります。着信・通話中は普通の明るさです。",
            color = Color.Gray, fontSize = 14.sp)
    }
}
