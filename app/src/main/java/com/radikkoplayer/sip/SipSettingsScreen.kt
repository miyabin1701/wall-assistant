package com.radikkoplayer.sip

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import java.text.Normalizer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.launch

// IME で入力された全角英数字（"１９２．１６８…" 等）を半角にそろえる
internal fun normalizeSipField(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFKC).trim()

internal data class StoredSipSettings(
    val user: String,
    val server: String,
    val port: String,
    val password: String,
    val label: String = "",          // 発信番号の表示名（例 1001）。空ならユーザー名
    val authUser: String = ""        // 認証ID（ひかり電話ルーターのユーザID 例 0004）。空ならユーザー名
) {
    // ポートが既定値(5060)なら省略した Registrar 文字列
    fun registrar(): String =
        if (port.isBlank() || port == "5060") server.trim() else "${server.trim()}:${port.trim()}"
}

/**
 * 回線（発信番号）1つ分。回線ごとに登録先が別でもよい（例: ひかり電話ルーターの内線2つ＋外部の IP 電話サービス）
 * 保存のキーは1回線目が従来どおり（user・server …）、2回線目以降は末尾に番号（user2・server2 …）。
 * 以前の「2つ目の発信番号」は1回線目と同じサーバーだったので、server2 が無ければ1回線目のサーバーを使う
 */
internal data class SipLine(
    val enabled: Boolean = false,
    val user: String = "",
    val password: String = "",
    val server: String = "",
    val port: String = "5060",
    val label: String = "",          // 発信番号の表示名（例 1001）。空ならユーザー名
    val authUser: String = "",       // 認証ID（ひかり電話ルーターのユーザID 例 0004）。空ならユーザー名
    val external: Boolean = false    // 外部の IP 電話サービス（詳細設定のプロキシ・STUN・SRTP を使う）
) {
    fun registrar(): String =
        if (port.isBlank() || port == "5060") server.trim() else "${server.trim()}:${port.trim()}"
    fun usable() = enabled && user.isNotBlank() && password.isNotBlank() && server.isNotBlank()
}

internal const val MAX_SIP_LINES = 4

/** 回線 i の保存キーの末尾（1回線目は無し、2回線目から "2" "3" …） */
internal fun lineSuffix(i: Int) = if (i == 0) "" else "${i + 1}"

/** 詳細設定（外部の IP 電話サービス向け。宅内の FreePBX・ひかり電話ルーターなら既定のままで良い） */
internal data class SipAdvancedSettings(
    val authUser: String = "",       // 認証ID（空ならユーザー名と同じ）
    val proxy: String = "",          // アウトバウンドプロキシ（host[:port]）
    val stun: String = "",           // STUN サーバー（host[:port]）
    val tcp: Boolean = false,        // false = UDP
    val randomPort: Boolean = false, // ローカルポートを 5060 固定にしない
    val srtp: Int = 1                // 0=使わない 1=相手次第 2=必須（Linphone などは暗号化必須でかけてくるので初期値は相手次第）
)

