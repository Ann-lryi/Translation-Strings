package com.zai.apktranslator.core

/**
 * Parser "raw text" cho tep tai nguyen Android.
 *
 * Khong dung XML DOM vi DOM se giai ma entity (&amp; ...) va lam mat cac ky tu
 * escape. Thay vao do: quet bang regex tren van ban thuan, ghi lai vi tri bat
 * dau / ket thuc cua THAN moi tag de sau nay chi thay the dung doan do.
 * Nho vay moi thu ben ngoai than tag giu nguyen 100%.
 *
 * v1.8.0 — tu phat hien QUY UOC ESCAPE cua tep (EscapeMode) dua tren ti le
 * cac than co backslash:
 *  - ti le >= 2%  -> AAPT  (tep kieu aapt/apktool: \' \" \n rong rai)
 *  - ti le < 2%   -> PLAIN (tep xuat tho tu NP Manager/arsc: dau nhay RAW)
 * File that cua nguoi dung: 3/9306 than co escape = 0.03% -> PLAIN. Nho vay
 * ban dich KHONG con them \"/\' vao tep xuat — dung quy uoc cua tep nguon.
 */
object ResParser {

    // Moi mau chap nhan the tu dong dong (<string name="x" />): khi do nhom
    // than (group 2) la null va bo qua. Regex CU (<string\s([^>]*)>) nuot luon
    // chuoi KE TIEP vao than (loi D5: tep that co the co the rong "<string
    // name="empty" />" — cu coi moi thu sau no la than cua "empty").
    private val stringRegex =
        Regex("<string(\\s[^>]*?)?(?:/>|>(.*?)</string>)", RegexOption.DOT_MATCHES_ALL)
    private val stringArrayRegex =
        Regex("<string-array(\\s[^>]*?)?(?:/>|>(.*?)</string-array>)", RegexOption.DOT_MATCHES_ALL)
    private val pluralsRegex =
        Regex("<plurals(\\s[^>]*?)?(?:/>|>(.*?)</plurals>)", RegexOption.DOT_MATCHES_ALL)
    private val itemRegex =
        Regex("<item(\\s[^>]*?)?(?:/>|>(.*?)</item>)", RegexOption.DOT_MATCHES_ALL)
    private val attrRegex =
        Regex("([\\w:.-]+)\\s*=\\s*\"([^\"]*)\"")
    private val commentRegex =
        Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)

    // v1.8.0: mot cap backslash bat ky trong than = dau hieu escape kieu aapt
    private val escapeSeq = Regex("\\\\.")
    private const val AAPT_RATIO_MIN_PERCENT = 2

    private fun parseAttrs(text: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (m in attrRegex.findAll(text)) map[m.groupValues[1]] = m.groupValues[2]
        return map
    }

    private fun attrBoolean(attrs: Map<String, String>, key: String, default: Boolean): Boolean {
        val v = attrs[key] ?: return default
        return !v.equals("false", ignoreCase = true)
    }

    /**
     * Thay moi <!-- comment --> bang khoang trang CUNG DO DAI de regex khong
     * nhan nham chuoi nam trong comment (loi D5: chuoi "old" trong comment
     * truoc day bi dua vao dich), ma van giu nguyen vi tri (offset) trong raw.
     */
    private fun maskComments(raw: String): String {
        if (!raw.contains("<!--")) return raw
        val sb = StringBuilder(raw)
        for (m in commentRegex.findAll(raw)) {
            for (i in m.range) sb.setCharAt(i, ' ')
        }
        return sb.toString()
    }

    fun parse(file: ResFile): List<TranslatableUnit> {
        val raw = file.rawText
        val masked = maskComments(raw)
        val units = ArrayList<TranslatableUnit>()

        // ----- <string> -----
        for (m in stringRegex.findAll(masked)) {
            val attrs = parseAttrs(m.groupValues[1])
            val name = attrs["name"] ?: continue
            val g = m.groups[2] ?: continue   // the tu dong dong: khong co than
            units.add(
                TranslatableUnit(
                    fileRelPath = file.relPath,
                    kind = ResKind.STRING,
                    name = name,
                    qualifier = "",
                    bodyStart = g.range.first,
                    bodyEnd = g.range.last + 1,
                    // body lay tu RAW THAT (masked cung do dai nen offset khop):
                    // comment nam trong than giu nguyen y nguyen
                    originalBody = raw.substring(g.range.first, g.range.last + 1),
                    translatable = attrBoolean(attrs, "translatable", true),
                    formatted = attrs["formatted"]?.let { it != "false" }
                )
            )
        }

        // ----- <string-array> ... <item> -----
        for (a in stringArrayRegex.findAll(masked)) {
            val arrAttrs = parseAttrs(a.groupValues[1])
            val arrName = arrAttrs["name"] ?: continue
            val bodyGroup = a.groups[2] ?: continue
            val offset = bodyGroup.range.first
            var idx = 0
            for (im in itemRegex.findAll(bodyGroup.value)) {
                val itemAttrs = im.groups[1]?.value?.let { parseAttrs(it) } ?: emptyMap()
                val g = im.groups[2] ?: continue
                units.add(
                    TranslatableUnit(
                        fileRelPath = file.relPath,
                        kind = ResKind.ARRAY_ITEM,
                        name = arrName,
                        qualifier = "i$idx",
                        bodyStart = offset + g.range.first,
                        bodyEnd = offset + g.range.last + 1,
                        originalBody = raw.substring(offset + g.range.first, offset + g.range.last + 1),
                        translatable = attrBoolean(itemAttrs, "translatable", true) &&
                                attrBoolean(arrAttrs, "translatable", true),
                        formatted = arrAttrs["formatted"]?.let { it != "false" }
                    )
                )
                idx++
            }
        }

        // ----- <plurals> ... <item quantity="..."> -----
        for (p in pluralsRegex.findAll(masked)) {
            val plAttrs = parseAttrs(p.groupValues[1])
            val plName = plAttrs["name"] ?: continue
            val bodyGroup = p.groups[2] ?: continue
            val offset = bodyGroup.range.first
            for (im in itemRegex.findAll(bodyGroup.value)) {
                val itemAttrs = im.groups[1]?.value?.let { parseAttrs(it) } ?: emptyMap()
                val g = im.groups[2] ?: continue
                units.add(
                    TranslatableUnit(
                        fileRelPath = file.relPath,
                        kind = ResKind.PLURAL_ITEM,
                        name = plName,
                        qualifier = itemAttrs["quantity"] ?: "",
                        bodyStart = offset + g.range.first,
                        bodyEnd = offset + g.range.last + 1,
                        originalBody = raw.substring(offset + g.range.first, offset + g.range.last + 1),
                        translatable = attrBoolean(itemAttrs, "translatable", true) &&
                                attrBoolean(plAttrs, "translatable", true),
                        formatted = plAttrs["formatted"]?.let { it != "false" }
                    )
                )
            }
        }

        // v1.8.0: phat hien quy uoc escape cua tep va gan cho tat ca don vi.
        // Mac dinh da la AAPT (field default) — chi ghi de thanh PLAIN khi tep
        // gan nhu khong dung escape (dung quy uoc xuat tho NP Manager/arsc).
        if (units.isNotEmpty()) {
            val withEsc = units.count { escapeSeq.containsMatchIn(it.originalBody) }
            if (withEsc * 100 < units.size * AAPT_RATIO_MIN_PERCENT) {
                return units.map { it.copy(escapeMode = EscapeMode.PLAIN) }
            }
        }
        return units
    }
}
