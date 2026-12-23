package com.radikkoplayer.sip

import android.content.Context
import android.util.Log
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * 外部の IP 電話サービスを、日本の外から設定して使えないようにする（詐欺などに使われにくくする歯止め）
 * ・家の LAN の中のサーバー（FreePBX・ひかり電話ルーターなど）は確かめない
 * ・外部のサーバーは、その回線（ユーザー＠サーバー）を初めて登録する時＝設定した時に一度だけ国を確かめて覚える
 *   日本なら以後は確かめない（設定後に海外へ持ち出すには手間がかかる、で十分とする）
 * ・日本以外なら登録せず、理由は出さずに普通の「接続失敗」と同じに見せる
 * ・確かめられなかった時（ネットが無いなど）も登録せず、後でもう一度確かめる
 * 国は Cloudflare の接続確認ページ（loc=JP など）で調べる。VPN では外せるので完全な防止ではない
 */
internal object GeoGate {
    private const val TAG = "GeoGate"
    private const val PREFS = "sip_geo"
    private const val TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"

    enum class Verdict { ALLOWED, BLOCKED, UNKNOWN }

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /** ネットワークを使うので IO スレッドから呼ぶ */
    fun check(user: String, domain: String): Verdict {
        val host = domain.substringBefore(':').trim().lowercase()
        if (isLan(host)) return Verdict.ALLOWED
        val key = "$user@$host"
        when (prefs?.getString(key, null)) {
            "JP" -> return Verdict.ALLOWED
            null -> {}
            else -> return Verdict.BLOCKED
        }
        val country = country() ?: return Verdict.UNKNOWN
        prefs?.edit()?.putString(key, country)?.apply()
        Log.i(TAG, "checked $key")   // 国はログにも残さない
        return if (country == "JP") Verdict.ALLOWED else Verdict.BLOCKED
    }

    // 名前で書いたサーバーも引いてみて、全部が家の中のアドレスなら LAN とみなす
    private fun isLan(host: String): Boolean {
        if (host.isBlank()) return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true
        return runCatching {
            InetAddress.getAllByName(host).all { it.isSiteLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress }
        }.getOrDefault(false)
    }

    private fun country(): String? = try {
        val c = URL(TRACE_URL).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 5_000
            c.readTimeout = 5_000
            c.inputStream.bufferedReader().use { r ->
                r.lineSequence().firstOrNull { it.startsWith("loc=") }?.substringAfter("loc=")?.trim()?.uppercase()
                    ?.takeIf { it.length == 2 }
            }
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        Log.w(TAG, "check failed: ${e.javaClass.simpleName}")
        null
    }
}
