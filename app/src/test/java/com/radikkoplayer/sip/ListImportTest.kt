package com.radikkoplayer.sip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListImportTest {
    @Test fun normalizesNumbers() {
        assertEquals("05012345678", ListImport.normalize("050-1234-5678"))
        assertEquals("09012345678", ListImport.normalize("+81 90 1234 5678"))
        assertEquals("0612345678", ListImport.normalize("(０６)１２３４－５６７８"))
        assertNull(ListImport.normalize("詐欺電話"))
    }

    @Test fun readsColumnsInAnyOrder() {
        val p = ListImport.parse("電話番号,名前\n05012345678,詐欺電話\n\"母, 実家\",090-1234-5678\n2026-01-02\t0612345678\tメモ\n# 説明\n\n詐欺だけの行\n")
        assertEquals(listOf("05012345678", "09012345678", "0612345678"), p.rows.map { it.number })
        assertEquals("詐欺電話", p.rows[0].comment)
        assertEquals("母, 実家", p.rows[1].comment)
        assertEquals("2026-01-02 メモ", p.rows[2].comment)
        assertEquals(2, p.skipped)
    }

    @Test fun keepsFirstOfDuplicates() {
        val p = ListImport.parse("05012345678,1回目\n050-1234-5678,2回目\n")
        assertEquals(1, p.rows.size)
        assertEquals("1回目", p.rows[0].comment)
    }

    @Test fun decodesShiftJis() {
        assertEquals("母", ListImport.decode("母".toByteArray(charset("windows-31j"))))
        assertEquals("母", ListImport.decode("母".toByteArray()))
    }
}
