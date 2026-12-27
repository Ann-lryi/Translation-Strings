package com.zai.apktranslator.apk

import com.reandroid.apk.ApkModule
import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.chunk.TypeBlock
import com.reandroid.arsc.chunk.xml.ResXmlAttribute
import com.reandroid.arsc.chunk.xml.ResXmlElement
import com.reandroid.arsc.chunk.xml.ResXmlTextNode
import com.reandroid.arsc.value.AttributeType
import com.reandroid.arsc.value.Entry
import com.reandroid.arsc.value.ResValueMap
import com.reandroid.arsc.value.ValueType
import com.reandroid.xml.StyleDocument
import com.reandroid.xml.StyleText
import com.zai.apktranslator.core.EscapeMode
import com.zai.apktranslator.core.ResKind
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.log.AppLog

/**
 * Thong tin co ban cua file APK da quet.
 */
data class ApkInfo(
    val packageName: String,
    val versionName: String,
    val appLabel: String,
    val minSdk: Int,
    val sizeBytes: Long
)

/**
 * Mot vi tri chuoi trong binary XML (cac file .xml trong res/) hoac XML thuan (assets/).
 *
 * Vi tri duoc dinh danh bang: path + attrName (null = text node) + occurrence
 * (so thu tu xuat hien cua attr co cung ten / text node trong khi di theo
 * thu tu deterministic). Khi ghi lai, builder di lai dung thu tu nay nen
 * mapping giua scan va build luon khop.
 */
class XmlTextTarget(
    val path: String,
    val attrName: String?,
    val occurrence: Int,
    val original: String,
    val unitKey: String
)

/**
 * Ket qua quet mot APK. `arscAppliers` la cac ham ghi gia tri moi vao dung
 * Entry/ResValueMap (module arsc con song trong bo nho cho den khi dong goi).
 */
class ApkScanPlan(
    val info: ApkInfo,
    val units: List<TranslatableUnit>,
    val arscAppliers: Map<String, List<(String) -> Unit>>,
    val xmlTargets: Map<String, List<XmlTextTarget>>,
    val assetTargets: Map<String, List<XmlTextTarget>>,
    val stats: Map<String, Int>
) {
    val translatableCount: Int get() = units.count { it.translatable }
}

/**
 * v2.3.0 — BỘ DỰNG KẾ HOẠCH QUÉT TĂNG DẦN (tính năng 12: pipeline song song).
 *
 * Cho phép quét và dịch CHẠY ĐỒNG THỜI: producer quét arsc trước (phần lớn
 * chuỗi), gửi đi dịch ngay; trong lúc worker dịch, producer tiếp tục quét
 * từng file binary XML/assets và bổ sung vào kế hoạch. ApkWriter chỉ chạy
 * SAU khi toàn bộ quét xong nên các cấu trúc ở đây không cần khóa phức tạp —
 * chỉ [translatableCount]/[build] được gọi từ thread khác qua synchronized.
 */
class ApkScanBuilder(val info: ApkInfo) {
    private val lock = Any()

    private val unitsAll = ArrayList<TranslatableUnit>()
    val appliers = HashMap<String, MutableList<(String) -> Unit>>()
    val xmlTargets = LinkedHashMap<String, MutableList<XmlTextTarget>>()
    val assetTargets = LinkedHashMap<String, MutableList<XmlTextTarget>>()
    val stats = HashMap<String, Int>()

    /** Thêm một lô đơn vị mới quét được (thread producer). */
    fun addUnits(batch: List<TranslatableUnit>) {
        synchronized(lock) { unitsAll.addAll(batch) }
    }

    /** Số chuỗi CẦN DỊCH hiện có (an toàn gọi từ thread UI). */
    fun translatableCount(): Int =
        synchronized(lock) { unitsAll.count { it.translatable } }

    /** Ảnh chụp danh sách đơn vị hiện có (an toàn đa luồng). */
    fun unitsSnapshot(): List<TranslatableUnit> =
        synchronized(lock) { unitsAll.toList() }

    /** Chốt kế hoạch cuối cùng cho ApkWriter (gọi sau khi quét + dịch xong). */
    fun build(): ApkScanPlan = synchronized(lock) {
        ApkScanPlan(
            info = info,
            units = unitsAll.toList(),
            arscAppliers = appliers.toMap(),
            xmlTargets = xmlTargets.toMap(),
            assetTargets = assetTargets.toMap(),
            stats = stats.toMap()
        )
    }
}

