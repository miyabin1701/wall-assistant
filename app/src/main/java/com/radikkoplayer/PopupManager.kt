package com.radikkoplayer.sip

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.util.Log
import android.view.WindowManager
import android.widget.TextView
import com.radikkoplayer.CallDatabaseHelper
import com.radikkoplayer.sip.dismiss
import kotlinx.coroutines.*
import java.net.URL

class PopupManager {

    private var currentPopup: AlertDialog? = null
    private var currentNumber: String? = null

    fun show(context: Context, text: String, isSpam: Boolean) {
        val builder = AlertDialog.Builder(context)
        builder.setTitle(if (isSpam) "⚠️ 迷惑電話の可能性" else "📞 着信")
        builder.setMessage(text)
        builder.setCancelable(true)
        builder.setIcon(
            if (isSpam) android.R.drawable.stat_sys_warning
            else android.R.drawable.sym_call_incoming
        )

        val dialog = builder.create()
        dialog.show()
        currentPopup = dialog
    }

    /** コメント更新用 */
    fun update(text: String, isSpam: Boolean) {
        currentPopup?.let { dlg ->
            dlg.setTitle(if (isSpam) "⚠️ 迷惑電話の可能性" else "📞 着信")
            dlg.setMessage(text)
        }
    }
    /**
     * 着信情報を詳細付きで表示（調査中や迷惑度など）
     */
    fun showIncomingInfo(context: Context, number: String, comment: String, riskLevel: Int = 0) {
        currentPopup?.dismiss()
        currentNumber = number

        val title = when (riskLevel) {
            0 -> "📞 通常の着信"
            1 -> "⚠️ 注意（迷惑の可能性）"
            2 -> "🚫 危険番号の可能性"
            else -> "着信情報"
        }

        val message = "番号: $number\n\n状態: $comment"

        val builder = AlertDialog.Builder(context)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("閉じる", null)

        currentPopup = builder.create().apply {
            setCanceledOnTouchOutside(true)
            show()
        }
    }

    /**
     * すでに表示中のポップアップを更新する
     */
    fun updateComment(number: String, comment: String, riskLevel: Int = 0) {
        // 同じ番号のポップアップが表示中なら更新
        if (number == currentNumber && currentPopup?.isShowing == true) {
            val newTitle = when (riskLevel) {
                0 -> "📞 通常の着信"
                1 -> "⚠️ 注意（迷惑の可能性）"
                2 -> "🚫 危険番号の可能性"
                else -> "着信情報"
            }
            currentPopup?.setTitle(newTitle)

            // AlertDialog の TextView を直接更新
            currentPopup?.findViewById<TextView>(android.R.id.message)?.text =
                "番号: $number\n\n状態: $comment"
        }
    }
}


/**
 * analyzeIncomingNumber()
 * 着信番号の性質を解析し、(危険度, コメント) を返す
 *
 * @return Pair<Int, String>
 *  0=安全・国内
 *  1=注意（市内短縮・内線など）
 *  2=要確認（有料・未知形式など）
 *  3=危険（国際・偽装・非通知）
 */
