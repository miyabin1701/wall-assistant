package com.radikkoplayer.sip

import android.content.Context
import kotlin.math.pow

/**
 * 送話音量（マイクの音を相手に送る前に大きく／小さくする）。全回線共通。
 * Android には Bluetooth 通話のマイク感度の設定が無く、ヘッドセットの音量ボタンも受話音量しか変えないので、アプリ側で増幅する。
 * 通話では PJSIP の会議ブリッジでマイク(スロット0)の倍率を変え、ヘッドセットの通話テストの録音にも同じ倍率をかける。
 */
object MicGain {
    private const val PREFS = "sip_connection"
    private const val KEY = "mic_gain_db"
    const val MIN_DB = -6
    const val MAX_DB = 15

    @Volatile var db: Int = 0
        private set

    val factor: Float get() = 10.0.pow(db / 20.0).toFloat()

    fun load(context: Context): Int {
        db = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0).coerceIn(MIN_DB, MAX_DB)
        return db
    }

    fun set(context: Context, value: Int) {
        db = value.coerceIn(MIN_DB, MAX_DB)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, db).apply()
        runCatching { SipManager.nativeSetMicGain(factor) }
    }

    /** 起動時・接続先の切替時に通話側へ反映する */
    fun apply(context: Context) {
        load(context)
        runCatching { SipManager.nativeSetMicGain(factor) }
    }
}