/**
 * Quét toan bo chuoi co the dich trong file APK:
 *  1. resources.arsc — <string>, <string-array> (tung <item>), <plurals>
 *     (tung quantity). Chi dich config MAC DINH (qualifier rong) — cac
 *     config ngon ngu san co (-vi, -en...) giu nguyen, thiet bi tu fallback.
 *  2. Binary XML trong thu muc res/ (cac file .xml) — gia tri literal cua cac thuoc tinh
 *     "chuoi giao dien" (android:text, hint, contentDescription...) va
 *     text node. Day la cac chuoi KHONG nam trong arsc (yeu cau moi).
 *  3. XML thuan trong thu muc assets/ (cac file .xml) — text node (thu nghiem, tat mac dinh).
 *
 * Moi chuoi tro thanh 1 TranslatableUnit voi EscapeMode.PLAIN (quy uoc RAW
 * cua gia tri arsc — dung chung bo may dich v1.8.0 cua chuc nang thu muc).
 *
 * v2.3.0: [scanStreaming] phat tung LO don vi qua [onBatch] ngay khi quet
 * xong (arsc lo dau, roi tung file XML/assets) — caller dich song song
 * trong khi quet tiep. [scan] goi streaming voi batch rong va build cuoi.
 */
object ApkScanner {

    // Thuoc tinh giao dien duoc dich trong binary XML. Thu gian de khong
    // dich nham vao class name / id / resource reference.
    private val TEXT_ATTRS = setOf(
        "text", "hint", "contentDescription", "title", "summary", "subtitle",
        "textOn", "textOff", "description", "label"
    )

    fun readInfo(apkModule: ApkModule, apkFile: java.io.File): ApkInfo {
        val manifest = runCatching { apkModule.getAndroidManifest() }.getOrNull()
        return ApkInfo(
            packageName = manifest?.getPackageName()
                ?: runCatching { apkModule.getPackageName() }.getOrNull() ?: "?",
            versionName = manifest?.getVersionName() ?: "?",
            appLabel = runCatching { manifest?.getApplicationLabelString() }.getOrNull()?.take(60) ?: "?",
            minSdk = manifest?.getMinSdkVersion() ?: 24,
            sizeBytes = apkFile.length()
        )
    }

    fun scan(
        apkModule: ApkModule,
        alias: String,
        apkFile: java.io.File,
        includeBinaryXml: Boolean,
        includeAssetsXml: Boolean
    ): ApkScanPlan {
        val builder = ApkScanBuilder(readInfo(apkModule, apkFile))
        scanStreaming(apkModule, alias, apkFile, includeBinaryXml, includeAssetsXml, builder) { }
        return builder.build()
    }

