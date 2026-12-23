package com.radikkoplayer.remote

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone

/** 電話帳の1件（1人に番号が複数あれば番号ごとに1件） */
data class PhoneBookEntry(val name: String, val number: String, val label: String)

/**
 * Android の連絡先を PC 画面向けに読む（READ_CONTACTS 権限が必要）
 * 発着信履歴の番号に名前を付けるのにも使う
 */
object PhoneBook {
    fun permitted(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun all(context: Context): List<PhoneBookEntry> {
        if (!permitted(context)) return emptyList()
        val list = mutableListOf<PhoneBookEntry>()
        context.contentResolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL),
            null, null, "${Phone.DISPLAY_NAME} COLLATE LOCALIZED ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val number = c.getString(1).orEmpty().filter { it.isDigit() || it in "+*#" }
                if (number.isEmpty()) continue
                val label = Phone.getTypeLabel(context.resources, c.getInt(2), c.getString(3).orEmpty()).toString()
                list += PhoneBookEntry(c.getString(0).orEmpty(), number, label)
            }
        }
        return list.distinctBy { it.name to it.number }
    }

    /** 番号 → 名前（+81 と 0 始まりの違いはそろえて引く） */
    fun nameMap(context: Context): Map<String, String> =
        all(context).associate { key(it.number) to it.name }

    fun key(number: String): String {
        val digits = number.filter { it.isDigit() || it == '+' }
        return if (digits.startsWith("+81")) "0" + digits.drop(3) else digits
    }
}