fun analyzeIncomingNumber(number: String): Pair<Int, String> {
    val clean = number.replace("-", "")
        .replace(" ", "")
        .replace("(", "")
        .replace(")", "")

    // --- 非通知／不明／空 ---
    if (clean.isEmpty() ||
        clean.equals("anonymous", true) ||
        clean.equals("unknown", true)
    ) {
        return 3 to "非通知／番号非表示"
    }

    // --- 正規国際形式（+81, +44, +86など）---
    if (clean.startsWith("+")) {
        return 3 to "国際電話（＋付きE.164形式）"
    }

    // --- ＋無しだが国番号付き（例: 8190..., 4420..., 8613...）---
    if (clean.length >= 11 && clean.matches(Regex("^[1-9][0-9]{10,}$"))) {
        // 例: 81, 44, 86 は国番号、日本は除外
        val countryCode = clean.take(2)
        if (countryCode != "81") {
            return 3 to "国際電話（＋省略形式・海外からの可能性）"
        }
    }

    // --- 桁数異常（短すぎ or 長すぎ）---
    if (clean.length < 3) return 3 to "桁数が短すぎ（偽装の可能性）"
    if (clean.length > 15) return 3 to "桁数が長すぎ（偽装の可能性）"

    // --- 内線／市内番号（短縮ダイヤル）---
    if (clean.length in 3..7 && clean.all { it.isDigit() }) {
        return 1 to "市内・内線番号（地域限定着信）"
    }

    // --- 有料サービス（例: 0570, 0990, 0180）---
    if (clean.startsWith("0570") || clean.startsWith("0990") || clean.startsWith("0180")) {
        return 2 to "ナビダイヤル（有料サービス）"
    }

    // --- 緊急・行政系 ---
    if (clean in listOf("110", "118", "119", "171")) {
        return 0 to "緊急通報・行政番号"
    }

    // --- 携帯電話 ---
    if (clean.startsWith("070") || clean.startsWith("080") || clean.startsWith("090")) {
        return 0 to "携帯電話（国内）"
    }

    // --- 固定電話（0始まり）---
    if (clean.startsWith("0")) {
        return 0 to "固定電話（国内）"
    }

    // --- ここまでに該当しないもの ---
    return 2 to "未知形式（SIP/IP番号または海外経由）"
}

/**
 * 着信時に番号を解析・DB更新・Web検索まで行う統合処理
 */
fun handleIncomingNumber(number: String, context: Context) {
    val db = CallDatabaseHelper(context)
    val popup = PopupManager()

    // --- 既存チェック ---
    val existing = db.findByNumber(number)
    if (existing != null) {
        db.incrementCallCount(number)
        popup.showIncomingInfo(context, number, existing.comment, existing.riskLevel)
        return
    }

    // --- 初期解析 ---
    val (riskLevel, comment) = analyzeIncomingNumber(number)

    // --- 即登録（確定判定） ---
    db.insertNew(number, comment, riskLevel)

    // --- ポップアップ「調査中...」表示 ---
    popup.showIncomingInfo(context, number, "調査中...", riskLevel)

    // --- Web検索を非同期で開始 ---
    CoroutineScope(Dispatchers.IO).launch {
        val webComment = lookupSpamNumberInfo(number)
        val finalComment = webComment ?: comment
        val finalRisk = if (webComment?.contains("迷惑") == true || webComment?.contains("詐欺") == true)
            3 else riskLevel

        // DB更新
        db.updateCommentAndRisk(number, finalComment, finalRisk)

        // メインスレッドでポップアップ更新
        withContext(Dispatchers.Main) {
            popup.updateComment(number, finalComment, finalRisk)
        }
    }
}

private fun Nothing?.dismiss() {
    TODO("Not yet implemented")
}



/**
 * 迷惑電話情報サイトを検索してコメントを返す
 */
suspend fun lookupSpamNumberInfo(number: String): String? {
    val url = "https://www.jpnumber.com/searchnumber.do?number=$number"

    return try {
        val html = withContext(Dispatchers.IO) { URL(url).readText() }

        // --- 1. 検索結果ブロックを分割（divやli単位） ---
        val blocks = Regex("""<div[^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(html)
            .map { it.groupValues[1] }
            .toList()

        val normalized = number.replace("-", "")
        val numPattern = Regex("""(?<![0-9\-\+])$normalized(?![0-9\-\+])""")

        // --- 2. 各ブロック内をチェック ---
        for (block in blocks) {
            if (!numPattern.containsMatchIn(block)) continue

            // ブロック内に迷惑ワードが含まれているか
            val lower = block.lowercase()
            when {
                lower.contains("迷惑電話") -> return "JPNumber：迷惑電話報告あり"
                lower.contains("詐欺") -> return "JPNumber：詐欺番号の可能性"
                lower.contains("勧誘") -> return "JPNumber：営業・勧誘報告あり"
                lower.contains("投資") -> return "JPNumber：投資勧誘報告あり"
                lower.contains("電話営業") -> return "JPNumber：電話営業報告あり"
            }
        }

        null // 一致なし
    } catch (e: Exception) {
        Log.w("SpamLookup", "JPNumber検索失敗: ${e.message}")
        null
    }
}


