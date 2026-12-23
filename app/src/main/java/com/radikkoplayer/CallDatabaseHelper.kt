package com.radikkoplayer

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import java.io.*

data class CallEntry(
    val id: Long = 0,
    val number: String,
    val type: String = "history", // "history", "whitelist", "blacklist"
    val count: Int = 1,
    val lastCall: Long = System.currentTimeMillis(),
    val comment: String,
    val riskLevel: Int = 0
)


class CallDatabaseHelper(context: Context)
    : SQLiteOpenHelper(context, "calls.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE calls (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                number TEXT UNIQUE,
                count INTEGER DEFAULT 1,
                last_time INTEGER,
                is_spam INTEGER DEFAULT 0,
                comment TEXT DEFAULT '',
                riskLevel INTEGER DEFAULT 0
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS calls")
        onCreate(db)
    }

    // --- 基本機能 ---

    fun registerIncoming(number: String, isSpam: Boolean): Boolean {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val cursor = db.rawQuery("SELECT id, count FROM calls WHERE number=?", arrayOf(number))
            if (cursor.moveToFirst()) {
                val id = cursor.getInt(0)
                val newCount = cursor.getInt(1) + 1
                val cv = ContentValues().apply {
                    put("count", newCount)
                    put("last_time", now)
                    if (isSpam) put("is_spam", 1)
                }
                db.update("calls", cv, "id=?", arrayOf(id.toString()))
                Log.i("CallDB", "更新: $number ($newCount 回)")
            } else {
                val cv = ContentValues().apply {
                    put("number", number)
                    put("count", 1)
                    put("last_time", now)
                    put("is_spam", if (isSpam) 1 else 0)
                }
                db.insert("calls", null, cv)
                Log.i("CallDB", "新規登録: $number")
            }
            cursor.close()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return true
    }

    fun isSpam(number: String): Boolean {
        val db = readableDatabase
        val c = db.rawQuery("SELECT is_spam FROM calls WHERE number=?", arrayOf(number))
        val res = if (c.moveToFirst()) c.getInt(0) == 1 else false
        c.close()
        return res
    }

    fun getRecent(): List<Pair<String, Int>> {
        val list = mutableListOf<Pair<String, Int>>()
        val db = readableDatabase
        val c = db.rawQuery("SELECT number, count FROM calls ORDER BY last_time DESC LIMIT 10", null)
        while (c.moveToNext()) {
            list.add(Pair(c.getString(0), c.getInt(1)))
        }
        c.close()
        return list
    }

    fun updateSpamFlag(number: String, isSpam: Boolean): Boolean {
        val db = writableDatabase
        val cv = ContentValues().apply { put("is_spam", if (isSpam) 1 else 0) }
        val updated = db.update("calls", cv, "number=?", arrayOf(number))
        if (updated == 0) {
            val cv2 = ContentValues().apply {
                put("number", number)
                put("count", 1)
                put("last_time", System.currentTimeMillis())
                put("is_spam", if (isSpam) 1 else 0)
            }
            db.insert("calls", null, cv2)
            Log.i("CallDB", "新規登録（迷惑判定付き）: $number")
        } else {
            Log.i("CallDB", "迷惑フラグ更新: $number → ${if (isSpam) "迷惑" else "通常"}")
        }
        return true
    }

    // --- 📤 エクスポート ---
    fun exportToCsv(file: File): Boolean {
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT number, count, last_time, is_spam FROM calls", null)
        try {
            FileWriter(file).use { writer ->
                writer.append("number,count,last_time,is_spam\n")
                while (cursor.moveToNext()) {
                    val line = buildString {
                        append(cursor.getString(0)).append(',')
                        append(cursor.getInt(1)).append(',')
                        append(cursor.getLong(2)).append(',')
                        append(cursor.getInt(3))
                    }
                    writer.append(line).append('\n')
                }
            }
            Log.i("CallDB", "CSVエクスポート完了: ${file.absolutePath}")
            return true
        } catch (e: IOException) {
            Log.e("CallDB", "エクスポート失敗: ${e.message}")
        } finally {
            cursor.close()
        }
        return false
    }

    // --- 📥 インポート ---
    fun importFromCsv(file: File): Int {
        if (!file.exists()) {
            Log.w("CallDB", "CSVファイルが存在しません: ${file.absolutePath}")
            return 0
        }
        var imported = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            BufferedReader(FileReader(file)).useLines { lines ->
                lines.drop(1).forEach { line ->
                    val cols = line.split(',')
                    if (cols.size >= 4) {
                        val number = cols[0].trim()
                        val count = cols[1].toIntOrNull() ?: 1
                        val lastTime = cols[2].toLongOrNull() ?: System.currentTimeMillis()
                        val isSpam = cols[3].toIntOrNull() ?: 0
                        val cv = ContentValues().apply {
                            put("number", number)
                            put("count", count)
                            put("last_time", lastTime)
                            put("is_spam", isSpam)
                        }
                        db.insertWithOnConflict("calls", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                        imported++
                    }
                }
            }
            db.setTransactionSuccessful()
            Log.i("CallDB", "CSVインポート完了 ($imported 件)")
        } catch (e: Exception) {
            Log.e("CallDB", "インポート失敗: ${e.message}")
        } finally {
            db.endTransaction()
        }
        return imported
    }

    fun findByNumber(number: String): CallEntry? {
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT * FROM calls WHERE number = ?", arrayOf(number))
        return if (cursor.moveToFirst()) {
            CallEntry(
                id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                number = cursor.getString(cursor.getColumnIndexOrThrow("number")),
                lastCall = cursor.getLong(cursor.getColumnIndexOrThrow("last_time")),
                count = cursor.getInt(cursor.getColumnIndexOrThrow("count")),
                comment = cursor.getString(cursor.getColumnIndexOrThrow("comment")),
                riskLevel = cursor.getInt(cursor.getColumnIndexOrThrow("riskLevel"))
            )
        } else null
    }

    // テーブルの列名は last_time（lastCall はデータクラス側の名前）
    fun insertNew(number: String, comment: String, riskLevel: Int) {
        val cv = ContentValues().apply {
            put("number", number)
            put("last_time", System.currentTimeMillis())
            put("count", 1)
            put("comment", comment)
            put("riskLevel", riskLevel)
        }
        writableDatabase.insertWithOnConflict("calls", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }


    fun incrementCallCount(number: String) {
        writableDatabase.execSQL(
            "UPDATE calls SET count = count + 1, last_time = ? WHERE number = ?",
            arrayOf(System.currentTimeMillis(), number)
        )
    }


    fun updateCommentAndRisk(number: String, comment: String, riskLevel: Int) {
        writableDatabase.execSQL(
            "UPDATE calls SET comment = ?, riskLevel = ? WHERE number = ?",
            arrayOf(comment, riskLevel, number)
        )
    }

}


