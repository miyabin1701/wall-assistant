package com.radikkoplayer.climate

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 1部屋分の自動エアコンの設定
 * - 1段階目: 越えた時に1回だけ点ける（自分で消したら、温度が戻るまで点けない）。「自動」スイッチで止められる
 * - 2段階目（危険温度）: その間は消されても一定時間ごとに点け直す。止めるには別スイッチ（24時間で元に戻る）
 */
data class RoomClimate(
    val name: String,
    val tempEntity: String = "",     // 温度センサー（HA の sensor）
    val lightEntity: String = "",    // 明るさセンサー（照明の確認用・今は表示のみ）
    val coolScript: String = "",     // 冷房を入れる HA スクリプト
    val heatScript: String = "",     // 暖房を入れる HA スクリプト
    val offScript: String = "",      // 止める HA スクリプト
    val coolEnabled: Boolean = true,
    val cool1: Float = 28f,
    val cool2: Float = 31f,
    val heatEnabled: Boolean = false,
    val heat1: Float = 16f,
    val heat2: Float = 12f,
    val auto1: Boolean = true,        // 1段階目の自動（OFF にしても 2段階目は動く）
    val dangerPausedUntil: Long = 0L  // この時刻まで 2段階目も止める（0 なら動く）
) {
    val configured get() = tempEntity.isNotBlank() && (coolScript.isNotBlank() || heatScript.isNotBlank())
    fun dangerActive(now: Long = System.currentTimeMillis()) = now >= dangerPausedUntil

    fun toJson(): JSONObject = JSONObject()
        .put("name", name).put("temp", tempEntity).put("light", lightEntity)
        .put("cool", coolScript).put("heat", heatScript).put("off", offScript)
        .put("coolOn", coolEnabled).put("cool1", cool1.toDouble()).put("cool2", cool2.toDouble())
        .put("heatOn", heatEnabled).put("heat1", heat1.toDouble()).put("heat2", heat2.toDouble())
        .put("auto1", auto1).put("dangerPausedUntil", dangerPausedUntil)

    companion object {
        fun fromJson(o: JSONObject, fallbackName: String) = RoomClimate(
            name = o.optString("name", fallbackName),
            tempEntity = o.optString("temp"), lightEntity = o.optString("light"),
            coolScript = o.optString("cool"), heatScript = o.optString("heat"), offScript = o.optString("off"),
            coolEnabled = o.optBoolean("coolOn", true),
            cool1 = o.optDouble("cool1", 28.0).toFloat(), cool2 = o.optDouble("cool2", 31.0).toFloat(),
            heatEnabled = o.optBoolean("heatOn", false),
            heat1 = o.optDouble("heat1", 16.0).toFloat(), heat2 = o.optDouble("heat2", 12.0).toFloat(),
            auto1 = o.optBoolean("auto1", true), dangerPausedUntil = o.optLong("dangerPausedUntil", 0L)
        )
    }
}

/** 自動エアコン全体の設定 */
data class AutoClimateSettings(
    val enabled: Boolean = false,            // 機能を使うか（既定は使わない）
    val backend: String = "homeassistant",   // 操作・温度の取り方
    val rooms: List<RoomClimate> = DEFAULT_ROOMS,
    val resendMinutes: Int = 30,             // 2段階目の点け直し間隔
    val checkMinutes: Int = 20,              // 点けてから効いたか確かめるまで
    val effectDegrees: Float = 0.5f,         // この温度以上近づいていれば効いている
    val hysteresis: Float = 1.0f             // 1段階目の温度からこれだけ戻ったら、次に越えた時また点ける
) {
    companion object {
        private const val PREFS = "auto_climate"
        const val DANGER_PAUSE_MS = 24 * 60 * 60 * 1000L

        // 1F は犬がいるので早め・暖房も、2F は PC の熱があるので冷房だけ
        val DEFAULT_ROOMS = listOf(
            RoomClimate(name = "1F", cool1 = 27f, cool2 = 30f, heatEnabled = true, heat1 = 15f, heat2 = 10f),
            RoomClimate(name = "2F", cool1 = 28f, cool2 = 31f, heatEnabled = false)
        )

        fun load(context: Context): AutoClimateSettings {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val rooms = runCatching {
                val arr = JSONArray(p.getString("rooms", null) ?: return@runCatching DEFAULT_ROOMS)
                (0 until arr.length()).map { RoomClimate.fromJson(arr.getJSONObject(it), DEFAULT_ROOMS.getOrNull(it)?.name ?: "部屋${it + 1}") }
            }.getOrDefault(DEFAULT_ROOMS)
            return AutoClimateSettings(
                enabled = p.getBoolean("enabled", false),
                backend = p.getString("backend", "homeassistant").orEmpty(),
                rooms = rooms,
                resendMinutes = p.getInt("resend_minutes", 30),
                checkMinutes = p.getInt("check_minutes", 20),
                effectDegrees = p.getFloat("effect_degrees", 0.5f),
                hysteresis = p.getFloat("hysteresis", 1.0f)
            )
        }

        fun save(context: Context, s: AutoClimateSettings) {
            val arr = JSONArray().apply { s.rooms.forEach { put(it.toJson()) } }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("enabled", s.enabled)
                .putString("backend", s.backend)
                .putString("rooms", arr.toString())
                .putInt("resend_minutes", s.resendMinutes)
                .putInt("check_minutes", s.checkMinutes)
                .putFloat("effect_degrees", s.effectDegrees)
                .putFloat("hysteresis", s.hysteresis)
                .apply()
        }
    }
}
