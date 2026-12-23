package com.radikkoplayer.sip

import android.content.Context
import com.radikkoplayer.CallDatabaseHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class IncomingInspection(
    val channel: Int,
    val rawCallerId: String,
    val number: String,
    val risk: Int,
    val headline: String,
    val details: List<String>,
    // 着信画面の下半分にブラウザで番号情報サイトを出す
    val showWeb: Boolean
)

object IncomingCallInspector {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _result = MutableStateFlow<IncomingInspection?>(null)
    val result = _result.asStateFlow()

    fun dismiss() { _result.value = null }

    fun inspect(context: Context, channel: Int, rawCallerId: String) {
        val number = normalizeCallerId(rawCallerId)
        // 発着信履歴は SIP の相手欄の番号そのもので記録しているので、判定もその形で渡す
        val historyKey = CallHistoryStore.numberOf(rawCallerId)
        val db = CallDatabaseHelper(context.applicationContext)
        val history = number.takeIf { it.isNotBlank() }?.let { runCatching { db.findByNumber(it) }.getOrNull() }
        val (formatRisk, formatMessage) = inspectFormat(context, number, rawCallerId, SipManager.isExternalChannel(channel))
        val historyDetails = if (history == null) {
            listOf("着信履歴: 初回")
        } else {
            listOf(
                "着信履歴: ${history.count}回",
                "前回情報: ${history.comment.ifBlank { "登録情報なし" }}"
            )
        }
        // ホワイト／ブラックリスト（着信管理で登録）を最優先
        when (CallHistoryStore.kindOf(number)) {
            "white" -> {
                _result.value = IncomingInspection(channel, rawCallerId, number, 0,
                    "ホワイトリスト登録済み", historyDetails, showWeb = false)
                CallHistoryStore.noteRisk(historyKey, 0, "ホワイトリスト")
                return
            }
            "black" -> {
                _result.value = IncomingInspection(channel, rawCallerId, number, 3,
                    "ブラックリスト登録番号", historyDetails + "着信管理で迷惑番号に登録されています", showWeb = false)
                CallHistoryStore.noteRisk(historyKey, 3, "ブラックリスト")
                return
            }
        }
        val initialRisk = maxOf(formatRisk, history?.riskLevel ?: 0)
        // 内線は判定しない（履歴にも付けない）
        if (number.isNotBlank() && !isExtension(number))
            CallHistoryStore.noteRisk(historyKey, initialRisk, if (initialRisk > 0) formatShortNote(formatMessage, history?.comment) else "")
        // 番号情報サイトの表示は既定OFF（番号を外部サイトへ送るため）。
        // サイト（Cloudflare）がアプリからの直接の読み取りを断るので、着信画面のブラウザ（WebView）で見せ、
        // 表示し終えた中身から迷惑判定を読む（WebJudge → applyWebResult）
        val showWeb = autoWebLookup(context) && number.isNotBlank() && !isExtension(number)
        _result.value = IncomingInspection(
            channel, rawCallerId, number, initialRisk,
            riskHeadline(initialRisk), historyDetails + formatMessage,
            showWeb = showWeb
        )

        if (number.isBlank() || isExtension(number)) return
        // 履歴保存に失敗しても着信処理（アプリ）を落とさない
        scope.launch {
            runCatching {
                if (history == null) db.insertNew(number, formatMessage, initialRisk)
                else db.incrementCallCount(number)
            }.onFailure { android.util.Log.e("IncomingCallInspector", "call history save failed", it) }
        }
    }

    /** 着信画面のブラウザで開く番号情報のページ */
    fun webPageUrl(number: String) =
        "https://www.jpnumber.com/searchnumber.do?number=" + java.net.URLEncoder.encode(number, "UTF-8")

    internal fun normalizeCallerId(raw: String): String {
        // tel:+81312345678 の形（ドメイン無しの番号だけ）で来る事業者もある
        val sipUser = Regex("(?:sips?|tel):([^@;>]+)", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)
        val candidate = sipUser ?: raw
        val compact = candidate.trim().replace(Regex("[\\s()\u2010-\u2015-]"), "")
        return when {
            compact.startsWith("+81") -> "0" + compact.drop(3)
            compact.matches(Regex("[+]?[0-9]{3,15}")) -> compact
            else -> ""
        }
    }

