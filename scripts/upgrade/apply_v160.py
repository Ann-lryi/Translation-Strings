#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Ap CAC PATCH CON LAI cua v1.6.0 len ban v1.5.0/id-cua-nhanh upgrade:
  - UiGlossary.kt:        D8 (camelCase) + D9 (PAIR_FIX \b…\b) + D10 (lookup theo ngon ngu)
  - TranslationActivity:  noi mat na dung chung + tu dien nguoi dung + bao cao QA
  - README.md:            phan v1.6.0
  - build.gradle.kts / MlKitTranslator: da ap tren nhanh — script se tu SKIP.

Cach chay (tai goc repo):
    python3 scripts/upgrade/apply_v160.py            # REPO mac dinh = '.'
    REPO=/du/dan/repo python3 scripts/upgrade/apply_v160.py

Script IDEMPOTENT: patch da ap se duoc skip; patch khong tim thay se bao LOI.
Sau khi chay: chay `./gradlew testDebugUnitTest` de xac minh 52 test xanh,
roi bo 2 dong @Ignore trong Phase1RegressionTest (d8/d9) de day du 17 test D.
"""
import os
import sys

REPO = os.environ.get("REPO", ".")
FAIL = []


def rep(rel, old, new):
    p = os.path.join(REPO, rel)
    with open(p, encoding="utf-8") as f:
        s = f.read()
    if old in s:
        s = s.replace(old, new, 1)
        with open(p, "w", encoding="utf-8", newline="\n") as f:
            f.write(s)
        print("ok:", rel)
    elif new in s:
        print("skip (da ap):", rel)
    else:
        FAIL.append((rel, old[:60]))


# ============ build.gradle.kts (da ap tren nhanh — se skip) ============
rep('app/build.gradle.kts', '''        versionCode = 7
        versionName = "1.5.0"''', '''        versionCode = 8
        versionName = "1.6.0"''')

rep('app/build.gradle.kts', '''    implementation("com.google.mlkit:translate:17.0.3")
}''', '''    implementation("com.google.mlkit:translate:17.0.3")

    // v1.6.0: unit test chay tren JVM (khong can thiet bi/emulator) — logic
    // dich/escape aapt/cong QA duoc khoa bang 52 test trong CI
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
}''')

# ============ MlKitTranslator.kt (da ap tren nhanh — se skip) ============
rep('app/src/main/java/com/zai/apktranslator/translate/MlKitTranslator.kt', '''class MlKitTranslator(
    private val sourceLang: String,
    private val targetLang: String = TranslateLanguage.VIETNAMESE
) : Closeable {''', '''class MlKitTranslator(
    // v1.6.0: override val de implement TextTranslator — engine chi phu thuoc
    // giao dien, test duoc tren JVM voi FakeTranslator (Phase 0)
    override val sourceLang: String,
    private val targetLang: String = TranslateLanguage.VIETNAMESE
) : TextTranslator {''')

rep('app/src/main/java/com/zai/apktranslator/translate/MlKitTranslator.kt', '''    suspend fun translate(text: String): String? = withContext(Dispatchers.IO) {''',
'''    override suspend fun translate(text: String): String? = withContext(Dispatchers.IO) {''')

# ============ UiGlossary.kt (D8 + D9 + D10) ============
U = 'app/src/main/java/com/zai/apktranslator/translate/UiGlossary.kt'

rep(U, '''    // Thuat ngu dich sai pho bien: tu khoa trong ban goc -> (loi dich, ket qua chuan)
    private val PAIR_FIXES = listOf(
        Triple("settings", Regex("(?i)\\\\bthiết (?:lập|đặt)\\\\b"), "cài đặt"),
        Triple("storage", Regex("(?i)\\\\bkho lưu trữ\\\\b"), "bộ nhớ"),
        Triple("network", Regex("(?i)\\\\bmạng lưới\\\\b"), "mạng"),
        Triple("search", Regex("(?i)\\\\btra cứu\\\\b"), "tìm kiếm"),
        Triple("privacy", Regex("(?i)\\\\bsự riêng tư\\\\b"), "quyền riêng tư"),
        Triple("profile", Regex("(?i)\\\\bhồ sơ(?: cá nhân)?\\\\b"), "trang cá nhân"),
        Triple("download", Regex("(?i)\\\\btải về\\\\b"), "tải xuống"),
        Triple("password", Regex("(?i)\\\\bmật mã\\\\b"), "mật khẩu"),
        Triple("email", Regex("(?i)\\\\bthư điện tử\\\\b"), "email"),
        Triple("update", Regex("(?i)\\\\bnâng cấp\\\\b"), "cập nhật"),
        Triple("internet", Regex("(?i)\\\\bmạng internet\\\\b"), "Internet"),
        Triple("delete", Regex("(?i)\\\\bloại bỏ\\\\b"), "xóa")
    )''', '''    // Thuat ngu dich sai pho bien: tu khoa trong ban goc -> (loi dich, ket qua chuan)
    // v1.6.0 — sua loi D9: tu khoa la regex \\b…\\b thay cho chuoi con — truoc
    // day "Research tools" (chua "search") cung kich hoat quy tac "search"
    // lam dich sai "tra cứu" thanh "tìm kiếm".
    private val PAIR_FIXES = listOf(
        Triple(Regex("(?i)\\\\bsettings?\\\\b"), Regex("(?i)\\\\bthiết (?:lập|đặt)\\\\b"), "cài đặt"),
        Triple(Regex("(?i)\\\\bstorage\\\\b"), Regex("(?i)\\\\bkho lưu trữ\\\\b"), "bộ nhớ"),
        Triple(Regex("(?i)\\\\bnetworks?\\\\b"), Regex("(?i)\\\\bmạng lưới\\\\b"), "mạng"),
        Triple(Regex("(?i)\\\\bsearch(?:es|ing)?\\\\b"), Regex("(?i)\\\\btra cứu\\\\b"), "tìm kiếm"),
        Triple(Regex("(?i)\\\\bprivacy\\\\b"), Regex("(?i)\\\\bsự riêng tư\\\\b"), "quyền riêng tư"),
        Triple(Regex("(?i)\\\\bprofile\\\\b"), Regex("(?i)\\\\bhồ sơ(?: cá nhân)?\\\\b"), "trang cá nhân"),
        Triple(Regex("(?i)\\\\bdownload\\\\b"), Regex("(?i)\\\\btải về\\\\b"), "tải xuống"),
        Triple(Regex("(?i)\\\\bpassword\\\\b"), Regex("(?i)\\\\bmật mã\\\\b"), "mật khẩu"),
        Triple(Regex("(?i)\\\\bemail\\\\b"), Regex("(?i)\\\\bthư điện tử\\\\b"), "email"),
        Triple(Regex("(?i)\\\\bupdate\\\\b"), Regex("(?i)\\\\bnâng cấp\\\\b"), "cập nhật"),
        Triple(Regex("(?i)\\\\binternet\\\\b"), Regex("(?i)\\\\bmạng internet\\\\b"), "Internet"),
        Triple(Regex("(?i)\\\\bdelete\\\\b"), Regex("(?i)\\\\bloại bỏ\\\\b"), "xóa")
    )''')

rep(U, '''    /**
     * Tra ket qua chuan neu [core] la 1 nhan UI co trong tu dien (da xu ly
     * dau cau cuoi + kieu viet hoa). Tra ve null neu khong co trong tu dien.
     */
    fun lookup(core: String): String? {''', '''    /**
     * Tra ket qua chuan neu [core] la 1 nhan UI co trong tu dien (da xu ly
     * dau cau cuoi + kieu viet hoa). Tra ve null neu khong co trong tu dien.
     *
     * v1.6.0 — sua loi D10: tu dien phan theo NGON NGU NGUON. Truoc day key
     * tieng Anh (Gift, Tip, Note...) ap dung cho moi nguon — trong tieng Duc
     * "Gift" la chat doc, dich nham "Quà tặng". Nay:
     *  - "en"  -> chi TERMS (key tieng Anh)
     *  - "zh"  -> chi ZH_TERMS (key Trung, sau khi Phan the -> Gian the)
     *  - null  -> ca hai (tuong thich nguoi goi cu)
     *  - khac  -> khong tra gi (de bo dich xu ly theo ngon ngu do)
     */
    fun lookup(core: String, sourceLang: String? = null): String? {''')

rep(U, '''        val key = stem.lowercase().replace('\\u2019', '\\'')
        val value = TERMS[key] ?: ZH_TERMS[stem] ?: return null
        return applyCase(inner, value + punct)
    }''', '''        val key = stem.lowercase().replace('\\u2019', '\\'')
        val value = when (sourceLang) {
            "en" -> TERMS[key]
            "zh" -> ZH_TERMS[stem]
            null -> TERMS[key] ?: ZH_TERMS[stem]
            else -> null
        } ?: return null
        return applyCase(inner, value + punct)
    }''')

rep(U, '''    /**
     * Lam mem ket qua dich ML Kit: chuan hoa dau cau, khoang trang, thuat
     * ngu va kieu viet hoa theo ban goc.
     */
    fun polish(source: String, translated: String): String {
        var out = translated.trim()
        if (out.isEmpty() || out == "null") return translated

        // 1. Sua thuat ngu pho bien dua vao tu khoa trong ban goc
        val lower = source.lowercase()
        for ((kw, wrong, fixed) in PAIR_FIXES) {
            if (lower.contains(kw)) out = wrong.replace(out) { mm -> preserveCase(mm.value, fixed) }
        }''', '''    /**
     * Lam mem ket qua dich ML Kit: chuan hoa dau cau, khoang trang, thuat
     * ngu va kieu viet hoa theo ban goc.
     *
     * v1.6.0: [englishSource] — nhom quy tac PAIR_FIXES dua tren tu khoa
     * tieng Anh chi ap dung khi nguon la tieng Anh (D10); tu khoa la regex
     * \\b…\\b thay cho chuoi con (D9).
     */
    fun polish(source: String, translated: String, englishSource: Boolean = true): String {
        var out = translated.trim()
        if (out.isEmpty() || out == "null") return translated

        // 1. Sua thuat ngu pho bien dua vao tu khoa trong ban goc
        if (englishSource) {
            for ((kw, wrong, fixed) in PAIR_FIXES) {
                if (kw.containsMatchIn(source)) out = wrong.replace(out) { mm -> preserveCase(mm.value, fixed) }
            }
        }''')

rep(U, '''        // Ban goc IN HOA -> ket qua IN HOA (tieu de muc trong app)
        if (letters >= 2 && source == source.uppercase()) return out.uppercase()
        // Ban goc viet thuong -> viet thuong tu dau (tranh ten rieng / viet tat)
        val srcFirst = source.firstOrNull { it.isLetter() }
        if (srcFirst != null && srcFirst.isLowerCase()) {
            val wm = Regex("\\\\p{L}+").find(out) ?: return out
            val w = wm.value
            if (!w.all { it.isUpperCase() } && w.lowercase() !in PROPER_NOUNS) {
                // Kiem tra ca "dau" den khoang trang dau tien (bat ca Wi-Fi,
                // MP4, QR-Code... vi \\\\p{L} khong gom dau gach noi)
                val headEnd = out.indexOfFirst { it.isWhitespace() }
                    .let { if (it < 0) out.length else it }
                if (out.substring(0, headEnd).lowercase() !in PROPER_NOUNS) {
                    return out.replaceRange(wm.range, w.replaceFirstChar { it.lowercaseChar() })
                }
            }
        }
        return out
    }''', '''        // Ban goc IN HOA -> ket qua IN HOA (tieu de muc trong app)
        if (letters >= 2 && source == source.uppercase()) return out.uppercase()
        // Ban goc viet thuong -> viet thuong tu dau (tranh ten rieng / viet tat)
        // v1.6.0 — sua loi D8: khong viet thuong tu dau khi tu dau cua BAN GOC
        // la dang camelCase (iPhone, eBay, macOS...) — truoc day "iPhone
        // settings" ra "cài đặt iPhone" voi "c" thuong.
        val trimmed = source.trimStart()
        val first = trimmed.firstOrNull() ?: return out
        if (!first.isLowerCase()) return out
        val firstWord = trimmed.takeWhile { !it.isWhitespace() }
        if (firstWord.drop(1).any { it.isUpperCase() }) return out
        val wm = Regex("\\\\p{L}+").find(out) ?: return out
        val w = wm.value
        if (!w.all { it.isUpperCase() } && w.lowercase() !in PROPER_NOUNS) {
            // Kiem tra ca "dau" den khoang trang dau tien (bat ca Wi-Fi,
            // MP4, QR-Code... vi \\\\p{L} khong gom dau gach noi)
            val headEnd = out.indexOfFirst { it.isWhitespace() }
                .let { if (it < 0) out.length else it }
            if (out.substring(0, headEnd).lowercase() !in PROPER_NOUNS) {
                return out.replaceRange(wm.range, w.replaceFirstChar { it.lowercaseChar() })
            }
        }
        return out
    }''')

# ============ TranslationActivity.kt (noi mat na / tu dien / QA) ============
A = 'app/src/main/java/com/zai/apktranslator/TranslationActivity.kt'

rep(A, '''import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView''', '''import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView''')

rep(A, '''import com.zai.apktranslator.store.CheckpointStore
import com.zai.apktranslator.translate.MlKitTranslator
import com.zai.apktranslator.translate.TranslationEngine
import com.zai.apktranslator.ui.LogAdapter
import com.zai.apktranslator.ui.LogEntry''', '''import com.zai.apktranslator.store.CheckpointStore
import com.zai.apktranslator.translate.MaskPolicy
import com.zai.apktranslator.translate.MaskStyle
import com.zai.apktranslator.translate.MlKitTranslator
import com.zai.apktranslator.translate.TranslationEngine
import com.zai.apktranslator.translate.UserGlossary
import com.zai.apktranslator.qa.QaReport
import com.zai.apktranslator.ui.LogAdapter
import com.zai.apktranslator.ui.LogEntry''')

rep(A, '''    private var files: List<Pair<ResFile, List<TranslatableUnit>>> = emptyList()''',
'''    private var files: List<Pair<ResFile, List<TranslatableUnit>>> = emptyList()

    // v1.6.0 — che do mat na: MOT doi tuong dung chung cho moi worker de cau
    // dao (MaskHealth) dem chung. Kieu BRACE thu truoc, BRACKET_HASH thu sau;
    // ca hai hong thi roi ve cat doan nhu cu (khong bao gio chan quy trinh).
    private val sharedMaskPolicy = MaskPolicy(listOf(MaskStyle.BRACE, MaskStyle.BRACKET_HASH))

    // Tu dien thuat ngu nguoi dung: tep "user_glossary.tsv" dat TRONG thu muc
    // nguoi dung chon (cung cap voi values/). Khong co tep thi bo qua.
    @Volatile private var userGlossary: UserGlossary? = null

    // Bao cao QA cua luot dich hien tai (tao moi trong runTranslation)
    @Volatile private var qaReport: QaReport? = null''')

rep(A, '''        scanTotal.set(0)
        totalUnits = files.sumOf { it.second.count { u -> u.translatable } }
        progressBar.isIndeterminate = false
        progressBar.max = 100

        runTranslation()
    }''', '''        scanTotal.set(0)
        totalUnits = files.sumOf { it.second.count { u -> u.translatable } }
        progressBar.isIndeterminate = false
        progressBar.max = 100

        // v1.6.0: nap tu dien nguoi dung (neu co user_glossary.tsv trong thu
        // muc nguoi dung chon). Loi cu phap tung dong khong lam hong dich
        // — chi ghi vao warnings (xem log).
        userGlossary = loadUserGlossary()
        userGlossary?.let { ug ->
            if (ug.warnings.isNotEmpty()) {
                pendingLogs.add(
                    LogEntry(
                        "•",
                        "user_glossary.tsv: " + ug.warnings.take(3).joinToString("; "),
                        true
                    )
                )
            }
        }

        runTranslation()
    }

    /**
     * Tim tep "user_glossary.tsv" ngay trong thu muc nguoi dung chon (root
     * cua treeUri), doc van ban va parse. Khong co tep -> null.
     */
    private fun loadUserGlossary(): UserGlossary? {
        val uri = treeUri ?: return null
        return runCatching {
            val cr = contentResolver
            val rootDoc = DocumentsContract.buildDocumentUriUsingTree(
                uri, DocumentsContract.getTreeDocumentId(uri)
            )
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                rootDoc, DocumentsContract.getDocumentId(rootDoc)
            )
            var text: String? = null
            cr.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    if ("user_glossary.tsv".equals(c.getString(1), ignoreCase = true)) {
                        val doc = DocumentsContract.buildDocumentUriUsingTree(rootDoc, c.getString(0))
                        text = cr.openInputStream(doc)?.use { ins ->
                            ins.bufferedReader(Charsets.UTF_8).readText()
                        }
                        break
                    }
                }
            }
            text?.let { UserGlossary.parse(it) }
        }.getOrNull()
    }''')

rep(A, '''        watchdogLastDone.set(0)
        watchdogLastChangeAt = startTime
        watchdogFired = false

        val jobs = ArrayList<TranslatableUnit>()''', '''        watchdogLastDone.set(0)
        watchdogLastChangeAt = startTime
        watchdogFired = false

        // v1.6.0: bao cao QA moi cho moi luot dich (cong QA nam trong engine:
        // co ERROR thi ban dich bi tu choi — giu ban goc — va ghi vao bao cao)
        val report = QaReport()
        qaReport = report

        val jobs = ArrayList<TranslatableUnit>()''')

rep(A, '''                launch(Dispatchers.IO) {
                    // Moi worker mot client ML Kit rieng de an toan thread
                    val translator = MlKitTranslator(sourceLang)
                    val engine = TranslationEngine(translator, sourceLang)
                    try {
                        for (u in chan) {''', '''                launch(Dispatchers.IO) {
                    // Moi worker mot client ML Kit rieng de an toan thread
                    val translator = MlKitTranslator(sourceLang)
                    // v1.6.0: engine dung TextTranslator + mat na chung + tu
                    // dien nguoi dung + cong QA chung
                    val engine = TranslationEngine(
                        translator,
                        maskPolicy = sharedMaskPolicy,
                        userGlossary = userGlossary,
                        qaSink = report
                    )
                    try {
                        for (u in chan) {''')

rep(A, '''                repeat(WORKERS) {
                    launch(Dispatchers.IO) {
                        val translator = MlKitTranslator(sourceLang)
                        val engine = TranslationEngine(translator, sourceLang)
                        try {
                            for (u in chan2) {''', '''                repeat(WORKERS) {
                    launch(Dispatchers.IO) {
                        val translator = MlKitTranslator(sourceLang)
                        val engine = TranslationEngine(
                            translator,
                            maskPolicy = sharedMaskPolicy,
                            userGlossary = userGlossary,
                            qaSink = report
                        )
                        try {
                            for (u in chan2) {''')

rep(A, '''        withContext(Dispatchers.IO) { checkpoint.flush() }
        currentPreview = ""
        refreshProgressUi()
        drainLogs()''', '''        withContext(Dispatchers.IO) { checkpoint.flush() }

        // v1.6.0: xuat bao cao QA (qa-report.tsv) neu co chuoi can soat /
        // bi tu choi, de soat bang Excel/Sheets va chinh sua nhap lai.
        if (report.all().isNotEmpty()) {
            val rej = report.rejected().size
            val top = report.summary().take(4).joinToString(", ") { "${it.first}:${it.second}" }
            val f = runCatching { Exporter.writeLocal(this, "qa-report.tsv", report.toTsv()) }.getOrNull()
            pendingLogs.add(
                LogEntry(
                    "•",
                    "QA: ${report.all().size} chuoi (${rej} TU_CHOI) $top" +
                        (f?.let { " → ${it.absolutePath}" } ?: ""),
                    true
                )
            )
        }

        currentPreview = ""
        refreshProgressUi()
        drainLogs()''')

# ============ README.md (phan v1.6.0) ============
p = os.path.join(REPO, 'README.md')
with open(p, encoding="utf-8") as f:
    s = f.read()

o1 = """- **Miễn phí 100%** — không cần API key, không tốn tiền.
- **Dịch offline** — chỉ cần mạng **một lần duy nhất** để tải mô hình (~30MB/ngôn ngữ), sau đó dịch không cần mạng, nhanh và ổn định.
- **An toàn aapt** — ứng dụng chỉ thay phần văn bản cần dịch, mọi ký tự kỹ thuật được giữ nguyên tuyệt đối, đảm bảo **đóng gói APK không lỗi**."""
n1 = """- **Miễn phí 100%** — không cần API key, không tốn tiền.
- **Dịch offline** — chỉ cần mạng **một lần duy nhất** để tải mô hình (~30MB/ngôn ngữ), sau đó dịch không cần mạng, nhanh và ổn định; thiết bị thiếu Google Play Services tự chuyển sang **từ điển ngoại tuyến** (mới v1.5.0).
- **An toàn aapt** — ứng dụng chỉ thay phần văn bản cần dịch, mọi ký tự kỹ thuật được giữ nguyên tuyệt đối, đảm bảo **đóng gói APK không lỗi**.
- **Có cổng chất lượng** — **52 unit test chạy trong CI trước khi build**; mỗi bản dịch còn được kiểm tra **cổng QA bất biến** ngay trong engine: vi phạm placeholder/thẻ/entity/XML thì **tự giữ bản gốc**, không bao giờ xuất bản dịch làm hỏng APK (mới v1.6.0)."""
if o1 in s:
    s = s.replace(o1, n1, 1); print("ok: README intro")
elif n1 in s:
    print("skip: README intro")
else:
    FAIL.append(("README", "intro"))

o2 = """## 4. Tính năng

