package com.zai.apktranslator.translate

import java.io.Closeable

/**
 * Giao dien toi thieu cua bo dich (v1.6.0 — Phase 0 cua ke hoach nang cap).
 *
 * Tach khoi ML Kit de:
 *  - chay unit test tren JVM khong can Android / ML Kit (FakeTranslator
 *    ghi lai chuoi duoc gui di — nguong bang chung cho ca pipeline);
 *  - sau nay cam bo dich khac (LLM, mo hinh cuc bo, pivot en) ma khong sua
 *    TranslationEngine;
 *  - moi backend deu di qua cung che do mat na va cung cong QA — dich sai
 *    placeholder bi chan o dau cho du backend nao.
 */
interface TextTranslator : Closeable {

    /** Ma ngon ngu nguon ngan cua ML Kit / BCP-47 ("en", "zh", "ja"...). */
    val sourceLang: String

    /**
     * Dich 1 doan van ban thuan. Tra ve null neu bo dich that bai — engine
     * se khong luu ket qua gia (don vi do duoc dich lai o lan chay sau).
     */
    suspend fun translate(text: String): String?
}
