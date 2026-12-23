// File: FileUtils.kt
package com.radikkoplayer.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import java.io.File

/**
 * SAF で選んだ URI を指定ディレクトリにコピーする。
 * コピー成功時は File を返し、失敗時は null。
 */
fun copyUriToPlayFolder(context: Context, uri: Uri, destDir: File): File? {
    val fileName = getFileNameFromUri(context, uri)
    val destFile = File(destDir, fileName)

    return try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        destFile
    } catch (e: Exception) {
        Log.e("Copy", "❌ コピー失敗: $fileName", e)
        null
    }
}

/**
 * SAF の URI からファイル名を取得する。
 * DISPLAY_NAME を取得できなかった場合は URI の末尾を使う。
 */
fun getFileNameFromUri(context: Context, uri: Uri): String {
    val returnCursor = context.contentResolver.query(uri, null, null, null, null)
    returnCursor?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex != -1 && cursor.moveToFirst()) {
            return cursor.getString(nameIndex)
        }
    }
    return uri.lastPathSegment ?: "unknown.mp3"
}

/**
 * SAF で選んだフォルダー（tree URI）を今も読めるか。
 * 許可はアプリごとに付くので、入れ直し・パッケージ名の変更・端末側での取り消しで失われる。
 * 許可の無い URI を開くと SecurityException でアプリが落ちるので、使う前に確かめる。
 */
fun hasTreeAccess(context: Context, uri: String?): Boolean =
    !uri.isNullOrEmpty() && context.contentResolver.persistedUriPermissions.any { it.uri.toString() == uri && it.isReadPermission }

/**
 * フォルダー選択画面（OpenDocumentTree）を最初に開く場所。内部ストレージの relPath（例 "Documents"）。
 * 機種によっては内部ストレージの一番上が「項目はありません」になり先へ進めない（TB305XU / Android 14 で確認）ので、
 * 一番上を通らずに目的のフォルダーから始める。
 */
fun initialTreeUri(relPath: String): Uri =
    android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$relPath")
