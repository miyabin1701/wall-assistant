package com.radikkoplayer.data.weather

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 室内の温湿度の表示用（場所ごと） */
data class IndoorReading(val label: String, val temp: Double?, val humidity: Double?)

/** Home Assistant のセンサー（一覧表示・選択用） */
data class HaSensor(val entityId: String, val name: String, val deviceClass: String, val state: String, val unit: String)

/** 1か所分の設定（表示名＋温度センサー＋湿度センサー） */
data class HaPlace(val label: String = "", val tempEntity: String = "", val humidityEntity: String = "")

/**
 * Home Assistant から室内の温湿度を読む（REST API + 長期アクセストークン）
 * - 将来のエアコン制御も同じ接続設定を使う想定（climate エンティティ）
 * - homeassistant.local は Android アプリから名前解決できないことがあるので IP 指定を推奨
 */
object HomeAssistant {
    private const val TAG = "HomeAssistant"
    private const val PREFS = "home_assistant"
    private const val REFRESH_MS = 60 * 1000L
    const val MAX_PLACES = 2

    data class Config(val url: String, val token: String, val places: List<HaPlace>) {
        // SwitchBot（Bluetooth）だけなら HA の URL・トークンは要らない
        val enabled get() = places.any { it.tempEntity.isNotBlank() || it.humidityEntity.isNotBlank() }
    }

    private var cache: List<IndoorReading> = emptyList()
    private var cacheAt = 0L

    /** 次の indoor() で必ず取り直す（ネットワーク復帰時） */
    fun invalidate() { cacheAt = 0L }