internal object SipSettingsStore {
    private const val FILE = "sip_connection"
    private const val KEY_ALIAS = "radikko_sip_password"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    private fun encrypt(value: String): Pair<String, String> {
        if (value.isEmpty()) return "" to ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP) to
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    }

    private fun decrypt(encrypted: String, iv: String): String {
        if (encrypted.isEmpty() || iv.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun load(context: Context): StoredSipSettings {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return StoredSipSettings(
            normalizeSipField(prefs.getString("user", "").orEmpty()),
            normalizeSipField(prefs.getString("server", "").orEmpty()),
            normalizeSipField(prefs.getString("port", "5060").orEmpty()),
            normalizeSipField(decrypt(
                prefs.getString("password_encrypted", "").orEmpty(),
                prefs.getString("password_iv", "").orEmpty()
            )),
            prefs.getString("label", "").orEmpty().trim(),
            normalizeSipField(prefs.getString("auth_user", "").orEmpty())
        )
    }

    fun loadLines(context: Context): List<SipLine> {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val first = load(context)
        return (0 until MAX_SIP_LINES).map { i ->
            val k = lineSuffix(i)
            if (i == 0) SipLine(
                prefs.getBoolean("enabled", true), first.user, first.password, first.server, first.port,
                first.label, first.authUser, prefs.getBoolean("external", false)
            ) else SipLine(
                prefs.getBoolean("enabled$k", false),
                normalizeSipField(prefs.getString("user$k", "").orEmpty()),
                normalizeSipField(decrypt(
                    prefs.getString("password${k}_encrypted", "").orEmpty(),
                    prefs.getString("password${k}_iv", "").orEmpty()
                )),
                normalizeSipField(prefs.getString("server$k", null) ?: first.server),
                normalizeSipField(prefs.getString("port$k", null) ?: first.port),
                prefs.getString("label$k", "").orEmpty().trim(),
                normalizeSipField(prefs.getString("auth_user$k", "").orEmpty()),
                prefs.getBoolean("external$k", false)
            )
        }
    }

    fun saveLines(context: Context, lines: List<SipLine>) {
        val edit = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        lines.forEachIndexed { i, l ->
            val k = lineSuffix(i)
            val (encrypted, iv) = encrypt(normalizeSipField(l.password))
            edit.putBoolean("enabled$k", l.enabled)
                .putString("user$k", normalizeSipField(l.user))
                .putString("password${k}_encrypted", encrypted)
                .putString("password${k}_iv", iv)
                .putString("server$k", normalizeSipField(l.server))
                .putString("port$k", normalizeSipField(l.port).ifBlank { "5060" })
                .putString("label$k", l.label.trim())
                .putString("auth_user$k", normalizeSipField(l.authUser))
                .putBoolean("external$k", l.external)
        }
        edit.apply()
    }

    fun loadAdvanced(context: Context): SipAdvancedSettings {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return SipAdvancedSettings(
            normalizeSipField(prefs.getString("auth_user", "").orEmpty()),
            normalizeSipField(prefs.getString("proxy", "").orEmpty()),
            normalizeSipField(prefs.getString("stun", "").orEmpty()),
            prefs.getBoolean("tcp", false),
            prefs.getBoolean("random_port", false),
            prefs.getInt("srtp", 1)
        )
    }

    fun saveAdvanced(context: Context, adv: SipAdvancedSettings) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("proxy", normalizeSipField(adv.proxy))
            .putString("stun", normalizeSipField(adv.stun))
            .putBoolean("tcp", adv.tcp)
            .putBoolean("random_port", adv.randomPort)
            .putInt("srtp", adv.srtp)
            .apply()
    }

    fun save(context: Context, user: String, password: String, server: String, port: String) {
        val (encryptedPassword, passwordIv) = encrypt(normalizeSipField(password))
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("user", normalizeSipField(user))
            .putString("server", normalizeSipField(server))
            .putString("port", normalizeSipField(port))
            .putString("password_encrypted", encryptedPassword)
            .putString("password_iv", passwordIv)
            .apply()
    }
}

/** PC のブラウザから電話を操作する窓口の ON/OFF・アドレス・合言葉 */
@Composable
private fun RemoteControlSettings() {
    val context = LocalContext.current
    val remote = com.radikkoplayer.remote.RemoteControl
    var enabled by remember { mutableStateOf(remote.isEnabled(context)) }
    var token by remember { mutableStateOf(remote.token(context)) }
    val running by remote.running.collectAsState()
    val online by com.radikkoplayer.NetworkMonitor.online.collectAsState()
    val url = remember(online, running) { remote.url(context) }
    var contactsOk by remember { mutableStateOf(com.radikkoplayer.remote.PhoneBook.permitted(context)) }
    val contactsPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { contactsOk = it }

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("PCから操作", color = Color(0xFFFFCC99), fontSize = 20.sp)
            Switch(checked = enabled, onCheckedChange = {
                enabled = it
                remote.setEnabled(context, it)
                // PC 画面の電話帳一覧に使う
                if (it && !contactsOk) contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
            })
            Text(if (running) "受付中" else "停止中", color = if (running) Color(0xFF99FF99) else Color.Gray)
        }
        if (enabled) {
            Text("PC のブラウザで開く: $url", color = Color.White, fontSize = 18.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("合言葉: $token", color = Color.White, fontSize = 22.sp)
                Button(onClick = { token = remote.regenerateToken(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("作り直す") }
            }
            if (!contactsOk) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("PC 画面で電話帳を使うには連絡先の許可が必要です", color = Color(0xFFFFCC99))
                    Button(onClick = { contactsPermission.launch(android.Manifest.permission.READ_CONTACTS) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) { Text("許可する") }
                }
            }
        }
        Text("同じ Wi-Fi（家の LAN）の PC から発信・応答・切断ができます。通話の音声はこのタブレットの Bluetooth ヘッドセットで聞こえます。" +
            "合言葉を知っている人は誰でも操作できるので、見られたら作り直してください。",
            color = Color.Gray, fontSize = 13.sp)
    }
}

