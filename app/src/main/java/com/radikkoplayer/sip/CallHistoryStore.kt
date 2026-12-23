package com.radikkoplayer.sip

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 発着信履歴の1件 */
data class CallHistoryEntry(
    val id: Long,
    val number: String,
    val direction: String,   // "out" 発信 / "in" 着信 / "missed" 不在着信
    val time: Long,
    val line: String = "",   // どの番号（アカウントの表示名）の通話か
    val risk: Int = -1,      // 着信時の迷惑判定（-1 未判定 / 0 問題なし / 1 確認推奨 / 2 要注意 / 3 危険）
    val note: String = ""    // 判定の短い説明（事業者名・拒否理由など）
)

/** ホワイト／ブラックリストの1件 */
data class ListEntry(
    val number: String,
    val kind: String,        // "white" / "black"
    val comment: String,     // ホワイトは着信画面に出す名前など
    val time: Long,          // 登録日時
    val rings: Int           // 登録後に着信した回数（自動拒否した分も含む）
)

/** リストの取り込み結果 */
data class ListImportResult(val added: Int, val updated: Int, val conflicts: Int)

/** 迷惑判定の表示名と色（履歴の一覧で使う） */
fun riskLabel(risk: Int): Pair<String, Long>? = when (risk) {
    3 -> "危険" to 0xFFFF4444
    2 -> "要注意" to 0xFFFF9933
    1 -> "確認推奨" to 0xFFFFDD55
    else -> null
}

/**
 * 発着信履歴（電話画面の履歴ポップアップ・↑↓・コールバック用）
 * 迷惑電話判定用の calls.db（CallDatabaseHelper）とは別に持つ
 */
object CallHistoryStore {
    private const val MAX_KEEP = 200

    private var helper: SQLiteOpenHelper? = null
    private val _recent = MutableStateFlow<List<CallHistoryEntry>>(emptyList())
    val recent = _recent.asStateFlow()