    fun load(context: Context): Config {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val places = runCatching {
            val arr = JSONArray(p.getString("places", "[]"))
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                HaPlace(o.optString("label"), o.optString("temp"), o.optString("hum"))
            }
        }.getOrDefault(emptyList())
        return Config(p.getString("url", "").orEmpty(), p.getString("token", "").orEmpty(), places)
    }

    fun save(context: Context, config: Config) {
        val arr = JSONArray()
        config.places.forEach { arr.put(JSONObject().put("label", it.label).put("temp", it.tempEntity).put("hum", it.humidityEntity)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("url", config.url.trim().trimEnd('/'))
            .putString("token", config.token.trim())
            .putString("places", arr.toString())
            .apply()
        cacheAt = 0L   // 設定が変わったらすぐ読み直す
    }

    /** 温度・湿度センサーの一覧（設定画面の選択肢）。失敗時は例外のメッセージを返す */
    suspend fun listSensors(url: String, token: String): Result<List<HaSensor>> = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray(get(url, token, "/api/states"))
            (0 until arr.length()).map { arr.getJSONObject(it) }
                .mapNotNull { o ->
                    val id = o.getString("entity_id")
                    if (!id.startsWith("sensor.")) return@mapNotNull null
                    val attr = o.optJSONObject("attributes") ?: JSONObject()
                    val dc = attr.optString("device_class")
                    if (dc != "temperature" && dc != "humidity") return@mapNotNull null
                    HaSensor(id, attr.optString("friendly_name", id), dc, o.optString("state"), attr.optString("unit_of_measurement"))
                }
                .sortedWith(compareBy({ it.deviceClass }, { it.name }))
        }
    }

    /** 時刻画面用: 設定した場所の温湿度（1分キャッシュ）。未設定なら空 */
    suspend fun indoor(context: Context): List<IndoorReading> = withContext(Dispatchers.IO) {
        val cfg = load(context)
        if (!cfg.enabled) return@withContext emptyList()
        val now = System.currentTimeMillis()
        if (now - cacheAt < REFRESH_MS) return@withContext cache
        val result = cfg.places.filter { it.tempEntity.isNotBlank() || it.humidityEntity.isNotBlank() }.map { place ->
            IndoorReading(
                place.label.ifBlank { "室内" },
                readNumber(cfg, place.tempEntity),
                readNumber(cfg, place.humidityEntity)
            )
        }
        Log.i(TAG, "indoor: $result")
        // 全部取れなかった時（Wi-Fi 切断中など）は前回の値を出し続け、次の呼び出しで取り直す
        if (result.all { it.temp == null && it.humidity == null } && cache.isNotEmpty()) return@withContext cache
        cache = result
        cacheAt = now
        result
    }

    private fun readNumber(cfg: Config, entity: String): Double? {
        if (entity.isBlank()) return null
        if (entity.startsWith(SwitchBotBle.PREFIX)) return SwitchBotBle.read(com.radikkoplayer.App.instance, entity)
        if (cfg.url.isBlank() || cfg.token.isBlank()) return null
        return runCatching {
            JSONObject(get(cfg.url, cfg.token, "/api/states/$entity")).optString("state").toDoubleOrNull()
        }.onFailure { Log.w(TAG, "read $entity failed: ${it.message}") }.getOrNull()
    }

    /** 鍵の状態（時計画面の表示用）。state は HA の lock の状態（locked / unlocked / jammed / unavailable など） */
    data class LockState(val entity: String, val name: String, val state: String)

    /** 時計画面・HAパネルに出す鍵（lock.*）。時計画面では状態の表示と「閉める」だけ */
    fun lockEntities(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("locks", "").orEmpty()
            .split(',').filter { it.isNotBlank() }

    fun setLockEntities(context: Context, entities: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("locks", entities.joinToString(",")).apply()
    }

    suspend fun locks(context: Context): List<LockState> = withContext(Dispatchers.IO) {
        val cfg = load(context)
        lockEntities(context).map { entity ->
            runCatching {
                val o = JSONObject(get(cfg.url, cfg.token, "/api/states/$entity"))
                LockState(entity, o.optJSONObject("attributes")?.optString("friendly_name").orEmpty().ifBlank { entity },
                    o.optString("state"))
            }.getOrElse {
                Log.w(TAG, "read $entity failed: ${it.message}")
                LockState(entity, entity, "unavailable")
            }
        }
    }

    /** 鍵を閉める。呼び出し側で IO スレッドにすること */
    fun lock(context: Context, entity: String): Boolean =
        callService(context, "lock", "lock", JSONObject().put("entity_id", entity))

    /**
     * このタブレットから鍵を開けてよいか（タブレットごとの設定。既定は不可）。
     * 家の中の壁に付けたタブレットだけで許可する（家の中からならサムターンも誰でも回せるので同じ扱い）
     */
    fun unlockAllowed(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("unlock_allowed", false)

    fun setUnlockAllowed(context: Context, allowed: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("unlock_allowed", allowed).apply()
    }

    /** 鍵を開ける（unlockAllowed の時だけ）。呼び出し側で IO スレッドにすること */
    fun unlock(context: Context, entity: String): Boolean =
        unlockAllowed(context) && callService(context, "lock", "unlock", JSONObject().put("entity_id", entity))

    /** HAパネルの1項目（状態の表示・ボタン用） */
    data class EntityState(val entity: String, val name: String, val state: String, val unit: String) {
        val domain get() = entity.substringBefore('.')
    }

    /** HAパネルに並べられる種類。sensor・binary_sensor は表示だけ、ほかは押すと動く */
    val PANEL_DOMAINS = listOf("sensor", "binary_sensor", "switch", "light", "fan", "input_boolean",
        "script", "scene", "button", "input_button")

    /** 「画面」の一覧に HAパネルを出すか。設定していなければ、HA の URL とトークンがある時だけ出す */
    fun panelShown(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.contains("panel_shown")) return p.getBoolean("panel_shown", false)
        return load(context).let { it.url.isNotBlank() && it.token.isNotBlank() }
    }

    fun setPanelShown(context: Context, shown: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("panel_shown", shown).apply()
    }

    /** HAパネルに出すエンティティ（選んだ順） */
    fun panelEntities(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("panel", "").orEmpty()
            .split(',').filter { it.isNotBlank() }

    fun setPanelEntities(context: Context, entities: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("panel", entities.joinToString(",")).apply()
    }

    /** 状態をまとめて読む（通信は1回）。entities を渡すとその順に並べ、HA に無いものは unavailable にする */
    suspend fun states(context: Context, entities: List<String>? = null): Result<List<EntityState>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfg = load(context)
                val arr = JSONArray(get(cfg.url, cfg.token, "/api/states"))
                val all = (0 until arr.length()).map { arr.getJSONObject(it) }.associate { o ->
                    val id = o.getString("entity_id")
                    val attr = o.optJSONObject("attributes")
                    id to EntityState(id, attr?.optString("friendly_name").orEmpty().ifBlank { id },
                        o.optString("state"), attr?.optString("unit_of_measurement").orEmpty())
                }
                entities?.map { all[it] ?: EntityState(it, it, "unavailable", "") } ?: all.values.sortedBy { it.name }
            }
        }

    /** HAパネルのボタンを押した時: script・scene は実行、button は押す、ほかは入/切。呼び出し側で IO スレッドにすること */
    fun press(context: Context, entity: String): Boolean {
        val domain = entity.substringBefore('.')
        val service = when (domain) {
            "script", "scene" -> "turn_on"
            "button", "input_button" -> "press"
            "switch", "light", "fan", "input_boolean" -> "toggle"
            else -> return false
        }
        return callService(context, domain, service, JSONObject().put("entity_id", entity))
    }

    /** スピーカー（Google Home など）の一覧: entity_id → 表示名 */
    suspend fun listMediaPlayers(context: Context): Result<List<Pair<String, String>>> = withContext(Dispatchers.IO) {
        runCatching {
            val cfg = load(context)
            val arr = JSONArray(get(cfg.url, cfg.token, "/api/states"))
            (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { it.getString("entity_id").startsWith("media_player.") }
                .map { it.getString("entity_id") to (it.optJSONObject("attributes")?.optString("friendly_name") ?: it.getString("entity_id")) }
        }
    }

    /** 指定した種類（"script." "sensor." など）のエンティティ一覧: entity_id → 表示名。sensor は単位で絞れる */
    suspend fun listEntities(context: Context, prefix: String, unit: String? = null): Result<List<Pair<String, String>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfg = load(context)
                val arr = JSONArray(get(cfg.url, cfg.token, "/api/states"))
                (0 until arr.length()).map { arr.getJSONObject(it) }
                    .filter { it.getString("entity_id").startsWith(prefix) }
                    .filter { unit == null || it.optJSONObject("attributes")?.optString("unit_of_measurement") == unit }
                    .map { it.getString("entity_id") to (it.optJSONObject("attributes")?.optString("friendly_name") ?: it.getString("entity_id")) }
                    .sortedBy { it.second }
            }
        }

    /** 照度センサーの一覧: entity_id → 表示名。単位や種類が付いていない機器もあるので、名前でも拾う */
    suspend fun listLuxSensors(context: Context): Result<List<Pair<String, String>>> = withContext(Dispatchers.IO) {
        runCatching {
            val cfg = load(context)
            val arr = JSONArray(get(cfg.url, cfg.token, "/api/states"))
            (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { it.getString("entity_id").startsWith("sensor.") && it.optString("state").toDoubleOrNull() != null }
                .filter {
                    val attr = it.optJSONObject("attributes")
                    attr?.optString("device_class") == "illuminance" || attr?.optString("unit_of_measurement") == "lx" ||
                        Regex("(_light|_lux|illuminance)$").containsMatchIn(it.getString("entity_id"))
                }
                .map { it.getString("entity_id") to (it.optJSONObject("attributes")?.optString("friendly_name")?.ifBlank { null } ?: it.getString("entity_id")) }
                .sortedBy { it.second }
        }
    }

    /** センサーの数値を読む（読めなければ null）。呼び出し側で IO スレッドにすること */
    fun readState(context: Context, entity: String): Double? = readNumber(load(context), entity)

    /** 状態の属性を1つ読む（例: media_player の volume_level） */
    fun attribute(context: Context, entity: String, name: String): Any? = runCatching {
        val cfg = load(context)
        JSONObject(get(cfg.url, cfg.token, "/api/states/$entity")).optJSONObject("attributes")?.opt(name)
    }.getOrNull()

    /** サービス呼び出し（例: media_player.play_media）。呼び出し側で IO スレッドにすること */
    fun callService(context: Context, domain: String, service: String, data: JSONObject): Boolean {
        val cfg = load(context)
        if (cfg.url.isBlank() || cfg.token.isBlank()) return false
        val c = URL(cfg.url.trim().trimEnd('/') + "/api/services/$domain/$service").openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 5_000
            c.readTimeout = 10_000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer ${cfg.token.trim()}")
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(data.toString().toByteArray()) }
            val ok = c.responseCode in 200..299
            if (!ok) Log.w(TAG, "$domain.$service -> HTTP ${c.responseCode}")
            ok
        } catch (e: Exception) {
            Log.w(TAG, "$domain.$service failed: ${e.message}")
            false
        } finally {
            c.disconnect()
        }
    }

    private fun get(url: String, token: String, path: String): String {
        val c = URL(url.trim().trimEnd('/') + path).openConnection() as HttpURLConnection
        c.connectTimeout = 5_000
        c.readTimeout = 8_000
        c.setRequestProperty("Authorization", "Bearer ${token.trim()}")
        c.setRequestProperty("Content-Type", "application/json")
        try {
            val code = c.responseCode
            if (code == 401) throw IllegalStateException("トークンが正しくありません (401)")
            if (code != 200) throw IllegalStateException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
