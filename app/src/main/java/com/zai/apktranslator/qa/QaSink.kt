package com.zai.apktranslator.qa

import com.zai.apktranslator.core.TranslatableUnit

/** Muc nghiem trong cua mot loi: ERROR chan ban dich, WARN chi danh dau. */
enum class Severity { ERROR, WARN }

/** Mot ket qua kiem tra: [code] de tra cuu trong bao cao, [message] cho nguoi. */
class Issue(val severity: Severity, val code: String, val message: String)

/**
 * Noi nhan ket qua kiem tra chat luong tu TranslationEngine. Cai dat PHAI an
 * toan da luong (nhieu worker goi dong thoi).
 */
fun interface QaSink {
    /**
     * [candidate] la ban dich engine da sinh. [issues] khong rong; co ERROR
     * thi ban dich bi tu choi (engine tra null => giu ban goc), chi co WARN
     * thi ban dich van duoc dung nhung nen dua vao danh sach "can soat".
     */
    fun report(unit: TranslatableUnit, candidate: String, issues: List<Issue>)
}