- **Sửa lỗi “toàn tiếng Trung” + cải tiến AI cho tiếng Trung (mới v1.4.0)**"""
n2 = """## 4. Tính năng

- **Dịch cả câu bằng mặt nạ + cổng QA + 52 test CI (mới v1.6.0)**: bản nâng cấp chất lượng lớn dựa trên kế hoạch kiểm chứng độc lập (17 lỗi D1–D17 tái hiện được bằng thực thi):
  - **Dịch nguyên câu bằng mặt nạ**: trước đây câu bị cắt tại *mọi* placeholder/thẻ nên máy dịch chỉ thấy từng mảnh (`Page %d of %d` → máy chỉ nhận từ `of`!). Nay mỗi token được thay bằng mặt nạ `{0}`, `{1}`... và **cả câu** được gửi đi, kết quả được xác thực (mỗi mặt nạ đúng 1 lần, không sót ký tự lạ) rồi khôi phục nguyên văn; hỏng thì tự thử kiểu mặt nạ khác rồi rơi về cắt đoạn như cũ; **cầu dao tự tắt** khi tỉ lệ hỏng quá 30%.
  - **17 lỗi kỹ thuật được sửa**: chuỗi Hán/Nhật/Thái/Hindi ngắn không còn bị "giữ nguyên" nhầm; nhãn IN HOA có trong từ điển được dịch (`CANCEL` → `HỦY`); khoảng trắng tự thêm quanh placeholder cho nguồn không dấu cách (`已选择%d项` → `Đã chọn %d mục`); thẻ tự đóng `<string name="x" />` không còn "nuốt" chuỗi kế tiếp; chuỗi trong `<!-- comment -->` không bị đưa vào dịch; **CDATA giữ nguyên** (không còn bị escape thành `&lt;![CDATA[`); `%` chỉ nhân đôi với chuỗi định dạng thật (`50% off` không còn hiện `%%`); camelCase (iPhone) không bị viết thường; thuật ngữ khớp theo ranh giới từ ("Research tools" không còn kích hoạt quy tắc "search"); từ điển UI phân theo ngôn ngữ nguồn ("Gift" tiếng Đức không còn dịch nhầm "Quà tặng"); **email giữ nguyên**; nháy kép bọc `"Hello "` giữ cú pháp gốc; nhiều placeholder luôn chuyển chuẩn định vị `%1$s %2$d`; nguồn Pháp/Bồ/Tây/Ý không còn bị nhầm là tiếng Việt; ký tự `&` do máy dịch sinh ra tự escape thành `&amp;`; kết quả lỗi không được lưu tiến độ (v1.4.0); **khóa tiến độ có phiên bản pipeline** — sau nâng cấp, bản dịch lỗi cũ tự được dịch lại.
  - **Cổng QA trong engine**: 25+ kiểm tra bất biến (placeholder/thẻ/entity/escape/URL/email/@ref/apostrophe/XML/NFC...) — bản dịch vi phạm mức ERROR bị **từ chối tự động** (giữ bản gốc, APK vẫn build được), mức WARN ghi vào báo cáo.
  - **Báo cáo soát `qa-report.tsv`**: sau mỗi lượt dịch, các chuỗi nghi vấn được xuất kèm mã lỗi và bản dịch đề xuất để soát bằng Excel/Sheets.
  - **Từ điển người dùng**: đặt tệp `user_glossary.tsv` (cú pháp `nguồn<TAB>dịch<TAB>cờ`, cờ `dnt`/`cs`/`name=regex`) vào thư mục `values/` đang dịch — thuật ngữ/tên riêng của bạn luôn thắng từ điển có sẵn và được tiêm qua mặt nạ nên máy dịch không thể làm hỏng.
  - **52 unit test chạy trong CI trước khi build APK**: hồi quy 17 lỗi D1–D17, 13 test mặt nạ, cổng QA, MaskLab, kho bất biến 29 chuỗi × 3 chế độ, vòng đọc→dịch→ghép tệp thật; test đỏ = không phát hành.
- **Sửa lỗi “toàn tiếng Trung” + cải tiến AI cho tiếng Trung (mới v1.4.0)**"""
if o2 in s:
    s = s.replace(o2, n2, 1); print("ok: README features")
elif n2 in s:
    print("skip: README features")
else:
    FAIL.append(("README", "features"))

with open(p, "w", encoding="utf-8", newline="\n") as f:
    f.write(s)

print()
if FAIL:
    print("FAILED:")
    for f in FAIL:
        print("  -", f[0], "|", f[1].replace("\n", " ")[:80])
    sys.exit(1)
print("ALL PATCHES OK")
