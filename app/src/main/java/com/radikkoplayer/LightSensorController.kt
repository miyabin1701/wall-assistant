package com.radikkoplayer.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlinx.coroutines.*
import com.radikkoplayer.BuildConfig

//import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.*
import kotlinx.coroutines.delay

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
//import android.content.Context
//import android.hardware.Sensor
//import android.hardware.SensorEvent
//import android.hardware.SensorEventListener
//import android.hardware.SensorManager
//import android.provider.Settings
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlin.math.log10

import androidx.lifecycle.compose.LocalLifecycleOwner


class LightSensorController(
    private val context: Context,
    private val onBrightnessUpdate: (Float) -> Unit
) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var lightSensor: Sensor? = null
    private var lastLux = 0f
    private var job: Job? = null

    fun start() {
        lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
        lightSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            startAutoAdjustLoop()
        } ?: Log.w("LightSensor", "照度センサーが見つかりません")
    }

    private fun startAutoAdjustLoop() {
        job = CoroutineScope(Dispatchers.Default).launch {
            val interval = if (BuildConfig.DEBUG) 1_000L else 10_000L
            while (isActive) {
                delay(interval)
                val target = smoothBrightness(lastLux)
                withContext(Dispatchers.Main) {
                    onBrightnessUpdate(target)
                }
            }
        }
    }

    private fun smoothBrightness(lux: Float): Float {
        // シンプルな対数スケールマッピング例（0〜1）
        return (Math.log10(lux.coerceIn(1f, 1000f).toDouble()) / 3.0).toFloat()
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        job?.cancel()
    }

    override fun onSensorChanged(event: SensorEvent) {
        lastLux = event.values[0]
        Log.d("LightSensor", "lux=${"%.1f".format(lastLux)}")
    }

    fun getLastLux(): Float = lastLux
//    もし @Composable 内から使う場合は：
//    val lux by remember { mutableStateOf(LightSensorController.getLastLux()) }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}


/*
@Composable
fun AutoBrightnessController(context: Context) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var lastBrightness by remember { mutableStateOf(-1) }

    // --- 照度センサー常駐管理 ---
    val sensorManager = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    var currentLux by remember { mutableStateOf(100f) }

    DisposableEffect(lifecycleOwner) {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                currentLux = event.values[0]
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        val lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (lightSensor != null) {
            sensorManager.registerListener(listener, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    // --- 輝度制御ループ ---
    LaunchedEffect(Unit) {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Log.w("WRITE_SETTINGS", "WRITE_SETTINGS 許可リクエストの設定画面を開きました。")
        }
        while (true) {
            val normalized = normalizeBrightness(currentLux)
            val brightnessValue = (normalized * 255).toInt().coerceIn(10, 255)

            if (brightnessValue != lastBrightness) {
                try {
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        brightnessValue
                    )
                    lastBrightness = brightnessValue
                    Log.d("AutoBrightness", "Brightness updated to $brightnessValue (lux=$currentLux)")
                } catch (e: Exception) {
                    Log.e("AutoBrightness", "Failed to update brightness", e)
                }
            }

            val interval = if (BuildConfig.DEBUG) 10_000L else 30_000L
            delay(interval)
        }
    }
}
*/


@SuppressLint("MissingPermission")
fun getAmbientLightLevel(context: Context): Float {
    val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    val lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    var lux = 0f

    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            lux = event?.values?.get(0) ?: 0f
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    sensorManager.registerListener(listener, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
    Thread.sleep(200)
    sensorManager.unregisterListener(listener)
    return lux
}


fun normalizeBrightness(lux: Float): Float {
    // lux: 照度センサーの値（単位: lx）
    // 1〜1000 lx の範囲に丸めてから、logスケールで0〜1に正規化
    return (Math.log10(lux.coerceIn(1f, 1000f).toDouble()) / 3.0).toFloat()
}


@Composable
fun AutoBrightnessController(context: Context) {
    val prefs = remember {
        context.getSharedPreferences("brightness_backup", Context.MODE_PRIVATE)
    }

    // 🔹 起動時に前回保存された値を取得
    val savedBrightness = prefs.getInt("base_brightness", -1)
    val normalExit = prefs.getBoolean("last_exit_normal", true)

    if (!normalExit && savedBrightness in 0..255) {
        // ⚠️ 前回異常終了していたら復元
        try {
            if (Settings.System.canWrite(context)) {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    savedBrightness
                )
                Log.w("AutoBrightness", "Restored brightness from abnormal exit: $savedBrightness")
            }
        } catch (e: Exception) {
            Log.e("AutoBrightness", "Restore failed", e)
        }
    }

    // 🔹 現在の明るさを基準値として再設定
    var baseBrightness by remember {
        mutableStateOf(
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                128
            )
        )
    }

    // 🔹 センサー制御など（省略）
    LaunchedEffect(Unit) {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Log.w("WRITE_SETTINGS", "WRITE_SETTINGS 許可リクエストの設定画面を開きました。")
        }
        while (true) {
            val lux = getAmbientLightLevel(context)
            val normalized = normalizeBrightness(lux)
            val adjusted = (baseBrightness * normalized).toInt().coerceIn(10, 255)

            try {
                if (Settings.System.canWrite(context)) {
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        adjusted
                    )
                }
            } catch (e: Exception) {
                Log.e("AutoBrightness", "Failed to apply brightness", e)
            }

            delay(2000)
        }
    }

    // 🔹 終了時処理（正常終了フラグONにして復元）
    DisposableEffect(Unit) {
        onDispose {
            try {
                prefs.edit()
                    .putInt("base_brightness", baseBrightness)
                    .putBoolean("last_exit_normal", true)
                    .apply()

                if (Settings.System.canWrite(context)) {
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        baseBrightness
                    )
                    Log.d("AutoBrightness", "Restored brightness to $baseBrightness on exit")
                }
            } catch (e: Exception) {
                Log.e("AutoBrightness", "onDispose restore failed", e)
            }
        }
    }

    // 🔹 起動時に「まだ正常終了前」状態にしておく
    DisposableEffect(Unit) {
        prefs.edit().putBoolean("last_exit_normal", false).apply()
        onDispose { }
    }
}