/** 壁掛け用: 端末の起動時に自動で開く・電池の最適化の対象外 */
@Composable
private fun AutoStartSettings() {
    val context = LocalContext.current
    val auto = com.radikkoplayer.AutoStart
    var enabled by remember { mutableStateOf(auto.isEnabled(context)) }
    // 設定画面から戻った時に許可の状態を読み直す
    var canOpen by remember { mutableStateOf(auto.canOpenScreen(context)) }
    var batteryOk by remember { mutableStateOf(auto.isBatteryExempt(context)) }
    var isHome by remember { mutableStateOf(auto.isHomeApp(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        canOpen = auto.canOpenScreen(context)
        batteryOk = auto.isBatteryExempt(context)
        isHome = auto.isHomeApp(context)
        onPauseOrDispose { }
    }

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("端末の起動時に自動で開く", color = Color(0xFFFFCC99), fontSize = 20.sp)
            Switch(checked = enabled, onCheckedChange = { enabled = it; auto.setEnabled(context, it) })
        }
        if (enabled) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(if (canOpen) "画面を直接開く: 許可済み" else "画面を直接開くには「他のアプリの上に重ねて表示」の許可が必要です",
                    color = if (canOpen) Color(0xFF99FF99) else Color(0xFFFFCC99))
                if (!canOpen) Button(onClick = { runCatching { context.startActivity(auto.overlaySettingsIntent(context)) } },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) { Text("許可する") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (batteryOk) "電池の最適化: 対象外（OK）" else "電池の最適化の対象になっています（夜間に通信が止まることがあります）",
                color = if (batteryOk) Color(0xFF99FF99) else Color(0xFFFFCC99))
            if (!batteryOk) Button(onClick = { runCatching { context.startActivity(auto.batteryExemptIntent(context)) } },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) { Text("対象外にする") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (isHome) "ホームアプリ: このアプリ（ほかのアプリは画面メニューの「ほかのアプリ…」から）"
                else "ホームアプリにすると、ホームボタンでこの画面に戻ります",
                color = if (isHome) Color(0xFF99FF99) else Color(0xFFFFCC99))
            Button(onClick = { runCatching { context.startActivity(auto.homeSettingsIntent()) } },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) { Text(if (isHome) "変更" else "ホームアプリにする") }
        }
        Text("夜中のアップデートで再起動された後や、アプリが止められて待ち受けだけ再開した時も、画面が自動で前に出ます。" +
            "画面ロックにパスワード等があると、ロック解除するまでは立ち上がれません（壁掛けでは画面ロック「なし」を推奨）。" +
            "許可が無い時は通知から開きます。",
            color = Color.Gray, fontSize = 13.sp)
    }
}

// 等幅フォント（l と 1、O と 0 を見分けやすい）で少し大きく
// 入力欄の枠に対して標準の文字が小さいので大きめに
private val fieldTextStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp)

private val passwordTextStyle = androidx.compose.ui.text.TextStyle(
    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 24.sp, letterSpacing = 2.sp)

private fun passwordMask(show: Boolean): androidx.compose.ui.text.input.VisualTransformation =
    if (show) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation()

/** パスワード欄の目玉ボタン（表示中は目、隠している時は斜線入りの目） */
@Composable
private fun EyeToggle(visible: Boolean, onChange: (Boolean) -> Unit) {
    IconButton(onClick = { onChange(!visible) }) {
        val color = Color(0xFFCC99CC)
        androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
            val w = size.width; val h = size.height
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.08f)
            val eye = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.04f, h * 0.5f)
                quadraticBezierTo(w * 0.5f, h * 0.02f, w * 0.96f, h * 0.5f)
                quadraticBezierTo(w * 0.5f, h * 0.98f, w * 0.04f, h * 0.5f)
                close()
            }
            drawPath(eye, color, style = stroke)
            drawCircle(color, radius = w * 0.14f, center = center)
            if (!visible) drawLine(color, androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.12f),
                androidx.compose.ui.geometry.Offset(w * 0.88f, h * 0.88f), strokeWidth = w * 0.09f)
        }
    }
}