    // 内線（FreePBX・ひかり電話ルーターとも外線番号より短い）は Web 検索・迷惑判定の対象外
    fun isExtension(number: String) = !number.startsWith("+") && number.length < 10

    private const val PREFS = "call_manager"
    fun autoWebLookup(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("auto_web_lookup", false)
    fun setAutoWebLookup(context: Context, value: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("auto_web_lookup", value).apply()

    /** 「ネットで調べる」: 番号をブラウザで検索する（アプリ自身はサイトを読みに行かない） */
    fun openWebSearch(context: Context, number: String) {
        val query = java.net.URLEncoder.encode("$number 電話番号", "UTF-8")
        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://www.google.com/search?q=$query")
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun dismissChannel(channel: Int) {
        if (_result.value?.channel == channel) _result.value = null
    }

    private fun inspectFormat(context: Context, number: String, raw: String, external: Boolean): Pair<Int, String> =
        when (CallFilter.classify(context, number, raw, external)) {
        CallFilter.Kind.EXTENSION ->
            0 to "内線からの着信です"
        CallFilter.Kind.ANONYMOUS ->
            2 to "番号が通知されていません（非通知・公衆電話、またはナンバー・ディスプレイ未契約の可能性）"
        CallFilter.Kind.INTERNATIONAL ->
            2 to "海外番号です。心当たりがなければ応答に注意してください"
        CallFilter.Kind.INVALID ->
            3 to "日本の電話番号としてあり得ない形です。偽装の疑いがあります"
        CallFilter.Kind.SIP_ADDRESS ->
            0 to "登録したドメインからの名前（SIPアドレス）での着信です（真正性を保証するものではありません）"
        CallFilter.Kind.UNKNOWN_DOMAIN ->
            2 to "登録していないドメイン（${CallFilter.userAndHost(raw).second}）からの名前での着信です。知っている相手ならSIP設定でドメインを登録してください"
        CallFilter.Kind.NORMAL -> when {
            number.startsWith("0570") || number.startsWith("0180") || number.startsWith("0990") ->
                1 to "有料サービス系の番号です"
            else -> 0 to "番号形式に明確な異常はありません（真正性を保証するものではありません）"
        }
    }

    /** 履歴に付ける短い説明（前回の Web 検索結果があればそれ、無ければ番号形式の判定の頭の部分） */
    private fun formatShortNote(formatMessage: String, previousComment: String?): String =
        previousComment?.takeIf { it.isNotBlank() && !it.startsWith("番号形式") }
            ?: formatMessage.substringBefore("。").substringBefore("（").take(20)

    // ---- 着信画面に映した JPNumber のページからの迷惑判定 ----
    // アプリから直接読みに行くと Cloudflare の確認画面で断られる（12-03 まで「Web検索失敗」になっていた）。
    // 着信画面の WebView はブラウザとして確認を通れるので、表示し終えたページの中身を読んで判定する

    /** details は着信画面の説明の先頭（最初から見える位置）、tail は説明の最後に出す */
    internal data class WebResult(val risk: Int, val summary: String, val details: List<String>, val tail: List<String> = emptyList())

    internal data class SearchPage(val business: String, val commentCount: Int, val infoPath: String?)

    private val dangerWords = listOf("詐欺", "迷惑", "悪質", "闇金", "架空請求", "不審", "自動音声", "投資営業", "なりすまし", "フィッシング")
    private val cautionWords = listOf("勧誘", "営業電話", "アンケート", "光回線", "セールス", "しつこい")

    private fun plainText(html: String) = html
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&")
        .replace(Regex("\\s+"), " ").trim()

    /**
     * 検索結果ページから、この番号そのものの結果枠だけを読む（無ければ JPNumber に未登録で null）。
     * ページには「人気検索キーワード（迷惑電話番号）」や近隣番号の一覧も載っているので、ページ全体は見ない
     */
    internal fun parseSearchPage(html: String, number: String): SearchPage? {
        // スマホ版は frame-m-…、PC 版は frame-728-…。近隣番号の一覧はこの後ろに続く
        val main = Regex("""<div class="frame-(?:728|m)-orange-l">([\s\S]*?)(?:<div[^>]*sponsor-link|近隣電話番号)""")
            .find(html)?.groupValues?.get(1)
            ?.takeIf { it.contains(number) } ?: return null
        val business = Regex("""事業者名[：:]\s*<strong>([\s\S]*?)</strong>""").find(main)
            ?.groupValues?.get(1)?.let(::plainText).orEmpty()
        val commentCount = Regex("""口コミ数:\s*<span[^>]*>\s*(\d+)""").find(main)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        // 詳細ページは固定電話が numberinfo_…、IP電話・携帯などは ipphone/numberinfo_… のようにフォルダー付き
        val infoPath = Regex("""href="/?((?:[a-z]+/)?numberinfo_[0-9_]+\.html)""").find(main)?.groupValues?.get(1)
        return SearchPage(business, commentCount, infoPath)
    }

    /** 詳細ページ（の口コミ掲示板から後ろ）から口コミ本文を取り出す（1ページ目＝新しい順の数件） */
    internal fun parseComments(html: String): List<String> {
        val board = html.substringAfter("口コミ掲示板", html).substringBefore(">口コミを書く</span>")
        // 本文は PC 版が <dt>、スマホ版が <p>
        return Regex("""class="content autonewline">\s*<(dt|p)>([\s\S]*?)</\1>""").findAll(board)
            .map { plainText(it.groupValues[2]) }.filter { it.isNotBlank() }.toList()
    }

    /** 事業者名と口コミから判定する。comments が空なら検索結果ページだけでの判定 */
    internal fun judgeWeb(page: SearchPage?, comments: List<String>): WebResult {
        if (page == null) return WebResult(0, "", listOf("JPNumber: 登録なし"))
        val business = page.business
        val nameDanger = dangerWords.filter(business::contains)
        val nameCaution = cautionWords.filter(business::contains)
        val dangerComments = comments.filter { c -> dangerWords.any(c::contains) }
        val cautionComments = comments.filter { c -> c !in dangerComments && cautionWords.any(c::contains) }
        val words = (nameDanger + dangerWords.filter { w -> dangerComments.any { it.contains(w) } }).distinct()
        // 件数でなく割合で見る（NHK など大きな窓口は「○○を名乗る詐欺に注意」等の書き込みが少し混ざるため）
        // 例: NHK ふれあいセンター 42件中4件(10%) → 確認推奨、コインチェック詐欺 55件中18件(33%) → 危険
        val total = comments.size.coerceAtLeast(1)
        val dangerRate = dangerComments.size.toFloat() / total
        val cautionRate = cautionComments.size.toFloat() / total
        val risk = when {
            nameDanger.isNotEmpty() -> 3
            dangerComments.size >= 2 && dangerRate >= 0.3f -> 3
            (dangerComments.isNotEmpty() && dangerRate >= 0.15f) || nameCaution.isNotEmpty() ||
                (cautionComments.size >= 2 && cautionRate >= 0.3f) -> 2
            page.commentCount > 0 -> 1
            else -> 0
        }
        // 着信画面の上の欄は高さに限りがあるので、事業者名と判定の理由は短く1〜2行にまとめて先頭に出す
        val comment = when {
            page.commentCount == 0 -> "口コミなし"
            comments.isEmpty() -> "口コミ${page.commentCount}件"
            else -> "口コミ${page.commentCount}件（新しい${comments.size}件中 危険${dangerComments.size}・勧誘${cautionComments.size}）"
        }
        val details = buildList {
            add("JPNumber: ${business.ifBlank { "事業者名なし" }} ／ $comment")
            if (words.isNotEmpty()) add("出てきた言葉: ${words.joinToString(" / ")}")
        }
        // 口コミ例は長いので、着信履歴などの説明の後ろに置く
        val tail = (dangerComments.firstOrNull() ?: cautionComments.firstOrNull() ?: comments.firstOrNull())
            ?.let { listOf("口コミ例:「${it.take(60)}${if (it.length > 60) "…" else ""}」") } ?: emptyList()
        val summary = business.ifBlank { words.joinToString(" / ") }
            .ifBlank { if (page.commentCount > 0) "口コミ${page.commentCount}件" else "" }
        return WebResult(risk, summary, details, tail)
    }

    /** Web の判定を着信画面・発着信履歴・calls.db に反映する（item は着信画面を出した時の内容） */
    internal fun applyWebResult(context: Context, item: IncomingInspection, web: WebResult) {
        val finalRisk = maxOf(item.risk, web.risk)
        // 新しく分かったことが無ければ、番号形式の判定で付けた説明を消さないよう履歴は触らない
        if (web.summary.isNotBlank() || finalRisk > item.risk)
            CallHistoryStore.noteRisk(CallHistoryStore.numberOf(item.rawCallerId), finalRisk, web.summary)
        if (web.summary.isNotBlank()) scope.launch {
            runCatching { CallDatabaseHelper(context.applicationContext).updateCommentAndRisk(item.number, web.summary, finalRisk) }
                .onFailure { android.util.Log.e("IncomingCallInspector", "web result save failed", it) }
        }
        _result.value = _result.value?.takeIf { it.channel == item.channel && it.number == item.number }?.copy(
            risk = finalRisk,
            headline = riskHeadline(finalRisk),
            // Web の判定（事業者名・理由）はスクロールしなくても見えるよう、着信履歴・番号形式の説明より前に置く
            details = web.details + item.details + web.tail
        )
        android.util.Log.i("IncomingCallInspector", "web judge ${item.number}: risk=$finalRisk ${web.summary}")
    }

    private fun riskHeadline(risk: Int) = when (risk) {
        3 -> "危険・偽装の疑い"
        2 -> "要注意"
        1 -> "確認推奨"
        else -> "情報確認中"
    }
}

@Composable
fun IncomingCallOverlay() {
    val inspection by IncomingCallInspector.result.collectAsState()
    val item = inspection ?: return
    val historyNumber = CallHistoryStore.numberOf(item.rawCallerId)
    val safe = androidx.compose.runtime.remember(item.channel, item.number) {
        RingSounds.isSafe(item.number.ifBlank { historyNumber })
    }
    val accent = when {
        item.risk == 3 -> Color(0xFFFF4444)
        item.risk == 2 -> Color(0xFFFF9966)
        item.risk == 1 || !safe -> Color(0xFFFFCC66)
        else -> Color(0xFF66DD99)
    }
    // 壁掛けで離れた所から読めるように、番号は画面の幅いっぱいの大きさで出す
    val shownNumber = item.number.ifBlank { "番号非通知" }
    // ホワイトリストのコメント（家族の名前など）があれば判定の代わりに出す
    val whiteComment = CallHistoryStore.commentOf(item.number).takeIf { CallHistoryStore.kindOf(item.number) == "white" }.orEmpty()
    val shownHeadline = when {
        whiteComment.isNotBlank() -> whiteComment
        item.headline == "情報確認中" -> if (safe) "通話履歴あり" else "新しい番号"
        else -> item.headline
    }
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.94f)),
        contentAlignment = Alignment.Center
    ) {
        // 文字を大きくすると画面に収まらないので、番号・判定・Web の結果だけをスクロールさせ、
        // 着信音量と応答・拒否のボタンは下に固定する
        Column(
            modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.96f)
                .background(Color(0xFF101018), RoundedCornerShape(28.dp))
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(150.dp).height(38.dp).background(accent, RoundedCornerShape(20.dp)))
                Spacer(Modifier.width(12.dp))
                Text("INCOMING / CH${item.channel + 1}", color = accent, fontSize = 25.sp)
                // 発信番号を2つ登録している時は、どちらの番号宛てかを出す
                val accounts by SipManager.accounts.collectAsState()
                val channels by SipManager.channels.collectAsState()
                if (accounts.size > 1) {
                    val to = SipManager.accountLabel(channels.firstOrNull { it.channel == item.channel }?.account ?: 0)
                    Spacer(Modifier.width(16.dp))
                    Text("宛先 $to", color = Color.White, fontSize = 25.sp)
                }
            }
            // 番号情報サイトを出す時は、番号・判定・ボタンを上に詰めて、下をできるだけ広くブラウザにする
            val withWeb = item.showWeb
            Column(
                modifier = (if (withWeb) Modifier.heightIn(max = 200.dp) else Modifier.weight(1f)).fillMaxWidth()
                    .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (withWeb) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { FitWidthText(shownNumber, Color.White, maxSize = 96.sp) }
                        Spacer(Modifier.width(16.dp))
                        Text(shownHeadline, color = accent, fontSize = 48.sp, lineHeight = 54.sp)
                    }
                    item.details.distinct().forEach { Text(it, color = Color(0xFFD8D8E8), fontSize = 20.sp, lineHeight = 24.sp) }
                } else {
                    FitWidthText(shownNumber, Color.White, maxSize = 170.sp)
                    Text(shownHeadline, color = accent, fontSize = 84.sp, lineHeight = 92.sp)
                    item.details.distinct().forEach { Text(it, color = Color(0xFFD8D8E8), fontSize = 38.sp, lineHeight = 46.sp) }
                }
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            RingVolumeSlider(accent)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        SipManager.answerChannel(item.channel)
                        IncomingCallInspector.dismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF55AA77))
                ) { Text("応答") }
                Button(
                    onClick = {
                        SipManager.rejectChannel(item.channel)
                        IncomingCallInspector.dismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFBB4455))
                ) { Text("拒否") }
                if (item.number.isNotBlank() && !IncomingCallInspector.isExtension(item.number)) {
                    Button(
                        onClick = { IncomingCallInspector.openWebSearch(context, item.number) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5577BB))
                    ) { Text("ネットで調べる") }
                    Button(
                        onClick = {
                            CallHistoryStore.setKind(item.number, "black")
                            SipManager.rejectChannel(item.channel)
                            IncomingCallInspector.dismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF444444))
                    ) { Text("迷惑登録して拒否") }
                }
                Button(
                    onClick = { IncomingCallInspector.dismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8877AA))
                ) { Text("表示を閉じる") }
            }
            if (withWeb) NumberInfoPage(item, Modifier.weight(1f).fillMaxWidth())
            Text(if (withWeb) "判定は番号形式・着信履歴・登録リストによる参考です。下の欄は JPNumber のページをそのまま表示しています。発信者の真正性は保証できません。"
                else "番号形式・着信履歴・登録リストによる参考判定です。発信者の真正性は保証できません。",
                color = Color.Gray, fontSize = 13.sp)
        }
    }
}

