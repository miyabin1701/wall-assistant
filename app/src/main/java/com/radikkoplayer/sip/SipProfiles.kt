package com.radikkoplayer.sip

import android.content.Context
import android.util.Log
import android.util.Xml
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * 接続先の切り替え（デバッグ版だけ）: 自宅は FreePBX、配布先を想定した試験はひかり電話ルーター直結、
 * と行き来するたびに番号・認証ID・パスワードを打ち直さなくて済むように、保存済みの接続設定を丸ごと名前を付けて控えておく。
 * パスワードは暗号化したまま写す（同じ端末の鍵で読めるので、そのまま戻せる）
 */
object SipProfiles {
    private const val TAG = "SipProfiles"
    private const val FILE = "sip_connection"
    private const val STORE = "sip_profiles"
    /** 控える項目（接続に関わるものだけ。保留音の曲や Engage などは接続先によらないので写さない） */
    private val KEYS = (0 until MAX_SIP_LINES).flatMap { i ->
        val k = lineSuffix(i)
        listOf("enabled$k", "user$k", "server$k", "port$k", "password${k}_encrypted", "password${k}_iv",
            "label$k", "auth_user$k", "external$k", "hold_mode$i")
    } + listOf("proxy", "stun", "tcp", "random_port", "srtp")

    fun names(context: Context): List<String> =
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all.keys.sorted()

    /** 今の保存済み設定を name で控える（同じ名前があれば上書き） */
    fun saveCurrent(context: Context, name: String) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).all
        val json = JSONObject()
        KEYS.forEach { k -> prefs[k]?.let { json.put(k, it) } }
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().putString(name, json.toString()).apply()
        Log.i(TAG, "saved profile $name")
    }

    fun delete(context: Context, name: String) =
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().remove(name).apply()

    /** 控えた設定に切り替えて登録し直す */
    fun switchTo(context: Context, name: String): Boolean {
        val raw = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(name, null) ?: return false
        val json = JSONObject(raw)
        val edit = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        KEYS.forEach { k ->
            when (val v = json.opt(k)) {
                null -> edit.remove(k)
                is Boolean -> edit.putBoolean(k, v)
                is Int -> edit.putInt(k, v)
                is Long -> edit.putInt(k, v.toInt())
                else -> edit.putString(k, v.toString())
            }
        }
        edit.commit()
        HoldMusic.applyAll(context)
        MicGain.apply(context)
        SipManager.registerStored(context)
        Log.i(TAG, "switched to $name")
        return true
    }

    /**
     * HGW 試験の前に退避した FreePBX の設定（files/sip_connection_freepbx_backup.xml、SharedPreferences の XML そのもの）を
     * 「FreePBX」として取り込む。まだ無い時だけ
     */
    fun importFreepbxBackup(context: Context) {
        val file = File(context.filesDir, "sip_connection_freepbx_backup.xml")
        val store = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        if (!file.exists() || store.contains("FreePBX")) return
        val json = JSONObject()
        runCatching {
            file.inputStream().use { input ->
                val p = Xml.newPullParser()
                p.setInput(input, "UTF-8")
                while (p.next() != XmlPullParser.END_DOCUMENT) {
                    if (p.eventType != XmlPullParser.START_TAG) continue
                    val key = p.getAttributeValue(null, "name") ?: continue
                    if (key !in KEYS) continue
                    when (p.name) {
                        "string" -> json.put(key, p.nextText())
                        "boolean" -> json.put(key, p.getAttributeValue(null, "value").toBoolean())
                        "int" -> json.put(key, p.getAttributeValue(null, "value").toInt())
                    }
                }
            }
        }.onFailure { Log.w(TAG, "import failed", it); return }
        store.edit().putString("FreePBX", json.toString()).apply()
        Log.i(TAG, "imported FreePBX backup (${json.length()} keys)")
    }
}