/** 回線1つ分の入力欄（1回線目は常に使う、2回線目以降はスイッチで使う／使わない） */
@Composable
private fun SipLineCard(
    index: Int, line: SipLine, status: String?, locked: Boolean,
    fieldColors: TextFieldColors, onChange: (SipLine) -> Unit
) {
    // 目玉ボタンでパスワードを表示（小さいキーボードでの打ち間違いを確かめられるように）
    var showPassword by remember { mutableStateOf(false) }
    val ascii = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrect = false)
    Column(
        Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("回線${index + 1}", color = Color(0xFFFFCC99), fontSize = 20.sp)
            if (index > 0) Switch(checked = line.enabled, enabled = !locked, onCheckedChange = { onChange(line.copy(enabled = it)) })
            if (index == 0 || line.enabled) {
                Text("外部のIP電話サービス", color = Color.White, fontSize = 16.sp)
                Switch(checked = line.external, enabled = !locked, onCheckedChange = { onChange(line.copy(external = it)) })
            }
            status?.let { Text("登録状態: $it", color = Color(0xFF99FF99)) }
        }
        if (index > 0 && !line.enabled) return@Column
        // 英数キーボードを指定して日本語 IME の全角入力を避ける（保存時にも半角へ正規化）
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(line.server, { onChange(line.copy(server = it)) }, label = { Text("SIPサーバー（例 192.168.0.1）") },
                modifier = Modifier.weight(2f), singleLine = true, enabled = !locked, colors = fieldColors, textStyle = fieldTextStyle,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false))
            OutlinedTextField(line.port, { onChange(line.copy(port = normalizeSipField(it).filter(Char::isDigit).take(5))) },
                label = { Text("ポート") },
                modifier = Modifier.weight(0.7f), singleLine = true, enabled = !locked, colors = fieldColors, textStyle = fieldTextStyle,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(line.label, { onChange(line.copy(label = it)) }, label = { Text("表示名（例 1001）") },
                modifier = Modifier.weight(1f), singleLine = true, enabled = !locked, colors = fieldColors, textStyle = fieldTextStyle)
        }
        // ひかり電話ルーターは「内線番号（例 14）」で名乗り「ユーザID（例 0004）」で認証する
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(line.user, { onChange(line.copy(user = it)) }, label = { Text("ユーザー名／内線番号") },
                modifier = Modifier.weight(1f), singleLine = true, enabled = !locked, colors = fieldColors, textStyle = fieldTextStyle,
                keyboardOptions = ascii)
            OutlinedTextField(line.authUser, { onChange(line.copy(authUser = it)) }, label = { Text("認証ID（空なら同じ）") },
                modifier = Modifier.weight(1f), singleLine = true, enabled = !locked, colors = fieldColors, textStyle = fieldTextStyle,
                keyboardOptions = ascii)
            OutlinedTextField(line.password, { onChange(line.copy(password = it)) }, label = { Text("パスワード（暗号化保存）") },
                modifier = Modifier.weight(1.4f), singleLine = true, enabled = !locked,
                visualTransformation = passwordMask(showPassword), colors = fieldColors,
                textStyle = passwordTextStyle,
                trailingIcon = if (locked) null else ({ EyeToggle(showPassword) { showPassword = it } }),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false))
        }
    }
}

