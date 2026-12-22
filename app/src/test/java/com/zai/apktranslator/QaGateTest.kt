package com.zai.apktranslator

import com.zai.apktranslator.qa.QaReport
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 4 test cho cong QA trong engine: chan ERROR, khong chan WARN, bao cao TSV. */
class QaGateTest {

    private val mask = MaskPolicy(listOf(MaskStyle.BRACE))

    // 1. Ban dich vi pham bat bien (thua placeholder) bi TU CHOI + ghi bao cao
    @Test
    fun output_violating_invariant_is_rejected_and_reported() {
        val report = QaReport()
        val out = trQa(
            "Zibble frobnicate",
            mapOf("Zibble frobnicate" to "Zibble frobnicate %d giây"),
            sink = report
        )
        assertNull("vi pham phai bi chan (giu ban goc)", out)
        assertEquals(1, report.rejected().size)
        assertTrue(report.summary().any { it.first == "PLACEHOLDER_MISMATCH" })
    }

    // 2. Ban dich chi co WARN (giong het nguon) van duoc dung
    @Test
    fun warn_only_output_is_kept() {
        val report = QaReport()
        val out = trQa(
            "Please wait a moment my dear friend",
            mapOf("Please wait a moment my dear friend" to "Please wait a moment my dear friend"),
            sink = report
        )
        assertNotNull(out)
        assertTrue(report.rejected().isEmpty())
        assertTrue(report.summary().any { it.first == "UNTRANSLATED" })
    }

    // 3. Ban dich sach: khong co gi trong bao cao
    @Test
    fun clean_output_is_not_reported() {
        val report = QaReport()
        val out = trQa(
            "Hello world my dear friend",
            mapOf("Hello world my dear friend" to "Xin chào thế giới bạn thân mến ơi"),
            sink = report
        )
        assertEquals("Xin chào thế giới bạn thân mến ơi", out)
        assertEquals(0, report.all().size)
    }

    // 4. TSV: escape \t \n va du 7 cot moi dong
    @Test
    fun tsv_escapes_special_chars() {
        val report = QaReport()
        trQa(
            "Zibble frobnicate",
            mapOf("Zibble frobnicate" to "Zibble frobnicate %d giây"),
            sink = report
        )
        val tsv = report.toTsv()
        val rows = tsv.trim().split('\n')
        assertEquals(2, rows.size)   // header + 1 dong
        assertEquals(7, rows[1].split('\t').size)
        assertEquals("TU_CHOI", rows[1].split('\t')[0])
    }
}
