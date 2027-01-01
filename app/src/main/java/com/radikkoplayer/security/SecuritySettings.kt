package com.radikkoplayer.security

import android.content.Context

/** 防犯（暗い時の異常音検知）の設定 */
data class SecuritySettings(
    val enabled: Boolean = false,
    val darkLux: Float = 5f,             // これ以下が続いたら見張る
    val sensitivityDb: Float = 30f,      // 背景よりこれだけ大きい音で反応（小さいほど敏感）
    val recordSeconds: Int = 60,
    val btAddress: String = "",          // 警報を鳴らす BT スピーカー
    val haPlayers: List<String> = emptyList(),   // 警報を鳴らす HA の media_player（Google Home など）
    val startVolume: Float = 0.2f,
    val escalate: Boolean = true,
    val alarmEnabled: Boolean = true,    // false なら録画と通知だけ（誤報の様子見用）
    val darkScreen: Boolean = true,      // 見張り中は暗い時計だけにする（ただの時計に見せ、明るく光って目立たないように）
    val nightBrightness: Float = 0.03f,  // そのときの画面の明るさ（0〜1）
    val nightClock: Boolean = false,     // 見張り（防犯）を使わなくても、部屋が暗い間は暗い時計だけにする
    val luxEntity: String = "",          // 明るさを測る HA のセンサー（空ならこのタブレットの照度センサー）
    val disarmPin: String = ""           // 警報を止める暗証番号（空なら黒い画面の長押しだけで止まる）
) {
    companion object {
        private const val PREFS = "security"

        fun load(context: Context): SecuritySettings {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return SecuritySettings(
                p.getBoolean("enabled", false),
                p.getFloat("dark_lux", 5f),
                p.getFloat("sensitivity_db", 30f),
                p.getInt("record_seconds", 60),
                p.getString("bt_address", "").orEmpty(),
                p.getString("ha_players", "").orEmpty().split(',').filter { it.isNotBlank() },
                p.getFloat("start_volume", 0.2f),
                p.getBoolean("escalate", true),
                p.getBoolean("alarm_enabled", true),
                p.getBoolean("dark_screen", true),
                p.getFloat("night_brightness", 0.03f),
                p.getBoolean("night_clock", false),
                p.getString("lux_entity", "").orEmpty(),
                p.getString("disarm_pin", "").orEmpty()
            )
        }

        fun save(context: Context, s: SecuritySettings) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("enabled", s.enabled)
                .putFloat("dark_lux", s.darkLux)
                .putFloat("sensitivity_db", s.sensitivityDb)
                .putInt("record_seconds", s.recordSeconds)
                .putString("bt_address", s.btAddress)
                .putString("ha_players", s.haPlayers.joinToString(","))
                .putFloat("start_volume", s.startVolume)
                .putBoolean("escalate", s.escalate)
                .putBoolean("alarm_enabled", s.alarmEnabled)
                .putBoolean("dark_screen", s.darkScreen)
                .putFloat("night_brightness", s.nightBrightness)
                .putBoolean("night_clock", s.nightClock)
                .putString("lux_entity", s.luxEntity)
                .putString("disarm_pin", s.disarmPin)
                .apply()
        }
    }
}
