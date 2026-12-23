package com.radikkoplayer.data.weather

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelUuid
import android.util.Log
import com.radikkoplayer.sip.SipManager
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/**
 * SwitchBot の温湿度計を Bluetooth の広告（ペアリング不要）から直接読む。HA が無い家向け
 * - 温度はゆっくりしか変わらないので、5分ごとに受信する（通話中は休む）。
 *   屋内外温湿度計は30秒に1回ほどしか値を出さないので、最大60秒受信し、選んだ温湿度計が全部取れたら止める
 * - 場所の設定では "switchbot:<MAC>/temperature" の形でセンサーとして選ぶ
 * - 読み方は pySwitchbot（adv_parsers/meter.py）を参考にした
 */
object SwitchBotBle {
    private const val TAG = "SwitchBotBle"
    private const val COMPANY_ID = 0x0969
    private val SERVICE_UUID = ParcelUuid.fromString("0000fd3d-0000-1000-8000-00805f9b34fb")
    // 古い機種・古いファームウェアはこちらでサービスデータを出す
    private val SERVICE_UUID_OLD = ParcelUuid.fromString("00000d00-0000-1000-8000-00805f9b34fb")
    const val PREFIX = "switchbot:"
    private const val INTERVAL_MS = 5 * 60 * 1000L
    private const val SCAN_MS = 60 * 1000L
    // これより古い値は「受信なし」として出さない
    private const val STALE_MS = 30 * 60 * 1000L

    data class Reading(
        val mac: String, val model: String, val temp: Double, val humidity: Int,
        val battery: Int?, val rssi: Int, val time: Long
    )

    private val readings = ConcurrentHashMap<String, Reading>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null

    fun all(): List<Reading> = readings.values.sortedByDescending { it.rssi }

    fun hasPermission(context: Context) = android.os.Build.VERSION.SDK_INT < 31 ||
        context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    /** "switchbot:AA:BB:.../temperature" の値（古い・未受信なら null） */
    fun read(context: Context, entity: String): Double? {
        ensureRunning(context)
        val mac = entity.removePrefix(PREFIX).substringBefore('/')
        val r = readings[mac]?.takeIf { System.currentTimeMillis() - it.time < STALE_MS } ?: return null
        return if (entity.endsWith("/humidity")) r.humidity.toDouble() else r.temp
    }

    fun entityId(mac: String, kind: String) = "$PREFIX$mac/$kind"

    /** 場所の設定で選ばれている温湿度計の MAC */
    private fun wanted(context: Context): Set<String> =
        HomeAssistant.load(context).places.flatMap { listOf(it.tempEntity, it.humidityEntity) }
            .filter { it.startsWith(PREFIX) }.map { it.removePrefix(PREFIX).substringBefore('/') }.toSet()

    /** 場所の設定で SwitchBot を選んでいる時だけ、5分ごとの受信を始める */
    @Synchronized
    fun ensureRunning(context: Context) {
        if (loop?.isActive == true) return
        val app = context.applicationContext
        loop = scope.launch {
            while (isActive) {
                // 通話中は Bluetooth をヘッドセットに専念させる
                val inCall = SipManager.channels.value.any { it.status != "IDLE" }
                if (!inCall) scanOnce(app, SCAN_MS, wanted(app))
                delay(INTERVAL_MS)
            }
        }
    }

    /** 決まった時間だけ受信して、見つかった温湿度計の値を覚える（設定画面の「探す」からも使う） */
    @SuppressLint("MissingPermission")
    suspend fun scanOnce(context: Context, durationMs: Long, stopWhenSeen: Set<String> = emptySet()): Int {
        if (!hasPermission(context)) { Log.w(TAG, "no BLUETOOTH_SCAN permission"); return 0 }
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return 0
        val seen = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val all = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                all += result.device.address
                // 覚えている温湿度計は、読めなくても生データを残す（電波が来ているかの確かめ用）
                if (readings.containsKey(result.device.address))
                    Log.d(TAG, "raw ${result.device.address} rssi=${result.rssi} ${result.scanRecord?.bytes?.hex()}")
                parse(result)?.let { readings[it.mac] = it; seen += it.mac }
            }
            override fun onScanFailed(errorCode: Int) { Log.w(TAG, "scan failed: $errorCode") }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        withContext(Dispatchers.Main) {
            runCatching { scanner.startScan(null, settings, callback) }.onFailure { Log.w(TAG, "startScan failed", it) }
        }
        // 欲しい温湿度計が全部取れたら早めにやめる
        val until = System.currentTimeMillis() + durationMs
        while (System.currentTimeMillis() < until) {
            if (stopWhenSeen.isNotEmpty() && seen.containsAll(stopWhenSeen)) break
            delay(500)
        }
        withContext(Dispatchers.Main) { runCatching { scanner.stopScan(callback) } }
        Log.i(TAG, "scan up to ${durationMs / 1000}s: ${all.size} devices, ${seen.map { readings[it] }}")
        Log.d(TAG, "devices: $all")
        return seen.size
    }

    private fun parse(result: ScanResult): Reading? {
        val record = result.scanRecord ?: return null
        val service = record.getServiceData(SERVICE_UUID) ?: record.getServiceData(SERVICE_UUID_OLD)
        val mfr = record.getManufacturerSpecificData(COMPANY_ID)
        if (service == null && mfr == null) return null
        if (service == null) Log.d(TAG, "${result.device.address} mfr only=${mfr?.hex()} services=${record.serviceData?.keys}")
        val modelByte = service?.getOrNull(0)?.toInt()?.and(0x7F)
        val model = when (modelByte?.toChar()) {
            'w' -> "屋内外温湿度計"
            'T' -> "温湿度計"
            'i' -> "温湿度計プラス"
            else -> return null   // 温湿度計以外（ボット・カーテンなど）
        }
        // 確かめのため生データも残す（機種ごとに並びが違う）
        Log.d(TAG, "${result.device.address} model=$model service=${service?.hex()} mfr=${mfr?.hex()} rssi=${result.rssi}")
        // 温度・湿度は製造者データの 8〜10 バイト目、無ければサービスデータの 3〜5 バイト目
        val t = mfr?.takeIf { it.size >= 11 }?.copyOfRange(8, 11)
            ?: service?.takeIf { it.size >= 6 }?.copyOfRange(3, 6) ?: return null
        val sign = if (t[1].toInt() and 0x80 != 0) 1 else -1
        val temp = sign * ((t[1].toInt() and 0x7F) + (t[0].toInt() and 0x0F) / 10.0)
        val humidity = t[2].toInt() and 0x7F
        val battery = service?.getOrNull(2)?.toInt()?.and(0x7F)
        return Reading(result.device.address, model, temp, humidity, battery, result.rssi, System.currentTimeMillis())
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
