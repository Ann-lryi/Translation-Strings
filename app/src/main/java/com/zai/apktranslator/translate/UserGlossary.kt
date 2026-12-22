package com.zai.apktranslator.translate

/**
 * Tu dien thuat ngu cua nguoi dung (tep TSV), uu tien cao hon UiGlossary va
 * bo dich (Phase 3 — G3, G4: chinh xac theo ngu canh ten tai nguyen, cho
 * nguoi dung bo sung khong can sua ma).
 *
 * Moi dong:  nguon <TAB> dich [<TAB> co]
 *   - dong trong va dong bat dau bang '#' bi bo qua
 *   - co phan cach bang ';' :  cs (phan biet hoa/thuong) ; dnt (khong dich,
 *     giu nguyen) ; name=<regex> (chi ap dung khi ten tai nguyen khop regex)
 * Vi du:
 *   Facebook<TAB>Facebook<TAB>dnt
 *   post<TAB>Đăng<TAB>name=^btn_
 *   post<TAB>Bài đăng<TAB>name=^(label|title)_
 *
 * Dong sai cu phap KHONG lam hong ca tep: UserGlossary.warnings liet ke tung
 * dong loi de nguoi dung sua.
 */
class UserGlossary private constructor(
    private val entries: List<Entry>,
    val warnings: List<String>
) {

    class Entry(
        val source: String,
        val target: String,
        val caseSensitive: Boolean,
        val keep: Boolean,
        val nameRegex: Regex?
    ) {
        internal val pattern: Regex = buildPattern(source, caseSensitive)

        fun appliesTo(resName: String): Boolean =
            nameRegex == null || nameRegex.containsMatchIn(resName)

        private fun buildPattern(source: String, caseSensitive: Boolean): Regex {
            val left = if (source.isEmpty() || Spacing.isNoSpaceScript(source.first())) "" else "(?<![\\p{L}\\p{N}_])"
            val right = if (source.isEmpty() || Spacing.isNoSpaceScript(source.last())) "" else "(?![\\p{L}\\p{N}_])"
            // Kotlin IGNORE_CASE da nhan biet Unicode
            val opts = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            return Regex(left + Regex.escape(source) + right, opts)
        }
    }

    class TermMatch(val start: Int, val end: Int, val target: String)

    val size: Int get() = entries.size

    /** Tra ca nhan (doan van chi gom dung 1 thuat ngu, cho phep 1 dau cau cuoi). */
    fun lookupExact(core: String, resName: String): String? {
        val m = TRAILING.find(core)
        val punct = m?.value ?: ""
        val stem = (if (m != null) core.substring(0, m.range.first) else core).trim()
        if (stem.isEmpty()) return null
        for (e in entries) {
            if (!e.appliesTo(resName)) continue
            if (e.source.equals(stem, ignoreCase = !e.caseSensitive)) {
                return if (e.keep) core else e.target + punct
            }
        }
        return null
    }

    /** Tim thuat ngu nam trong [text]; ket qua khong chong lan, uu tien cum dai hon. */
    fun find(text: String, resName: String): List<TermMatch> {
        if (entries.isEmpty() || text.isEmpty()) return emptyList()
        val cands = ArrayList<TermMatch>()
        for (e in entries) {
            if (!e.appliesTo(resName)) continue
            for (m in e.pattern.findAll(text)) {
                val target = if (e.keep) m.value else e.target
                cands.add(TermMatch(m.range.first, m.range.last + 1, target))
            }
        }
        if (cands.isEmpty()) return emptyList()
        cands.sortWith(compareBy<TermMatch> { it.start }.thenByDescending { it.end - it.start })
        val out = ArrayList<TermMatch>()
        var lastEnd = 0
        for (c in cands) {
            if (c.start >= lastEnd) {
                out.add(c)
                lastEnd = c.end
            }
        }
        return out
    }

    companion object {
        private val TRAILING = Regex("(…|\\.{3}|[!?:;,.])$")

        val EMPTY: UserGlossary = UserGlossary(emptyList(), emptyList())

        fun parse(text: String): UserGlossary {
            val entries = ArrayList<Entry>()
            val warnings = ArrayList<String>()
            text.lineSequence().forEachIndexed { idx, raw ->
                val line = raw.trimEnd('\r')
                if (line.isBlank() || line.trimStart().startsWith("#")) return@forEachIndexed
                val no = idx + 1
                val cols = line.split('\t')
                if (cols.size < 2) {
                    warnings.add("Dòng $no: thiếu cột bản dịch")
                    return@forEachIndexed
                }
                val src = cols[0].trim()
                val tgt = cols[1].trim()
                if (src.isEmpty()) {
                    warnings.add("Dòng $no: thiếu thuật ngữ nguồn")
                    return@forEachIndexed
                }
                var cs = false
                var keep = false
                var nameRe: Regex? = null
                if (cols.size >= 3) {
                    for (flag in cols[2].split(';').map { it.trim() }.filter { it.isNotEmpty() }) {
                        when {
                            flag == "cs" -> cs = true
                            flag == "dnt" -> keep = true
                            flag.startsWith("name=") -> {
                                nameRe = runCatching { Regex(flag.removePrefix("name=")) }.getOrNull()
                                if (nameRe == null) warnings.add("Dòng $no: regex name= không hợp lệ")
                            }
                            else -> warnings.add("Dòng $no: cờ không rõ '$flag'")
                        }
                    }
                }
                if (!keep && tgt.isEmpty()) {
                    warnings.add("Dòng $no: thiếu bản dịch (dùng cờ dnt nếu muốn giữ nguyên)")
                    return@forEachIndexed
                }
                entries.add(Entry(src, tgt, cs, keep, nameRe))
            }
            entries.sortByDescending { it.source.length }
            return UserGlossary(entries, warnings)
        }
    }
}
