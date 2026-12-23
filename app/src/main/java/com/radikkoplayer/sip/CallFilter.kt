package com.radikkoplayer.sip

import android.content.Context

/**
 * 番号の形で着信を振り分ける（着信管理の設定で自動拒否できる）
 * - あり得ない番号: 日本の番号として桁数・頭の数字が合わない（偽装番号の典型）
 * - 海外: +81 以外の国番号、または国際プレフィックス（010・00）付き
 * - 非通知: 番号なし・anonymous など
 * - SIPアドレス: 外部の IP 電話サービスの回線に、登録したドメイン（sip.linphone.org など）の相手から名前でかかってきたもの。
 *   ひかり電話の回線なら英字入りは偽装だが、別の SIP サービスの相手はふつう名前でかけてくるので拒否しない
 *   （SIP の名前は数字だけでもよいので、登録したドメインからなら数字だけでも名前とみなす）
 * - 未登録ドメイン: 外部の回線に、登録していないドメインから名前（英字入り）でかかってきたもの。あり得ない番号と一緒に拒否する
 *   電話網からの着信は事業者の交換機から「番号@ドメインか IP アドレス」で来るので、ふだんの番号として判定する
 *   （ひかり電話ルーターは 0XXXXXXXXX@192.168.0.1、FreePBX は 71001@192.168.0.10 の形）
 * 本物そっくりの形で偽装された番号は形では見分けられない（真正性の保証はできない）
 */
object CallFilter {
    enum class Kind(val label: String) {
        EXTENSION("内線"),
        ANONYMOUS("非通知"),
        INTERNATIONAL("海外"),
        INVALID("あり得ない番号"),
        SIP_ADDRESS("SIPアドレス"),
        UNKNOWN_DOMAIN("未登録ドメイン"),
        NORMAL("通常")
    }

    private const val PREFS = "call_manager"

    /**
     * 番号の種類。number は IncomingCallInspector で正規化済み（+81 → 0）のもの。
     * external は外部の IP 電話サービスの回線への着信か（登録したドメインから名前でかかってくるのを偽装扱いしない）
     */
    fun classify(context: Context, number: String, raw: String, external: Boolean = false): Kind =
        classify(number, raw, external) { host -> nameDomainMatches(context, host) }

    /** classify の本体（Context を使わないので単体テストから呼べる）。nameDomain は登録したドメインか */
    fun classify(number: String, raw: String, external: Boolean = false, nameDomain: (String) -> Boolean = { false }): Kind {
        if (raw.contains("anonymous", true) || raw.contains("unknown", true) ||
            raw.contains("unavailable", true)) return Kind.ANONYMOUS
        if (external) {
            val (user, host) = userAndHost(raw)
            if (user.isNotBlank() && host.isNotBlank() && nameDomain(host)) return Kind.SIP_ADDRESS
            if (number.isBlank() && user.isNotBlank() && !user.startsWith("\"")) return Kind.UNKNOWN_DOMAIN
        }
        if (number.isBlank()) {
            // 番号の形にならない文字列（英字入りなど）が来ていれば偽装扱い、何も無ければ非通知
            val user = CallHistoryStore.numberOf(raw).substringBefore('@').removePrefix("sip:")
            return if (user.isBlank() || user.startsWith("\"")) Kind.ANONYMOUS else Kind.INVALID
        }
        if (number.startsWith("+")) return if (number.startsWith("+81")) Kind.INVALID else Kind.INTERNATIONAL
        // 010・00XY（事業者の国際プレフィックス）付きは海外。000 始まりはどちらでもないのであり得ない番号
        if (number.startsWith("000")) return Kind.INVALID
        if (number.startsWith("010") || number.startsWith("00")) return Kind.INTERNATIONAL
        if (!number.all { it.isDigit() }) return Kind.INVALID
        if (!number.startsWith("0")) return if (number.length < 10) Kind.EXTENSION else Kind.INVALID
        return if (validJapanese(number)) Kind.NORMAL else Kind.INVALID
    }

    /** SIP の相手欄から名前とドメイン（ポート抜き・小文字）を取り出す */
    fun userAndHost(raw: String): Pair<String, String> {
        val m = Regex("sips?:([^@;>]+)@([^;>:]+)", RegexOption.IGNORE_CASE).find(raw) ?: return "" to ""
        return m.groupValues[1].trim() to m.groupValues[2].trim().lowercase()
    }

    // 名前で着信を受けるドメイン（ユーザーが登録する。1行に1つ。example.org なら sip.example.org なども含む）
    private const val KEY_NAME_DOMAINS = "sip_name_domains"
    private const val DEFAULT_NAME_DOMAINS = "sip.linphone.org\nsip.linhome.org"

    fun nameDomains(context: Context): String =
        prefs(context).getString(KEY_NAME_DOMAINS, DEFAULT_NAME_DOMAINS) ?: DEFAULT_NAME_DOMAINS

    fun setNameDomains(context: Context, text: String) = prefs(context).edit().putString(KEY_NAME_DOMAINS,
        text.lines().map { it.trim().lowercase().removePrefix("sip:").substringAfter('@').substringBefore(':') }
            .filter { it.isNotBlank() }.distinct().joinToString("\n")).apply()

    private fun nameDomainMatches(context: Context, host: String) =
        nameDomains(context).lines().map { it.trim() }.filter { it.isNotBlank() }
            .any { host == it || host.endsWith(".$it") }

    /** 0 始まりの日本の番号として桁数が合っているか */
    private fun validJapanese(n: String): Boolean = when {
        // 携帯・IP電話・M2M・FMC: 11桁
        n.length >= 3 && n.substring(0, 3) in setOf("070", "080", "090", "050", "020", "060") -> n.length == 11
        n.startsWith("0800") -> n.length == 11                      // フリーダイヤル（0800）
        n.startsWith("0120") || n.startsWith("0570") ||
            n.startsWith("0180") || n.startsWith("0990") -> n.length == 10
        n.length >= 2 && n[1] == '0' -> false                        // 上以外の 0X0 は割り当てなし
        else -> n.length == 10                                       // 固定電話 0AB-CDEFGHJ
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun rejectInvalid(context: Context) = prefs(context).getBoolean("reject_invalid", true)
    fun rejectInternational(context: Context) = prefs(context).getBoolean("reject_international", false)
    fun rejectAnonymous(context: Context) = prefs(context).getBoolean("reject_anonymous", false)

    fun setRejectInvalid(context: Context, v: Boolean) = prefs(context).edit().putBoolean("reject_invalid", v).apply()
    fun setRejectInternational(context: Context, v: Boolean) = prefs(context).edit().putBoolean("reject_international", v).apply()
    fun setRejectAnonymous(context: Context, v: Boolean) = prefs(context).edit().putBoolean("reject_anonymous", v).apply()

    /** 自動で拒否するなら理由を返す（ホワイトリストの番号は拒否しない） */
    fun rejectReason(context: Context, number: String, raw: String, external: Boolean = false): String? {
        if (number.isNotBlank() && CallHistoryStore.kindOf(number) == "white") return null
        return when (classify(context, number, raw, external)) {
            Kind.INVALID -> "あり得ない番号".takeIf { rejectInvalid(context) }
            Kind.UNKNOWN_DOMAIN -> "未登録ドメイン(${userAndHost(raw).second})".takeIf { rejectInvalid(context) }
            Kind.INTERNATIONAL -> "海外".takeIf { rejectInternational(context) }
            Kind.ANONYMOUS -> "非通知".takeIf { rejectAnonymous(context) }
            else -> null
        }
    }
}
