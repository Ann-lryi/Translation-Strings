package com.zai.apktranslator.core

/**
 * Parser "raw text" cho tep tai nguyen Android.
 *
 * Khong dung XML DOM vi DOM se giai ma entity (&amp; ...) va lam mat cac ky tu
 * escape. Thay vao do: quet bang regex tren van ban thuan, ghi lai vi tri bat
 * dau / ket thuc cua THAN moi tag de sau nay chi thay the dung doan do.
 * Nho vay moi thu ben ngoai than tag giu nguyen 100%.
 */
object ResParser {

    private val stringRegex =
        Regex("<string\\s([^>]*)>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
    private val stringArrayRegex =
        Regex("<string-array\\s([^>]*)>(.*?)</string-array>", RegexOption.DOT_MATCHES_ALL)
    private val pluralsRegex =
        Regex("<plurals\\s([^>]*)>(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL)
    private val itemRegex =
        Regex("<item(?:\\s([^>]*))?>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
    private val attrRegex =
        Regex("([\\w:.-]+)\\s*=\\s*\"([^\"]*)\"")

    private fun parseAttrs(text: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (m in attrRegex.findAll(text)) map[m.groupValues[1]] = m.groupValues[2]
        return map
    }

    private fun attrBoolean(attrs: Map<String, String>, key: String, default: Boolean): Boolean {
        val v = attrs[key] ?: return default
        return !v.equals("false", ignoreCase = true)
    }

    fun parse(file: ResFile): List<TranslatableUnit> {
        val raw = file.rawText
        val units = ArrayList<TranslatableUnit>()

        // ----- <string> -----
        for (m in stringRegex.findAll(raw)) {
            val attrs = parseAttrs(m.groupValues[1])
            val name = attrs["name"] ?: continue
            val g = m.groups[2] ?: continue
            units.add(
                TranslatableUnit(
                    fileRelPath = file.relPath,
                    kind = ResKind.STRING,
                    name = name,
                    qualifier = "",
                    bodyStart = g.range.first,
                    bodyEnd = g.range.last + 1,
                    originalBody = g.value,
                    translatable = attrBoolean(attrs, "translatable", true),
                    formatted = attrs["formatted"]?.let { it != "false" }
                )
            )
        }

        // ----- <string-array> ... <item> -----
        for (a in stringArrayRegex.findAll(raw)) {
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
                        originalBody = g.value,
                        translatable = attrBoolean(itemAttrs, "translatable", true) &&
                                attrBoolean(arrAttrs, "translatable", true),
                        formatted = arrAttrs["formatted"]?.let { it != "false" }
                    )
                )
                idx++
            }
        }

        // ----- <plurals> ... <item quantity="..."> -----
        for (p in pluralsRegex.findAll(raw)) {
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
                        originalBody = g.value,
                        translatable = attrBoolean(itemAttrs, "translatable", true) &&
                                attrBoolean(plAttrs, "translatable", true),
                        formatted = plAttrs["formatted"]?.let { it != "false" }
                    )
                )
            }
        }

        return units
    }
}