/** 保留音（発信番号ごと）: アプリで流す／交換機に任せる／無音、曲の選択と試聴 */
@Composable
private fun HoldMusicSettings(accounts: List<SipAccountState>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var previewSlot by remember { mutableStateOf(-1) }
    var version by remember { mutableStateOf(0) }          // 設定を変えたら表示を読み直す
    var importingSlot by remember { mutableStateOf(-1) }
    var pickSlot by remember { mutableStateOf(-1) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        val slot = pickSlot
        if (uri == null || slot < 0) return@rememberLauncherForActivityResult
        val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "選んだ曲"
        importingSlot = slot
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { HoldMusic.import(context, slot, uri, name) }
            importingSlot = -1
            version++
            if (!ok) android.widget.Toast.makeText(context, "この曲は読み込めませんでした", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    DisposableEffect(Unit) { onDispose { HoldMusic.stopPreview() } }

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("保留音", color = Color(0xFFFFCC99), fontSize = 20.sp)
        val slots = accounts.map { it.slot }.ifEmpty { listOf(0) }
        slots.forEach { slot ->
            key(slot, version) {
                var mode by remember { mutableStateOf(HoldMusic.mode(context, slot)) }
                val name = remember { HoldMusic.customName(context, slot) }
                val label = accounts.firstOrNull { it.slot == slot }?.label ?: ""
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (label.isNotBlank()) label else "${slot + 1}つ目", color = Color.White, fontSize = 18.sp,
                        modifier = Modifier.width(90.dp))
                    listOf(HoldMusic.MODE_APP to "アプリで流す", HoldMusic.MODE_PBX to "交換機に任せる", HoldMusic.MODE_SILENT to "無音")
                        .forEach { (m, text) ->
                            FilterChip(selected = mode == m, onClick = { mode = m; HoldMusic.setMode(context, slot, m) },
                                label = { Text(text) })
                        }
                }
                if (mode == HoldMusic.MODE_APP) {
                    Row(Modifier.padding(start = 102.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("曲: " + when {
                            importingSlot == slot -> "読み込み中…"
                            name.isBlank() -> "既定の保留音"
                            else -> name
                        }, color = Color(0xFF99CCFF), modifier = Modifier.widthIn(max = 360.dp), maxLines = 1)
                        Button(onClick = { pickSlot = slot; picker.launch(arrayOf("audio/*")) }, enabled = importingSlot < 0,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("曲を選ぶ") }
                        if (name.isNotBlank()) {
                            Button(onClick = { HoldMusic.stopPreview(); previewSlot = -1; HoldMusic.resetToDefault(context, slot); version++ },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("既定に戻す") }
                        }
                        Button(onClick = {
                            val starting = previewSlot != slot
                            HoldMusic.stopPreview()
                            previewSlot = -1
                            if (starting) {
                                HoldMusic.togglePreview(context, slot) { previewSlot = -1 }
                                previewSlot = slot
                            }
                        }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) {
                            Text(if (previewSlot == slot) "■ 止める" else "▶ 試聴")
                        }
                    }
                }
            }
        }
        Text("アプリで流す: 保留中、相手にこの曲が繰り返し聞こえます（ひかり電話ルーターに直接つなぐ場合はこちら）。" +
            "交換機に任せる: FreePBX などで保留音を設定している場合に。無音: こちらの声を止めるだけです。" +
            "曲は MP3 などの音声ファイルを選べます（最大5分）。",
            color = Color.Gray, fontSize = 13.sp)
    }
}

@Composable
fun SipSettingsScreen(onClose: () -> Unit) {
    // 接続先を切り替えたら入力欄を読み直す
    var profileVersion by remember { mutableStateOf(0) }
    androidx.compose.runtime.key(profileVersion) {
        SipSettingsContent(onClose) { profileVersion++ }
    }
}

/** 接続先の切り替え（デバッグ版だけ）: 保存済みの設定に名前を付けて控え、押すとその設定で登録し直す */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SipProfileSwitcher(onSwitched: () -> Unit) {
    val context = LocalContext.current
    var names by remember { mutableStateOf(SipProfiles.run { importFreepbxBackup(context); names(context) }) }
    var newName by remember { mutableStateOf("") }
    var deleteName by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().background(Color(0xFF1C1612), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("接続先の切り替え（デバッグ版のみ）", color = Color(0xFFFFCC99), fontSize = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            names.forEach { name ->
                Box(
                    Modifier.background(Color(0xFF443B4F), RoundedCornerShape(20.dp))
                        .combinedClickable(
                            onClick = {
                                if (SipProfiles.switchTo(context, name)) {
                                    android.widget.Toast.makeText(context, "「$name」に切り替えました", android.widget.Toast.LENGTH_SHORT).show()
                                    onSwitched()
                                }
                            },
                            onLongClick = { deleteName = name })
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) { Text(name, color = Color.White, fontSize = 18.sp) }
            }
            if (names.isEmpty()) Text("（まだありません）", color = Color.Gray)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newName, { newName = it }, label = { Text("名前（例 HGW）") },
                modifier = Modifier.width(260.dp), singleLine = true, textStyle = fieldTextStyle)
            Button(
                onClick = {
                    SipProfiles.saveCurrent(context, newName.trim())
                    names = SipProfiles.names(context)
                    newName = ""
                },
                enabled = newName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))
            ) { Text("今の設定を控える") }
        }
        Text("控えるのは「保存」済みの設定です（入力中の内容は先に保存）。押すとその設定で登録し直します。長押しで削除。",
            color = Color.Gray, fontSize = 13.sp)
    }
    deleteName?.let { name ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteName = null },
            title = { Text("「$name」を削除") },
            confirmButton = { TextButton(onClick = {
                SipProfiles.delete(context, name); names = SipProfiles.names(context); deleteName = null
            }) { Text("削除") } },
            dismissButton = { TextButton(onClick = { deleteName = null }) { Text("やめる") } }
        )
    }
}

