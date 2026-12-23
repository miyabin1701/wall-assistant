package com.radikkoplayer.sip

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.delay
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * SIP 設定を開く暗証番号（壁のタブレットを他人に触られても登録情報を見られないように）
 * 番号そのものは保存せず、ソルト付きのハッシュだけを持つ。未設定の間は初期値で開く。
 */
object SettingsPin {
    private const val FILE = "settings_pin"
    private const val DEFAULT_PIN = "0000"
    private const val MAX_TRIES = 3
    private const val WAIT_MS = 60_000L
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8

    private var failures = 0
    private var blockedUntil = 0L

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun hash(salt: String, pin: String): String =
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()), Base64.NO_WRAP)

    fun isDefault(context: Context) = prefs(context).getString("hash", null) == null

    /** 連続で間違えた後の残り待ち時間（秒）。0 なら入力できる */
    fun waitSeconds(): Int = ((blockedUntil - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)

    fun check(context: Context, pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val p = prefs(context)
        val stored = p.getString("hash", null)
        val ok = if (stored == null) pin == DEFAULT_PIN
                 else MessageDigest.isEqual(stored.toByteArray(), hash(p.getString("salt", "").orEmpty(), pin).toByteArray())
        if (ok) { failures = 0; return true }
        if (++failures >= MAX_TRIES) {
            failures = 0
            blockedUntil = SystemClock.elapsedRealtime() + WAIT_MS
        }
        return false
    }

    fun set(context: Context, pin: String) {
        val salt = Base64.encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) }, Base64.NO_WRAP)
        prefs(context).edit().putString("salt", salt).putString("hash", hash(salt, pin)).apply()
    }
}

/** 暗証番号の入力（ソフトキーボードを使わず画面の数字ボタンで入れる） */
@Composable
internal fun SettingsPinDialog(onOk: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var wait by remember { mutableStateOf(SettingsPin.waitSeconds()) }
    LaunchedEffect(wait > 0) {
        while (wait > 0) { delay(1000); wait = SettingsPin.waitSeconds() }
    }
    val keyColors = ButtonDefaults.buttonColors(containerColor = Color(0xFF443B4F))

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(320.dp).background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                when {
                    wait > 0 -> "あと${wait}秒お待ちください"
                    wrong -> "違います"
                    pin.isEmpty() -> "暗証番号"
                    else -> "●".repeat(pin.length)
                },
                color = if (wait > 0 || wrong) Color(0xFFFF7766) else Color(0xFFFFCC99), fontSize = 24.sp
            )
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK")).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { key ->
                        Button(
                            onClick = {
                                wrong = false
                                when (key) {
                                    "⌫" -> pin = pin.dropLast(1)
                                    "OK" -> {
                                        if (SettingsPin.check(context, pin)) onOk()
                                        else { wrong = true; wait = SettingsPin.waitSeconds() }
                                        pin = ""
                                    }
                                    else -> if (pin.length < SettingsPin.MAX_LENGTH) pin += key
                                }
                            },
                            enabled = wait == 0,
                            colors = keyColors,
                            modifier = Modifier.width(88.dp).height(56.dp)
                        ) { Text(key, fontSize = 22.sp) }
                    }
                }
            }
            TextButton(onClick = onDismiss) { Text("閉じる", color = Color(0xFF99CCFF)) }
        }
    }
}

/** SIP 設定の「書き換え中」だけに出す暗証番号の変更欄 */
@Composable
internal fun SettingsPinChange(fieldColors: TextFieldColors) {
    val context = LocalContext.current
    var isDefault by remember { mutableStateOf(SettingsPin.isDefault(context)) }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val digits = { s: String -> s.filter(Char::isDigit).take(SettingsPin.MAX_LENGTH) }
    val valid = first.length >= SettingsPin.MIN_LENGTH && first == second

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF16131C), RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("設定画面の暗証番号", color = Color(0xFFFFCC99), fontSize = 20.sp)
            if (isDefault) Text("初期の番号のままです", color = Color(0xFFFF7766), fontSize = 16.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("新しい番号" to first, "もう一度" to second).forEachIndexed { i, (label, value) ->
                OutlinedTextField(value, { v -> if (i == 0) first = digits(v) else second = digits(v) },
                    label = { Text(label) }, modifier = Modifier.width(200.dp), singleLine = true, colors = fieldColors,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            }
            Button(
                onClick = {
                    SettingsPin.set(context, first)
                    first = ""; second = ""; isDefault = false
                    android.widget.Toast.makeText(context, "暗証番号を変えました", android.widget.Toast.LENGTH_SHORT).show()
                },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6699CC))
            ) { Text("番号を変える") }
        }
        Text("${SettingsPin.MIN_LENGTH}〜${SettingsPin.MAX_LENGTH}桁の数字です。ここだけは「保存して接続」を押さなくても、すぐ変わります。",
            color = Color.Gray, fontSize = 13.sp)
    }
}
