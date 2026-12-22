package com.zai.apktranslator

import com.zai.apktranslator.translate.MaskLab
import com.zai.apktranslator.translate.MaskStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 4 test cho MaskLab — do ti le song sot cua mot kieu mat na tren bo dich:
 * bo dich giu mat na => song; lam mat/lap/sot => mat; cac kieu do doc lap.
 */
class MaskLabTest {

    private fun runLab(corpus: List<String>, table: Map<String, String>, style: MaskStyle): MaskLab.Report {
        resetFake(table)
        return runBlocking { MaskLab.run(FakeTranslator("en"), corpus, style) }
    }

    // 1. Bo dich giu mat na (ket qua gia lap [MT:...] co du mat na) => song 100%
    @Test
    fun masks_kept_count_as_survived() {
        val corpus = listOf("Zap %s quox", "Wobble %d quixotic", "Zoom %s gimbal")
        val r = runLab(corpus, emptyMap(), MaskStyle.BRACE)
        assertEquals(3, r.attempted)
        assertEquals(3, r.survived)
        assertEquals(0.0, r.failures.size.toDouble(), 0.0)
    }

    // 2. Bo dich lam mat mat na => tinh la that bai
    @Test
    fun masks_lost_count_as_failed() {
        val corpus = listOf("Zap %s quox", "Wobble %d quixotic")
        val table = mapOf(
            "Zap {0} quox" to "mat na mat",
            "Wobble {0} quixotic" to "mat na mat luon"
        )
        val r = runLab(corpus, table, MaskStyle.BRACE)
        assertEquals(2, r.attempted)
        assertEquals(0, r.survived)
        assertEquals(2, r.failures.size)
    }

    // 3. Corpus hon hop: song + mat = tong so mau da thu
    @Test
    fun mixed_corpus_counts_add_up() {
        val corpus = listOf("Zap %s quox", "Wobble %d quixotic", "Zoom %s gimbal")
        val table = mapOf("Zap {0} quox" to "mat na mat")
        val r = runLab(corpus, table, MaskStyle.BRACE)
        assertEquals(3, r.attempted)
        assertEquals(2, r.survived)
        assertEquals(1, r.failures.size)
        assertEquals(2.0 / 3.0, r.rate, 1e-9)
    }

    // 4. Hai kieu mat na duoc do doc lap (health rieng cho tung lan chay)
    @Test
    fun styles_measured_independently() {
        val corpus = listOf("Zap %s quox")
        val brace = runLab(corpus, mapOf("Zap {0} quox" to "mat na mat"), MaskStyle.BRACE)
        val bracket = runLab(corpus, mapOf("Zap [#0] quox" to "mat na mat"), MaskStyle.BRACKET_HASH)
        assertEquals(0, brace.survived)
        assertEquals(0, bracket.survived)
        assertTrue(brace.failures[0].contains("quox"))
        assertTrue(bracket.failures[0].contains("quox"))
    }
}
