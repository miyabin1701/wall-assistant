package com.radikkoplayer.sip

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * ホワイト／ブラックリストの取り込み（CSV・テキスト）
 * 列の順番は決めず、電話番号として読める列を番号、残りをコメントにする。
 * FreePBX が無い環境でも、手持ちのリストや家族の番号を入れられるように。
 */
object ListImport {
    private const val MAX_BYTES = 2 * 1024 * 1024

    data class Row(val number: String, val comment: String)
    data class Parsed(val rows: List<Row>, val skipped: Int)

    /** 電話番号として読めれば、着信の番号と同じ形（ハイフンなし、+81 は 0）にそろえる */
    fun normalize(raw: String): String? {
        val half = raw.trim().map { c ->
            when (c) {
                in '０'..'９' -> '0' + (c - '０')
                '＋' -> '+'
                else -> c
            }
        }.joinToString("")
        val compact = half.replace(Regex("[\\s()（）\\-‐-―ー－]"), "")
        val number = if (compact.startsWith("+81")) "0" + compact.drop(3) else compact
        return number.takeIf { it.matches(Regex("[+]?[0-9]{3,15}")) }
    }

    // 引用符の中のカンマは区切りにしない。"" は引用符1つ
    private fun split(line: String): List<String> {
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && (c == ',' || c == '\t') -> { cells += cell.toString(); cell.clear() }
                else -> cell.append(c)
            }
            i++
        }
        cells += cell.toString()
        return cells.map { it.trim() }
    }

    fun parse(text: String): Parsed {
        val rows = linkedMapOf<String, Row>()
        var skipped = 0
        text.removePrefix("﻿").lineSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEach { line ->
                val cells = split(line)
                // 日付などの短い数字を番号と間違えないよう、0 か + で始まる長い番号を優先する
                val index = cells.indexOfFirst { c -> normalize(c)?.matches(Regex("(\\+|0)[0-9]{9,}")) == true }
                    .takeIf { it >= 0 } ?: cells.indexOfFirst { normalize(it) != null }
                if (index < 0) { skipped++; return@forEach }
                val number = normalize(cells[index]) ?: return@forEach
                val comment = cells.filterIndexed { i, c -> i != index && c.isNotBlank() }.joinToString(" ")
                rows.putIfAbsent(number, Row(number, comment))
            }
        return Parsed(rows.values.toList(), skipped)
    }

    /** UTF-8 として読めなければ Shift_JIS（Excel の CSV）として読む */
    fun decode(bytes: ByteArray): String = runCatching {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    }.getOrElse { String(bytes, Charset.forName("windows-31j")) }

    internal fun read(context: android.content.Context, uri: Uri): Parsed? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val bytes = input.readNBytesCompat(MAX_BYTES + 1)
            if (bytes.size > MAX_BYTES) null else parse(decode(bytes))
        }
    }.getOrNull()

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/** 着信管理の左パネルに置く取り込みボタン。読み込んだ内容は確認してから登録する */
@Composable
fun ListImportButtons(onUserInteraction: () -> Unit) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf("white") }
    var parsed by remember { mutableStateOf<ListImport.Parsed?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = ListImport.read(context, uri)
        if (result == null) android.widget.Toast.makeText(context, "このファイルは読めませんでした", android.widget.Toast.LENGTH_LONG).show()
        parsed = result
    }
    val types = arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")

    Button(
        onClick = { kind = "white"; picker.launch(types); onUserInteraction() },
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7E57C2), contentColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) { Text("🤍 ホワイトを読み込む", fontSize = 16.sp) }
    Button(
        onClick = { kind = "black"; picker.launch(types); onUserInteraction() },
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1565C0), contentColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) { Text("⛔ ブラックを読み込む", fontSize = 16.sp) }

    parsed?.let { p ->
        val label = if (kind == "white") "ホワイトリスト" else "ブラックリスト"
        AlertDialog(
            onDismissRequest = { parsed = null },
            title = { Text("${label}に読み込む") },
            text = {
                Column {
                    Text("番号 ${p.rows.size}件、読めない行 ${p.skipped}件")
                    p.rows.take(3).forEach { Text(it.number + "  " + it.comment, maxLines = 1) }
                    if (p.rows.size > 3) Text("…")
                }
            },
            confirmButton = {
                TextButton(enabled = p.rows.isNotEmpty(), onClick = {
                    val r = CallHistoryStore.importRows(p.rows, kind)
                    parsed = null
                    onUserInteraction()
                    android.widget.Toast.makeText(context,
                        "追加 ${r.added}件、更新 ${r.updated}件、もう一方のリストと重複 ${r.conflicts}件",
                        android.widget.Toast.LENGTH_LONG).show()
                }) { Text("読み込む") }
            },
            dismissButton = { TextButton(onClick = { parsed = null }) { Text("やめる") } }
        )
    }
}
