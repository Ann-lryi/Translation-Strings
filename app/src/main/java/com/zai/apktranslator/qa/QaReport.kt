package com.zai.apktranslator.qa

import com.zai.apktranslator.core.TranslatableUnit
import java.util.concurrent.ConcurrentLinkedQueue

/** Bo thu ket qua QA (an toan da luong) va xuat TSV de soat bang tay / Excel / Sheets. */
class QaReport : QaSink {

    class Record(
        val file: String,
        val name: String,
        val qualifier: String,
        val source: String,
        val candidate: String,
        val issues: List<Issue>
    ) {
        val rejected: Boolean get() = issues.any { it.severity == Severity.ERROR }
    }

    private val records = ConcurrentLinkedQueue<Record>()

    override fun report(unit: TranslatableUnit, candidate: String, issues: List<Issue>) {
        records.add(Record(unit.fileRelPath, unit.name, unit.qualifier, unit.originalBody, candidate, issues))
    }

    fun all(): List<Record> = records.toList()

    fun rejected(): List<Record> = records.filter { it.rejected }

    /** So lan xuat hien theo ma kiem tra, giam dan: biet nhom loi nao chiem nhieu nhat. */
    fun summary(): List<Pair<String, Int>> =
        records.flatMap { r -> r.issues.map { it.code } }
            .groupingBy { it }.eachCount()
            .toList().sortedByDescending { it.second }

    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

    /** Cot: trang_thai, tep, ten, qualifier, ma_loi, nguon, ban_dich_de_xuat (da escape \t \n \r \\). */
    fun toTsv(): String {
        val sb = StringBuilder("trang_thai\ttep\ten\tqualifier\tma_loi\tnguon\tban_dich_de_xuat\n")
        for (r in records) {
            val status = if (r.rejected) "TU_CHOI" else "CAN_SOAT"
            val codes = r.issues.joinToString(",") { it.code }
            sb.append(status).append('\t').append(esc(r.file)).append('\t').append(esc(r.name)).append('\t')
                .append(esc(r.qualifier)).append('\t').append(codes).append('\t')
                .append(esc(r.source)).append('\t')
                .append(esc(r.candidate)).append('\n')
        }
        return sb.toString()
    }
}