@Composable
private fun SipSettingsContent(onClose: () -> Unit, onProfileSwitched: () -> Unit) {
    val context = LocalContext.current
    val lines = remember { SipSettingsStore.loadLines(context).toMutableStateList() }
    val status by SipManager.status.collectAsState()
    val storedAdv = remember { SipSettingsStore.loadAdvanced(context) }
    var showAdvanced by remember { mutableStateOf(storedAdv != SipAdvancedSettings()) }
    var proxy by remember { mutableStateOf(storedAdv.proxy) }
    var stun by remember { mutableStateOf(storedAdv.stun) }
    var tcp by remember { mutableStateOf(storedAdv.tcp) }
    var randomPort by remember { mutableStateOf(storedAdv.randomPort) }
    var srtp by remember { mutableStateOf(storedAdv.srtp) }
    var nameDomains by remember { mutableStateOf(CallFilter.nameDomains(context)) }
    val accounts by SipManager.accounts.collectAsState()
    // 登録情報は普段はロックし、解除した間だけ書き換えられる（テストの操作で誤って変えないように）
    var locked by remember { mutableStateOf(true) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Color(0xFFFF9966),
        unfocusedBorderColor = Color(0xFFCC99CC),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = Color(0xFFFFCC99),
        unfocusedLabelColor = Color(0xFFCC99CC),
        cursorColor = Color(0xFFFF9966),
        disabledBorderColor = Color(0xFF554B60),
        disabledTextColor = Color(0xFFCCCCCC),
        disabledLabelColor = Color(0xFF998899)
    )
    val canSave = lines[0].user.isNotBlank() && lines[0].password.isNotBlank() && lines[0].server.isNotBlank()
    fun saveAndConnect() {
        SipSettingsStore.saveLines(context, lines.mapIndexed { i, l -> if (i == 0) l.copy(enabled = true) else l })
        SipSettingsStore.saveAdvanced(context, SipAdvancedSettings("", proxy, stun, tcp, randomPort, srtp))
        CallFilter.setNameDomains(context, nameDomains)
        nameDomains = CallFilter.nameDomains(context)
        SipManager.applyOptions(SipSettingsStore.loadAdvanced(context))
        SipSettingsStore.loadLines(context).forEachIndexed { i, l -> lines[i] = l }   // 半角にそろえた値を表示
        SipManager.registerStored(context)
        locked = true
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black)
            .verticalScroll(androidx.compose.foundation.rememberScrollState())   // 詳細設定を開くと画面に収まらない
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(150.dp).height(42.dp)
                    .background(Color(0xFFFF9966), RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
            )
            Spacer(Modifier.width(10.dp))
            Text("SIP CONNECTION", color = Color(0xFFFFCC99), fontSize = 28.sp)
        }

        Text("4 LINE / 2 CHANNEL / BLUETOOTH HANDSET", color = Color(0xFF99CCFF), fontSize = 16.sp)

        Text("登録状態: $status", color = Color(0xFF99FF99), fontSize = 18.sp)

        Row(
            Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (locked) {
                Text("🔒 登録情報はロック中", color = Color(0xFFFFCC99), fontSize = 20.sp)
                Button(onClick = { locked = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))) { Text("🔓 書き換えを許可") }
            } else {
                Text("🔓 書き換え中", color = Color(0xFFFF9966), fontSize = 20.sp)
                Button(
                    onClick = { saveAndConnect() },
                    enabled = canSave,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))
                ) { Text("保存して接続") }
                Button(
                    onClick = {
                        SipSettingsStore.loadLines(context).forEachIndexed { i, l -> lines[i] = l }
                        val adv = SipSettingsStore.loadAdvanced(context)
                        proxy = adv.proxy; stun = adv.stun; tcp = adv.tcp; randomPort = adv.randomPort; srtp = adv.srtp
                        nameDomains = CallFilter.nameDomains(context)
                        locked = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))
                ) { Text("変更をやめる") }
                Button(onClick = { SipManager.unregister() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC6666))) { Text("切断") }
            }
        }

        if (!locked) SettingsPinChange(fieldColors)

        if (com.radikkoplayer.BuildConfig.DEBUG && !locked) SipProfileSwitcher(onProfileSwitched)

        lines.forEachIndexed { i, line ->
            SipLineCard(i, line, accounts.firstOrNull { it.slot == i }?.status, locked, fieldColors) { lines[i] = it }
        }
        Text("ひかり電話ルーターに直接つなぐ時は、内線番号に「14」など、認証IDに内線設定のユーザID（例 0004）を入れます（番号ごとに内線を作る）。" +
            "外部の IP 電話サービス（050 番号など）の回線は「外部のIP電話サービス」をオンにすると、下の詳細設定（プロキシ・STUN・暗号化）をその回線だけに使います。" +
            "電話画面の左上の番号ボタンを押すたびに発信番号が切り替わります。",
            color = Color.Gray, fontSize = 13.sp)

        TextButton(onClick = { showAdvanced = !showAdvanced }) {
            Text(if (showAdvanced) "▼ 詳細設定（「外部のIP電話サービス」の回線に使う）" else "▶ 詳細設定（「外部のIP電話サービス」の回線に使う）",
                color = Color(0xFF99CCFF), fontSize = 16.sp)
        }
        if (showAdvanced) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(proxy, { proxy = it }, label = { Text("アウトバウンドプロキシ") },
                    modifier = Modifier.weight(1f), singleLine = true, enabled = !locked, colors = fieldColors, textStyle = fieldTextStyle,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false))
                OutlinedTextField(stun, { stun = it }, label = { Text("STUNサーバー") },
                    modifier = Modifier.weight(1f), singleLine = true, enabled = !locked, colors = fieldColors, textStyle = fieldTextStyle,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("通信方式", color = Color.White)
                FilterChip(selected = !tcp, enabled = !locked, onClick = { tcp = false }, label = { Text("UDP") })
                FilterChip(selected = tcp, enabled = !locked, onClick = { tcp = true }, label = { Text("TCP") })
                Text("　音声暗号化(SRTP)", color = Color.White)
                listOf("使わない", "相手次第", "必須").forEachIndexed { i, name ->
                    FilterChip(selected = srtp == i, enabled = !locked, onClick = { srtp = i }, label = { Text(name) })
                }
                Text("　ランダムポート", color = Color.White)
                Switch(checked = randomPort, enabled = !locked, onCheckedChange = { randomPort = it })
            }
            Text("TLS は未対応（PJSIP を OpenSSL 付きでビルドし直す必要あり）。通信方式・STUN・ポートの変更はアプリ再起動後に反映されます。",
                color = Color.Gray, fontSize = 13.sp)
            OutlinedTextField(nameDomains, { nameDomains = it }, label = { Text("名前でかかってくる着信を受けるドメイン（1行に1つ）") },
                modifier = Modifier.fillMaxWidth(), minLines = 2, enabled = !locked, colors = fieldColors, textStyle = fieldTextStyle,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false))
            Text("ここにあるドメインの相手（yourname@sip.linphone.org など）は、番号でなくても偽装番号として拒否しません。" +
                "ない時は「未登録ドメイン」として偽装番号と一緒に拒否し、着信履歴にドメインが残ります。" +
                "example.org と書けば sip.example.org なども含みます。050 番号の事業者のドメインは書かないでください（番号の確認が効かなくなります）。",
                color = Color.Gray, fontSize = 13.sp)
        }

        HoldMusicSettings(accounts)

        RingSoundSettings()

        HeadsetCallTestSettings()

        HeadsetButtonTestSettings()

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            var engage by remember { mutableStateOf(EngageVoice.enabled(context)) }
            Text("発信時に「Engage」としゃべる", color = Color(0xFFFFCC99), fontSize = 18.sp)
            Switch(checked = engage, onCheckedChange = {
                engage = it
                EngageVoice.setEnabled(context, it)
                if (it) EngageVoice.play(context)
            })
        }

        RemoteControlSettings()

        AutoStartSettings()

        // 書き換え中は、上まで戻らずに保存できるよう下にも置く
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!locked) {
                Button(onClick = { saveAndConnect(); onClose() }, enabled = canSave,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))) {
                    Text("保存して戻る")
                }
            }
            Button(onClick = onClose,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC99CC))) {
                Text(if (locked) "電話画面へ戻る" else "保存せずに戻る", color = Color.Black)
            }
        }
    }
}