    fun init(context: Context) {
        if (helper != null) return
        helper = object : SQLiteOpenHelper(context.applicationContext, "call_history.db", null, 5) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        number TEXT NOT NULL,
                        direction TEXT NOT NULL,
                        time INTEGER NOT NULL,
                        line TEXT NOT NULL DEFAULT '',
                        risk INTEGER NOT NULL DEFAULT -1,
                        note TEXT NOT NULL DEFAULT ''
                    )
                    """.trimIndent()
                )
                createLists(db)
            }
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
                if (oldVersion < 2) createLists(db)
                if (oldVersion < 3) db.execSQL("ALTER TABLE history ADD COLUMN line TEXT NOT NULL DEFAULT ''")
                if (oldVersion < 4) {
                    db.execSQL("ALTER TABLE history ADD COLUMN risk INTEGER NOT NULL DEFAULT -1")
                    db.execSQL("ALTER TABLE history ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                }
                // oldVersion < 2 は createLists が新しい形で作るので足さない
                if (oldVersion in 2..4) {
                    db.execSQL("ALTER TABLE lists ADD COLUMN comment TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE lists ADD COLUMN rings INTEGER NOT NULL DEFAULT 0")
                }
            }
            private fun createLists(db: SQLiteDatabase) {
                // kind: "white" = 安心な番号 / "black" = 迷惑番号
                db.execSQL(
                    """
                    CREATE TABLE lists (
                        number TEXT PRIMARY KEY,
                        kind TEXT NOT NULL,
                        time INTEGER NOT NULL,
                        comment TEXT NOT NULL DEFAULT '',
                        rings INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }
        prefs = context.applicationContext.getSharedPreferences("call_manager", Context.MODE_PRIVATE)
        autoRejectBlack = prefs?.getBoolean("auto_reject_black", true) ?: true
        reload()
    }

    private var prefs: android.content.SharedPreferences? = null

    /** "\"name\" <sip:0612345678@host>" などから番号部分だけを取り出す */
    fun numberOf(remote: String): String {
        // tel:+81312345678 の形（ドメイン無しの番号だけ）で来る事業者もある
        val m = Regex("(?:sips?|tel):([^@;>]+)(?:@([^;>:]+))?", RegexOption.IGNORE_CASE).find(remote)
        val user = m?.groupValues?.get(1)?.trim() ?: return remote.trim()
        // 名前（英字入り）でかけてきた相手はドメインごと残す（折り返す時に宛先がわからなくなるので）
        val host = m.groupValues[2].trim().lowercase()
        val isNumber = user.all { it.isDigit() || it in "+*#-" }
        return if (!isNumber && host.isNotBlank()) "$user@$host" else user
    }

    fun add(number: String, direction: String, line: String = "", risk: Int = -1, note: String = "") {
        val db = helper?.writableDatabase ?: return
        if (number.isBlank()) return
        // 着信中に出した迷惑判定（切断より先に出ていれば）をこの履歴に付ける
        val judged = pendingRisk.remove(number)
            ?.takeIf { System.currentTimeMillis() - it.third < RISK_LINK_MS }
        db.insert("history", null, ContentValues().apply {
            put("number", number)
            put("direction", direction)
            put("time", System.currentTimeMillis())
            put("line", line)
            put("risk", if (risk >= 0) risk else judged?.first ?: -1)
            put("note", note.ifBlank { judged?.second.orEmpty() })
        })
        // 古いものから削除して件数を抑える
        db.execSQL(
            "DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY time DESC LIMIT $MAX_KEEP)"
        )
        reload()
    }

    fun delete(id: Long) {
        helper?.writableDatabase?.delete("history", "id=?", arrayOf(id.toString()))
        reload()
    }

    // ---- 迷惑判定の記録 ----
    // 判定は着信中（Web検索は切断後のこともある）に出るので、番号ごとに覚えておき
    // 履歴を追加する時に付ける。履歴の方が先なら、直近のその番号の行を書き換える
    private const val RISK_LINK_MS = 15 * 60_000L
    private val pendingRisk = java.util.concurrent.ConcurrentHashMap<String, Triple<Int, String, Long>>()

    fun noteRisk(number: String, risk: Int, note: String) {
        if (number.isBlank()) return
        val now = System.currentTimeMillis()
        pendingRisk[number] = Triple(risk, note, now)
        val db = helper?.writableDatabase ?: return
        val updated = db.update("history", ContentValues().apply {
            put("risk", risk); put("note", note)
        }, "id = (SELECT id FROM history WHERE number=? AND time>? AND direction!='out' ORDER BY time DESC LIMIT 1)",
            arrayOf(number, (now - RISK_LINK_MS).toString()))
        if (updated > 0) reload()
    }

    // ---- 不在着信の未確認件数 ----
    private val _unseenMissed = MutableStateFlow(0)
    val unseenMissed = _unseenMissed.asStateFlow()

    // 上部の「不在着信」表示を押した時に電話画面で履歴を開くための合図
    private val _showHistoryRequest = MutableStateFlow(false)
    val showHistoryRequest = _showHistoryRequest.asStateFlow()
    fun requestShowHistory() { _showHistoryRequest.value = true }
    fun consumeShowHistoryRequest() { _showHistoryRequest.value = false }

    /** 履歴を見たので未確認の不在着信を0にする */
    fun markMissedSeen() {
        prefs?.edit()?.putLong("missed_seen_time", System.currentTimeMillis())?.apply()
        _unseenMissed.value = 0
    }

    // ---- ホワイト／ブラックリスト ----
    private val _lists = MutableStateFlow<Map<String, String>>(emptyMap())   // number → kind
    val lists = _lists.asStateFlow()
    private val _listEntries = MutableStateFlow<Map<String, ListEntry>>(emptyMap())
    val listEntries = _listEntries.asStateFlow()

    /** ブラック番号からの着信を自動で拒否するか */
    @Volatile var autoRejectBlack = true
        private set

    fun setAutoRejectBlack(context: Context, value: Boolean) {
        autoRejectBlack = value
        context.getSharedPreferences("call_manager", Context.MODE_PRIVATE).edit()
            .putBoolean("auto_reject_black", value).apply()
    }

    fun kindOf(number: String): String? = _lists.value[number]

    fun setKind(number: String, kind: String?) {
        val db = helper?.writableDatabase ?: return
        if (kind == null) db.delete("lists", "number=?", arrayOf(number))
        else writeEntry(db, number, kind, null)
        reload()
    }

    // 登録し直してもコメントと回数は残す。comment が null ならコメントは変えない
    private fun writeEntry(db: SQLiteDatabase, number: String, kind: String, comment: String?) {
        val values = ContentValues().apply {
            put("kind", kind); put("time", System.currentTimeMillis())
            comment?.let { put("comment", it) }
        }
        if (db.update("lists", values, "number=?", arrayOf(number)) == 0) {
            values.put("number", number)
            db.insert("lists", null, values)
        }
    }

    fun commentOf(number: String): String = _listEntries.value[number]?.comment.orEmpty()

    /** リストの番号から着信した回数を数える（自動拒否する番号も数えるので拒否より先に呼ぶ） */
    fun noteListedRing(number: String) {
        if (number !in _lists.value) return
        helper?.writableDatabase?.execSQL("UPDATE lists SET rings = rings + 1 WHERE number=?", arrayOf(number))
        reload()
    }

    /**
     * 取り込み。既に同じリストにあればコメントだけ更新する。
     * もう一方のリストにある番号は、ホワイトを読む時はホワイトへ移し、ブラックを読む時はホワイトを残す
     */
    fun importRows(rows: List<ListImport.Row>, kind: String): ListImportResult {
        val db = helper?.writableDatabase ?: return ListImportResult(0, 0, 0)
        var added = 0; var updated = 0; var conflicts = 0
        db.beginTransaction()
        try {
            rows.forEach { row ->
                val current = _lists.value[row.number]
                when {
                    current == null -> { writeEntry(db, row.number, kind, row.comment); added++ }
                    current == kind -> {
                        if (row.comment.isNotBlank()) db.update("lists", ContentValues().apply { put("comment", row.comment) },
                            "number=?", arrayOf(row.number))
                        updated++
                    }
                    else -> {
                        if (kind == "white") writeEntry(db, row.number, kind, row.comment.ifBlank { null })
                        conflicts++
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        reload()
        return ListImportResult(added, updated, conflicts)
    }

    /** その相手と最後にやり取りした回線の表示名（無ければ null） */
    fun lastLineOf(number: String): String? =
        _recent.value.firstOrNull { it.number == number && it.line.isNotBlank() }?.line

    /** 発信か応答で実際に話したことのある番号か（不在着信だけの番号は含めない） */
    fun hasTalkedWith(number: String): Boolean =
        _recent.value.any { it.number == number && (it.direction == "in" || it.direction == "out") }

    fun hasRiskAtLeast(number: String, risk: Int): Boolean =
        _recent.value.any { it.number == number && it.risk >= risk }

    fun lastIncomingNumber(): String? =
        _recent.value.firstOrNull { it.direction == "in" || it.direction == "missed" }?.number

    private fun reload() {
        val db = helper?.readableDatabase ?: return
        val list = mutableListOf<CallHistoryEntry>()
        db.rawQuery("SELECT id, number, direction, time, line, risk, note FROM history ORDER BY time DESC LIMIT 50", null).use { c ->
            while (c.moveToNext()) {
                list += CallHistoryEntry(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3),
                    c.getString(4), c.getInt(5), c.getString(6))
            }
        }
        _recent.value = list
        val seen = prefs?.getLong("missed_seen_time", 0L) ?: 0L
        _unseenMissed.value = db.rawQuery(
            "SELECT COUNT(*) FROM history WHERE direction='missed' AND time>?", arrayOf(seen.toString())
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        val entries = linkedMapOf<String, ListEntry>()
        db.rawQuery("SELECT number, kind, comment, time, rings FROM lists ORDER BY time DESC", null).use { c ->
            while (c.moveToNext()) entries[c.getString(0)] =
                ListEntry(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getInt(4))
        }
        _listEntries.value = entries
        _lists.value = entries.mapValues { it.value.kind }
    }
}