/**
 * 着信画面の下の欄に番号情報サイトのページを出す。
 * 読み込み終わったら、表示している中身から迷惑判定を読む（WebJudge）
 */
@Composable
private fun NumberInfoPage(item: IncomingInspection, modifier: Modifier) {
    val url = IncomingCallInspector.webPageUrl(item.number)
    androidx.compose.runtime.key(item.channel, url) {
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = modifier.background(Color.White, RoundedCornerShape(12.dp)),
            factory = { ctx ->
                android.webkit.WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // 壁掛けで少し離れても読めるように文字を大きめにする
                    settings.textZoom = 120
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    val judge = WebJudge(ctx.applicationContext, item)
                    tag = judge
                    // リンクも外のブラウザへ飛ばさず、この欄の中で開く
                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun onPageFinished(view: android.webkit.WebView, url: String?) {
                            judge.onPageFinished(view, url)
                        }
                    }
                    loadUrl(url)
                }
            },
            onRelease = { (it.tag as? WebJudge)?.release(); it.stopLoading(); it.destroy() }
        )
    }
}

/**
 * 着信画面の WebView に表示した JPNumber のページから迷惑判定を読む。
 * 検索結果ページで事業者名・口コミ数を読み、口コミがあれば詳細ページを同じページの中から fetch して本文を読む
 * （同じ WebView の中なので Cloudflare の確認を通った状態のまま読める）。
 * 着信画面が先に閉じた（応答・切断）時は、そこまでに分かった分だけになる
 */