    /**
     * v2.3.0 — quét TĂNG DẦN: pha arsc chạy trước và phát 1 lô (onBatch),
     * sau đó từng file binary XML/assets được quét và phát ngay lô của nó.
     * Caller nhận đơn vị để dịch song song trong khi quét vẫn đang chạy.
     * Toàn bộ dữ liệu ghi-biên-dịch (appliers/targets) nằm trong [builder].
     */
    fun scanStreaming(
        apkModule: ApkModule,
        alias: String,
        apkFile: java.io.File,
        includeBinaryXml: Boolean,
        includeAssetsXml: Boolean,
        builder: ApkScanBuilder,
        onBatch: (List<TranslatableUnit>) -> Unit
    ) {
        val units = ArrayList<TranslatableUnit>()

        val table = runCatching { apkModule.getTableBlock() }.getOrNull()
        if (table == null) {
            AppLog.w("Scan", "Không đọc được resources.arsc — bỏ qua toàn bộ chuỗi arsc")
        } else {
            collectArsc(table, alias, units, builder.appliers, builder.stats)
        }
        if (units.isNotEmpty()) {
            builder.addUnits(units)
            onBatch(units.toList())
        }

        if (includeBinaryXml) {
            val paths = ArrayList<String>()
            for (src in apkModule.getZipEntryMap().listInputSources()) {
                val name = src.alias ?: continue
                if (name.startsWith("res/") && name.endsWith(".xml")) paths.add(name)
            }
            paths.sort()
            for (path in paths) {
                val batch = ArrayList<TranslatableUnit>()
                runCatching { collectBinaryXml(apkModule, alias, path, builder.xmlTargets, batch, builder.stats) }
                    .onFailure { AppLog.e("Scan", "Lỗi quét binary XML: " + path, it) }
                if (batch.isNotEmpty()) {
                    builder.addUnits(batch)
                    onBatch(batch)
                }
            }
        }

        if (includeAssetsXml) {
            val paths = ArrayList<String>()
            for (src in apkModule.getZipEntryMap().listInputSources()) {
                val name = src.alias ?: continue
                if (name.startsWith("assets/") && name.endsWith(".xml")) paths.add(name)
            }
            paths.sort()
            for (path in paths) {
                val batch = ArrayList<TranslatableUnit>()
                runCatching { collectAssetsXml(apkModule, alias, path, builder.assetTargets, batch, builder.stats) }
                    .onFailure { AppLog.e("Scan", "Lỗi quét assets XML: " + path, it) }
                if (batch.isNotEmpty()) {
                    builder.addUnits(batch)
                    onBatch(batch)
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 1. resources.arsc
    // ------------------------------------------------------------------
    // internal: test JVM goi truc tiep voi TableBlock dung (ApkScanArscTest).
    internal fun collectArsc(
        table: TableBlock,
        alias: String,
        units: MutableList<TranslatableUnit>,
        appliers: MutableMap<String, MutableList<(String) -> Unit>>,
        stats: HashMap<String, Int>
    ) {
        // Bo qua framework (android: id=1 va cac framework da nap de resolve).
        val frameworkIds = HashSet<Int>()
        runCatching {
            for (fw in table.getFrameWorks()) {
                for (p in fw.listPackages()) frameworkIds.add(p.getId())
            }
        }

        val pkgItr = runCatching { table.getPackages() }.getOrNull() ?: return
        while (pkgItr.hasNext()) {
            val pkg = pkgItr.next()
            val pkgId = runCatching { pkg.getId() }.getOrDefault(0)
            if (pkgId == 1 || pkgId in frameworkIds) continue

            // ARSCLib 1.4.0: PackageBlock.getTypes() tra ve Iterator<ResourceType>
            // (model wrapper, khong phai chunk TypeBlock) — cast `as TypeBlock`
            // o v2.1.1 nem ClassCastException cho moi APK (phat hien qua
            // Appteka_24.0.apk, ApkScan.kt:177). Di dung API chunk:
            // getSpecTypePairs() -> getTypeBlocks() -> TypeBlock that.
            val specItr = runCatching { pkg.getSpecTypePairs() }.getOrNull() ?: continue
            while (specItr.hasNext()) {
                val spec = specItr.next()
                val tbItr = runCatching { spec.getTypeBlocks() }.getOrNull() ?: continue
                while (tbItr.hasNext()) {
                    val tb = tbItr.next()
                    val typeName = runCatching { tb.getTypeName() }.getOrNull() ?: continue
                    val qualifiers = runCatching { tb.getQualifiers() }.getOrNull() ?: ""
                    if (qualifiers.isNotEmpty()) {
                        // Config ngon ngu khac khong dich — tranh dich de quy / trung lap
                        stats["skip_config"] = (stats["skip_config"] ?: 0) + 1
                        continue
                    }
                    when (typeName) {
                        "string" -> collectStrings(pkgId, alias, tb, units, appliers, stats)
                        "array" -> collectBags(pkgId, alias, tb, units, appliers, stats, plural = false)
                        "plurals" -> collectBags(pkgId, alias, tb, units, appliers, stats, plural = true)
                    }
                }
            }
        }
    }

    private fun collectStrings(
        pkgId: Int,
        alias: String,
        tb: TypeBlock,
        units: MutableList<TranslatableUnit>,
        appliers: MutableMap<String, MutableList<(String) -> Unit>>,
        stats: HashMap<String, Int>
    ) {
        val relPath = "apk://$alias/pkg$pkgId/values/strings.xml"
        val itr = runCatching { tb.iterator() }.getOrNull() ?: return
        while (itr.hasNext()) {
            val e = itr.next() as Entry
            if (runCatching { e.isNull() }.getOrDefault(true)) continue
            val vt = runCatching { e.getValueType() }.getOrNull() ?: continue
            if (vt != ValueType.STRING) continue
            val name = runCatching { e.getName() }.getOrNull() ?: continue

            val doc = runCatching { e.getValueAsStyleDocument() }.getOrNull()
            val styled = doc != null && runCatching { doc.hasElements() }.getOrDefault(false)
            if (styled && doc != null) {
                // Chuoi co the dinh dang (<b>, <i>...): dich tung node text,
                // giu nguyen toan bo the — roi re-encode StyleDocument.
                val texts = runCatching { doc.getStyleTexts() }.getOrNull() ?: continue
                var i = 0
                while (texts.hasNext()) {
                    val st = texts.next() as StyleText
                    val t = runCatching { st.getText() }.getOrNull() ?: continue
                    if (!t.hasLetters()) continue
                    val unit = unitOf(relPath, ResKind.STRING, "$name#style$i", t)
                    units.add(unit)
                    val d = doc
                    appliers.getOrPut(unit.checkpointKey) { ArrayList() }.add { v ->
                        runCatching {
                            st.setText(v)
                            e.setValueAsString(d)
                        }
                    }
                    i++
                }
                stats["styled"] = (stats["styled"] ?: 0) + 1
            } else {
                val text = runCatching { e.getValueAsString() }.getOrNull() ?: continue
                if (!text.hasLetters()) continue
                val unit = unitOf(relPath, ResKind.STRING, name, text)
                units.add(unit)
                appliers.getOrPut(unit.checkpointKey) { ArrayList() }.add { v ->
                    runCatching { e.setValueAsString(v) }
                }
            }
            stats["strings"] = (stats["strings"] ?: 0) + 1
        }
    }

    private fun collectBags(
        pkgId: Int,
        alias: String,
        tb: TypeBlock,
        units: MutableList<TranslatableUnit>,
        appliers: MutableMap<String, MutableList<(String) -> Unit>>,
        stats: HashMap<String, Int>,
        plural: Boolean
    ) {
        val relPath =
            if (plural) "apk://$alias/pkg$pkgId/values/plurals.xml"
            else "apk://$alias/pkg$pkgId/values/arrays.xml"
        val itr = runCatching { tb.iterator() }.getOrNull() ?: return
        while (itr.hasNext()) {
            val e = itr.next() as Entry
            if (runCatching { e.isNull() }.getOrDefault(true)) continue
            if (runCatching { e.isScalar() }.getOrDefault(true)) continue
            val bag = runCatching { e.getResTableMapEntry() }.getOrNull() ?: continue
            val maps = runCatching { bag.listResValueMap() }.getOrNull() ?: continue
            val name = runCatching { e.getName() }.getOrNull() ?: continue

            for (m in maps) {
                val vt = runCatching { m.getValueType() }.getOrNull() ?: continue
                if (vt != ValueType.STRING) continue
                val text = runCatching { m.getValueAsString() }.getOrNull() ?: continue
                if (!text.hasLetters()) continue
                val label = if (plural) {
                    runCatching {
                        m.getAttributeType()?.getName()
                            ?: AttributeType.valueOf(m.getNameId()).getName()
                    }.getOrNull() ?: "q" + runCatching { m.getNameId() }.getOrDefault(-1)
                } else {
                    val idx = runCatching { m.getArrayIndex() }.getOrDefault(-1)
                    if (idx >= 0) "[$idx]" else "#item"
                }
                val unit = unitOf(
                    relPath,
                    if (plural) ResKind.PLURAL_ITEM else ResKind.ARRAY_ITEM,
                    "$name$label",
                    text
                )
                units.add(unit)
                appliers.getOrPut(unit.checkpointKey) { ArrayList() }.add { v ->
                    runCatching { m.setValueAsString(v) }
                }
                stats[if (plural) "plurals" else "arrays"] =
                    (stats[if (plural) "plurals" else "arrays"] ?: 0) + 1
            }
        }
    }

    // ------------------------------------------------------------------
    // 2. Binary XML trong res/ (cac file .xml) — chuoi NGOAI arsc
    // ------------------------------------------------------------------
    private fun collectBinaryXml(
        apkModule: ApkModule,
        alias: String,
        path: String,
        xmlTargets: MutableMap<String, MutableList<XmlTextTarget>>,
        units: MutableList<TranslatableUnit>,
        stats: HashMap<String, Int>
    ) {
        val doc = runCatching { apkModule.loadResXmlDocument(path) }.getOrNull() ?: run {
            AppLog.w("Scan", "Không đọc được binary XML: " + path)
            return
        }
        val relPath = "apk://$alias/$path"
        val list = xmlTargets.getOrPut(path) { ArrayList() }
        val attrOcc = HashMap<String, Int>()
        var textOcc = 0

        val elItr = doc.recursiveElements()
        while (elItr.hasNext()) {
            val el = elItr.next() as ResXmlElement
            val aItr = el.getAttributes()
            while (aItr.hasNext()) {
                val attr = aItr.next() as ResXmlAttribute
                val vt = runCatching { attr.getValueType() }.getOrNull() ?: continue
                if (vt != ValueType.STRING) continue
                val an = runCatching { attr.getName() }.getOrNull() ?: continue
                if (an !in TEXT_ATTRS) continue
                val text = runCatching { attr.getValueAsString() }.getOrNull() ?: continue
                if (!text.hasLetters()) continue
                val occ = attrOcc.getOrDefault(an, 0)
                attrOcc[an] = occ + 1
                val unit = unitOf(relPath, ResKind.STRING, an, text)
                units.add(unit)
                list.add(XmlTextTarget(path, an, occ, text, unit.checkpointKey))
                stats["xml"] = (stats["xml"] ?: 0) + 1
            }
            if (runCatching { el.hasText() }.getOrDefault(false)) {
                val tItr = el.getTexts()
                while (tItr.hasNext()) {
                    val tn = tItr.next() as ResXmlTextNode
                    if (runCatching { tn.isIndent() }.getOrDefault(false)) continue
                    val t = runCatching { tn.getText() }.getOrNull() ?: continue
                    if (t.isBlank() || !t.hasLetters()) continue
                    val occ = textOcc++
                    val unit = unitOf(relPath, ResKind.STRING, "#text", t)
                    units.add(unit)
                    list.add(XmlTextTarget(path, null, occ, t, unit.checkpointKey))
                    stats["xml"] = (stats["xml"] ?: 0) + 1
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 3. XML thuan trong thu muc assets/ (cac file .xml)
    // ------------------------------------------------------------------
    private fun collectAssetsXml(
        apkModule: ApkModule,
        alias: String,
        path: String,
        assetTargets: MutableMap<String, MutableList<XmlTextTarget>>,
        units: MutableList<TranslatableUnit>,
        stats: HashMap<String, Int>
    ) {
        val src = apkModule.getZipEntryMap().getInputSource(path) ?: return
        val bytes = runCatching { src.openStream().use { it.readBytes() } }.getOrNull() ?: return
        val content = String(bytes, Charsets.UTF_8)
        // Bo qua tep co comment/CDATA — tranh bien doi byte lech quy tac
        if (content.contains("<![CDATA[") || content.contains("<!--")) {
            stats["assets_skip"] = (stats["assets_skip"] ?: 0) + 1
            return
        }
        val runs = ApkTextRuns.find(content)
        val relPath = "apk://$alias/$path"
        val list = assetTargets.getOrPut(path) { ArrayList() }
        for ((idx, run) in runs.withIndex()) {
            val raw = content.substring(run[0], run[1])
            val text = ApkTextRuns.unescape(raw)
            if (!text.hasLetters()) continue
            val unit = unitOf(relPath, ResKind.STRING, "#text", text)
            units.add(unit)
            list.add(XmlTextTarget(path, null, idx, text, unit.checkpointKey))
            stats["assets"] = (stats["assets"] ?: 0) + 1
        }
    }

    private fun unitOf(
        fileRelPath: String,
        kind: ResKind,
        name: String,
        body: String
    ): TranslatableUnit = TranslatableUnit(
        fileRelPath = fileRelPath,
        kind = kind,
        name = name,
        qualifier = "",
        bodyStart = 0,
        bodyEnd = body.length,
        originalBody = body,
        translatable = true,
        formatted = null,
        // Quy uoc RAW cua gia tri arsc/binary XML — bo may dich khong escape
        // quote, khong nhan doi % (quy uoc da khoa vao pipeline v1.8.0).
        escapeMode = EscapeMode.PLAIN
    )
}
