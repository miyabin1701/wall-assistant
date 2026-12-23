// ConfigManager.kt
package com.radikkoplayer.settings

import android.content.Context
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import java.io.File
import androidx.compose.ui.Alignment

private const val CONFIG_FILE_NAME = "radikko_config.json"

@OptIn(kotlinx.serialization.InternalSerializationApi::class)
@Serializable
data class SettingsData(
    val email: String = "",
    val password: String = "",
    val volume: Int = 30,
    val radioPremium: Boolean = false,
    val radioStation: String = "",
    val recordFolder: String = "",
    var clockIdleSeconds: Int = 60,
    var mode: String = "normal",  // "normal", "timer", "radio"
    val documentFolderUri: String = ""
)

object ConfigManager {
    fun save(context: Context, settings: SettingsData) {
        val file = File(context.filesDir, CONFIG_FILE_NAME)
        file.writeText(Json.encodeToString(settings))
    }

    fun load(context: Context): SettingsData {
        val file = File(context.filesDir, CONFIG_FILE_NAME)
        if (!file.exists()) return SettingsData()
        return try {
            Json.decodeFromString(file.readText())
        } catch (e: Exception) {
            SettingsData()
        }
    }
}

@Composable
fun ConfigSettingsScreen() {
    val context = LocalContext.current
    var settings by remember { mutableStateOf(ConfigManager.load(context)) }
    var showPassword by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(16.dp)) {
        Text("設定", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = settings.email,
            onValueChange = { settings = settings.copy(email = it) },
            label = { Text("メールアドレス") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = settings.password,
            onValueChange = { settings = settings.copy(password = it) },
            label = { Text("パスワード") },
            visualTransformation = if (showPassword || settings.password.isEmpty())
                VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(showPassword) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, _ -> },
                        onDragEnd = {
                            if (showPassword) {
                                showPassword = false
                            } else if (settings.password.isNotEmpty()) {
                                showBiometricPrompt(context) {
                                    showPassword = true
                                }
                            }
                        }
                    )
                }
        )

        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("プレミアム有効")
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = settings.radioPremium,
                onCheckedChange = { settings = settings.copy(radioPremium = it) }
            )
        }

        Spacer(Modifier.height(8.dp))

        Text("音量: ${settings.volume}")
        Slider(
            value = settings.volume.toFloat(),
            onValueChange = { settings = settings.copy(volume = it.toInt()) },
            valueRange = 0f..100f
        )

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = settings.clockIdleSeconds.toString(),
            onValueChange = {
                settings = settings.copy(
                    clockIdleSeconds = it.toIntOrNull()?.coerceIn(10, 3600) ?: 60
                )
            },
            label = { Text("無操作で時計表示するまでの秒数") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        Button(onClick = {
            ConfigManager.save(context, settings)
            Toast.makeText(context, "設定を保存しました", Toast.LENGTH_SHORT).show()
        }) {
            Text("保存")
        }
    }
}

private fun showBiometricPrompt(context: Context, onSuccess: () -> Unit) {
    val executor = ContextCompat.getMainExecutor(context)
    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle("認証が必要です")
        .setSubtitle("パスワードを表示するには認証してください")
        .setNegativeButtonText("キャンセル")
        .build()

    val biometricPrompt = BiometricPrompt(
        context as FragmentActivity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }
        }
    )
    biometricPrompt.authenticate(promptInfo)
}

// ConfigManager.kt
//package com.radikkoplayer.settings

@OptIn(kotlinx.serialization.InternalSerializationApi::class)
@kotlinx.serialization.Serializable
data class StationEntry(
    val area: String,
    val id: String,
    val name: String
)

fun loadStationListFromAssetsOrThrow(context: Context, filename: String = "stations.tsv"): List<StationEntry> {
    context.assets.open(filename).bufferedReader(Charsets.UTF_8).useLines { lines ->
        return lines.mapNotNull { line ->
            val parts = line.split("\t")
            if (parts.size >= 3)
                StationEntry(parts[0].trim(), parts[1].trim(), parts[2].trim())
            else null
        }.toList()
    }
}