private class WebJudge(private val context: android.content.Context, private val item: IncomingInspection) {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var started = false
    private var released = false

    fun release() {
        released = true
        handler.removeCallbacksAndMessages(null)
    }

    fun onPageFinished(view: android.webkit.WebView, url: String?) {
        // 欄の中でリンクを押して移った先は見ない
        if (started || released || url == null || !url.contains("searchnumber.do")) return
        view.evaluateJavascript("document.title + '\\n' + document.documentElement.outerHTML") { json ->
            val html = decodeJs(json)
            // Cloudflare の確認画面。通ると本来のページで onPageFinished がもう一度来る
            if (released || started || html.isBlank() || html.startsWith("Just a moment")) return@evaluateJavascript
            started = true
            val page = IncomingCallInspector.parseSearchPage(html, item.number)
            // まず検索結果ページだけで判定を出し、口コミを読めたら出し直す
            IncomingCallInspector.applyWebResult(context, item, IncomingCallInspector.judgeWeb(page, emptyList()))
            val path = page?.infoPath ?: return@evaluateJavascript
            if (page.commentCount == 0) return@evaluateJavascript
            view.evaluateJavascript(
                "window.__waDetail=null;fetch('/$path').then(function(r){return r.text()})" +
                    ".then(function(t){var i=t.indexOf('口コミ掲示板');window.__waDetail=i<0?'NONE':t.slice(i,i+80000)})" +
                    ".catch(function(e){window.__waDetail='ERR'});0", null)
            poll(view, page, 0)
        }
    }

