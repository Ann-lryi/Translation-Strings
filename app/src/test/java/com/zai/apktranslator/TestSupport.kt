package com.zai.apktranslator

import com.zai.apktranslator.core.ResKind
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.qa.QaSink
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.TextTranslator
import com.zai.apktranslator.translate.TranslationEngine
import com.zai.apktranslator.translate.UserGlossary
import kotlinx.coroutines.runBlocking

/**
 * Bo dung chung cho unit test (chay tren JVM, khong can thiet bi):
 * FakeTranslator ghi lai moi chuoi duoc gui bo dich — day la "nguong bang
 * chung" de kiem chung engine cat/ghep/mat na dung nhu thiet ke.
 */
object FakeTranslatorState {
    val sent = ArrayList<String>()
    var table: Map<String, String> = emptyMap()
    var failAll = false
}

class FakeTranslator(private val lang: String = "en") : TextTranslator {
    override val sourceLang: String get() = lang

    override suspend fun translate(text: String): String? {
        FakeTranslatorState.sent.add(text)
        if (FakeTranslatorState.failAll) return null
        return FakeTranslatorState.table[text] ?: "[MT:$text]"
    }

    override fun close() {}
}

fun unit(body: String, formatted: Boolean? = null, name: String = "k"): TranslatableUnit =
    TranslatableUnit(
        "strings.xml", ResKind.STRING, name, "", 0, body.length, body, true, formatted
    )

fun resetFake(table: Map<String, String> = emptyMap()) {
    FakeTranslatorState.table = table
    FakeTranslatorState.sent.clear()
    FakeTranslatorState.failAll = false
}

/** Chay engine voi FakeTranslator; tra ve (ket qua, cac chuoi da gui bo dich).
 *  v2.2.0: them [targetLang] de kiem chung ho tro cap ngon ngu bat ky. */
fun tr(
    body: String,
    table: Map<String, String> = emptyMap(),
    lang: String = "en",
    formatted: Boolean? = null,
    maskPolicy: MaskPolicy = MaskPolicy.OFF,
    skip: Boolean = true,
    userGlossary: UserGlossary? = null,
    targetLang: String = "vi"
): Pair<String?, List<String>> {
    resetFake(table)
    val engine = TranslationEngine(FakeTranslator(lang), skip, maskPolicy, userGlossary, null, null, targetLang)
    val out = runBlocking { engine.translateUnit(unit(body, formatted)) }
    return out to ArrayList(FakeTranslatorState.sent)
}

/** Chay engine voi cong QA bat (qaSink thu) va mat na tuy chon. */
fun trQa(
    body: String,
    table: Map<String, String> = emptyMap(),
    lang: String = "en",
    maskPolicy: MaskPolicy = MaskPolicy.OFF,
    sink: QaSink,
    skip: Boolean = true,
    userGlossary: UserGlossary? = null
): String? {
    resetFake(table)
    val engine = TranslationEngine(FakeTranslator(lang), skip, maskPolicy, userGlossary, sink)
    return runBlocking { engine.translateUnit(unit(body)) }
}