    // fetch の結果は evaluateJavascript で直接受け取れないので、0.5秒ごとに見に行く（最大10秒）
    private fun poll(view: android.webkit.WebView, page: IncomingCallInspector.SearchPage, count: Int) {
        handler.postDelayed({
            if (released) return@postDelayed
            view.evaluateJavascript("window.__waDetail") { json ->
                if (released) return@evaluateJavascript
                val text = decodeJs(json)
                when {
                    text.isEmpty() && count < 20 -> poll(view, page, count + 1)
                    text.isEmpty() || text == "ERR" || text == "NONE" ->
                        android.util.Log.w("IncomingCallInspector", "web judge: comments not read ($text)")
                    else -> IncomingCallInspector.applyWebResult(context, item,
                        IncomingCallInspector.judgeWeb(page, IncomingCallInspector.parseComments(text)))
                }
            }
        }, 500)
    }

    /** evaluateJavascript の戻り（JSON）を文字列へ。null や文字列以外は空 */
    private fun decodeJs(json: String?): String =
        runCatching { org.json.JSONTokener(json ?: "null").nextValue() as? String }.getOrNull().orEmpty()
}

/** 1行で幅いっぱいに収まる最大の文字サイズで出す（maxSize より大きくはしない） */
@Composable
private fun FitWidthText(text: String, color: Color, maxSize: androidx.compose.ui.unit.TextUnit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val width = constraints.maxWidth
        val size = androidx.compose.runtime.remember(text, width) {
            val ref = 100f
            val measured = measurer.measure(text, androidx.compose.ui.text.TextStyle(fontSize = ref.sp),
                softWrap = false, maxLines = 1).size.width.coerceAtLeast(1)
            minOf(ref * width / measured * 0.97f, maxSize.value).sp
        }
        Text(text, color = color, fontSize = size, lineHeight = size * 1.05f, maxLines = 1, softWrap = false)
    }
}


/** 着信画面の着信音量スライダー（タブレットの着信音量を直接変える。鳴っている最中もすぐ反映） */
@Composable
internal fun RingVolumeSlider(accent: Color) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val audio = androidx.compose.runtime.remember {
        context.getSystemService(android.media.AudioManager::class.java)
    }
    val stream = android.media.AudioManager.STREAM_RING
    val max = audio.getStreamMaxVolume(stream)
    var level by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(audio.getStreamVolume(stream)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("着信音量", color = Color(0xFFFFCC99), fontSize = 17.sp, modifier = Modifier.width(90.dp))
        androidx.compose.material3.Slider(
            value = level.toFloat(),
            onValueChange = { v ->
                level = v.toInt()
                // おやすみモード中などで変更が許可されない端末もあるので失敗しても落とさない
                runCatching { audio.setStreamVolume(stream, level, 0) }
            },
            valueRange = 0f..max.toFloat(),
            steps = (max - 1).coerceAtLeast(0),
            colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
            modifier = Modifier.weight(1f)
        )
        Text("$level/$max", color = Color.Gray, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp))
    }
}
