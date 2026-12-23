package com.zai.apktranslator.translate

import com.zai.apktranslator.core.AaptSanitizer
import com.zai.apktranslator.core.PlaceholderProtector
import com.zai.apktranslator.core.ResKind
import com.zai.apktranslator.core.TranslatableUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Kieu "mat na" thay token (placeholder, the HTML, tham chieu, thuat ngu)
 * khi gui CA CAU cho bo dich, thay vi cat cau thanh nhieu manh (nguyen nhan
 * goc R1: bo dich chi thay "of" trong "Page %d of %d" nen dich rat rac).
 *
 * Chi dung ky tu ma AaptSanitizer khong bien doi. Kieu nao song sot tot nhat
 * tren ML Kit phai do bang thuc nghiem (MaskLab) — khong duoc gia dinh.
 * Kieu nao hong thi roi ve kieu ke tiep roi ve cat doan nhu cu.
 */
enum class MaskStyle(val render: (Int) -> String, pattern: String, val strayChars: String) {
    BRACE(
        { "{$it}" },
        "[{\uFF5B]\\s*(\\d{1,2})\\s*[}\uFF5D]",
        "{}\uFF5B\uFF5D"
    ),
    BRACKET_HASH(
        { "[#$it]" },
        "[\\[\uFF3B]\\s*#\\s*(\\d{1,2})\\s*[\\]\uFF3D]",
        "[]\uFF3B\uFF3D"
    );

    val regex = Regex(pattern)
}

/** Cau-dao tu dong: tat che do mat na neu ti le that bai vuot nguong sau du mau. */
class MaskHealth(
    private val minSamples: Int = 40,
    private val maxFailRate: Double = 0.30
) {
    private val ok = AtomicInteger(0)
    private val bad = AtomicInteger(0)

    fun record(success: Boolean) {
        if (success) ok.incrementAndGet() else bad.incrementAndGet()
    }

    fun enabled(): Boolean {
        val n = ok.get() + bad.get()
        return n < minSamples || bad.get().toDouble() / n <= maxFailRate
    }

    fun failRate(): Double {
        val n = ok.get() + bad.get()
        return if (n == 0) 0.0 else bad.get().toDouble() / n
    }

    /** (so lan thanh cong, so lan that bai) — dung de do tung mau trong [MaskLab]. */
    fun counts(): Pair<Int, Int> = ok.get() to bad.get()
}

class MaskPolicy(val styles: List<MaskStyle>, val health: MaskHealth = MaskHealth()) {
    companion object {
        /** Khong dung mat na: giu hanh vi cat doan nhu truoc. */
        val OFF = MaskPolicy(emptyList())
    }
}

/** Mot token cua mat na: [text] la dang trong nguon, [restore] la chuoi ghi lai vao ban dich. */
class MaskTok(val text: String, val restore: String)

/**
 * Dich theo DONG (cat tai \n \t \r) nhung giu NGUYEN CAU: moi token khac
 * duoc thay bang mat na co so thu tu, bo dich thay ca cau, sau do khoi phuc
 * va KIEM TRA:
 *  - moi mat na xuat hien dung 1 lan (cho phep doi cho);
 *  - khong sot ky tu giong mat na.
 * Khong hop le -> tra null de tang goi xu ly bang cach khac (kieu khac /
 * cat doan). Moi loi mat na deu duoc phat hien bang bat bien — khong the
 * xuat ban dich hong placeholder ma khong bi chan.
 *
 * v1.8.0:
 *  - xuong dong RAW (0x0A) cung la ranh gioi dong (token moi cua D20);
 *  - [plainMode] de san che do PLAIN xuong AaptSanitizer (D18).
 */
object MaskedLines {

    fun isBoundary(token: String): Boolean =
        token == "\\n" || token == "\\t" || token == "\\r" ||
            token == "\n" || token == "\r\n"

    private class Line(val segs: List<String>, val toks: List<MaskTok>)

    suspend fun translate(
        pb: PlaceholderProtector.ProtectedBody,
        style: MaskStyle,
        escapePercent: Boolean,
        glossary: UserGlossary?,
        resName: String,
        plainMode: Boolean = false,
        translateCore: suspend (String) -> String
    ): String? {
        val (segs, toks) = expand(pb, glossary, resName)

        val lines = ArrayList<Line>()
        val bounds = ArrayList<String>()
        var curSegs = ArrayList<String>().also { it.add(segs[0]) }
        var curToks = ArrayList<MaskTok>()
        for (i in toks.indices) {
            if (isBoundary(toks[i].text)) {
                lines.add(Line(curSegs, curToks))
                bounds.add(toks[i].text)
                curSegs = ArrayList()
                curToks = ArrayList()
            } else {
                curToks.add(toks[i])
            }
            curSegs.add(segs[i + 1])
        }
        lines.add(Line(curSegs, curToks))

        val sb = StringBuilder(pb.leadWs)
        for ((k, line) in lines.withIndex()) {
            sb.append(translateLine(line, style, escapePercent, plainMode, translateCore) ?: return null)
            if (k < bounds.size) sb.append(bounds[k])
        }
        sb.append(pb.tailWs)
        return sb.toString()
    }

    /** Bien thuat ngu cua nguoi dung nam trong doan van thanh token (khoi phuc = ban dich). */
    private fun expand(
        pb: PlaceholderProtector.ProtectedBody,
        glossary: UserGlossary?,
        resName: String
    ): Pair<List<String>, List<MaskTok>> {
        val segs = ArrayList<String>()
        val toks = ArrayList<MaskTok>()
        var cur = StringBuilder()
        for (i in pb.segments.indices) {
            val seg = pb.segments[i]
            var pos = 0
            if (glossary != null) {
                for (m in glossary.find(seg, resName)) {
                    cur.append(seg, pos, m.start)
                    segs.add(cur.toString())
                    cur = StringBuilder()
                    toks.add(MaskTok(seg.substring(m.start, m.end), AaptSanitizer.sanitizeSegment(m.target, false)))
                    pos = m.end
                }
            }
            cur.append(seg, pos, seg.length)
            if (i < pb.tokens.size) {
                segs.add(cur.toString())
                cur = StringBuilder()
                toks.add(MaskTok(pb.tokens[i], pb.tokens[i]))
            }
        }
        segs.add(cur.toString())
        return segs to toks
    }

    private fun assembleOriginal(line: Line, escapePercent: Boolean, plainMode: Boolean): String {
        val sb = StringBuilder()
        for (i in line.toks.indices) {
            sb.append(AaptSanitizer.sanitizeSegment(line.segs[i], escapePercent, true, plainMode))
            sb.append(line.toks[i].restore)
        }
        sb.append(AaptSanitizer.sanitizeSegment(line.segs.last(), escapePercent, true, plainMode))
        return sb.toString()
    }

    private suspend fun translateLine(
        line: Line,
        style: MaskStyle,
        escapePercent: Boolean,
        plainMode: Boolean,
        translateCore: suspend (String) -> String
    ): String? {
        // Dong chi co token / ky hieu: khong can dich
        if (line.segs.none { s -> s.any { it.isLetter() } }) return assembleOriginal(line, escapePercent, plainMode)
        // Nguon da co chuoi giong mat na -> kieu nay khong an toan cho dong nay
        if (line.segs.any { s -> style.regex.containsMatchIn(s) || s.any { it in style.strayChars } }) return null

        val masked = StringBuilder()
        for (i in line.toks.indices) {
            masked.append(line.segs[i])
            masked.append(style.render(i))
        }
        masked.append(line.segs.last())
        val full = masked.toString()

        var a = 0
        while (a < full.length && full[a].isWhitespace()) a++
        var b = full.length
        while (b > a && full[b - 1].isWhitespace()) b--

        val mt = translateCore(full.substring(a, b))
        val unmasked = unmask(mt, line, style, escapePercent, plainMode) ?: return null
        return full.substring(0, a) + unmasked + full.substring(b)
    }

    private fun unmask(
        mt: String,
        line: Line,
        style: MaskStyle,
        escapePercent: Boolean,
        plainMode: Boolean
    ): String? {
        val ms = style.regex.findAll(mt).toList()
        if (ms.size != line.toks.size) return null

        val seen = BooleanArray(line.toks.size)
        val pieces = ArrayList<String>()
        val order = ArrayList<Int>()
        var last = 0
        for (m in ms) {
            val k = m.groupValues[1].toInt()
            if (k >= seen.size || seen[k]) return null
            seen[k] = true
            val piece = mt.substring(last, m.range.first)
            if (piece.any { it in style.strayChars }) return null
            pieces.add(AaptSanitizer.sanitizeSegment(piece, escapePercent, true, plainMode))
            order.add(k)
            last = m.range.last + 1
        }
        val rest = mt.substring(last)
        if (rest.any { it in style.strayChars }) return null
        pieces.add(AaptSanitizer.sanitizeSegment(rest, escapePercent, true, plainMode))

        Spacing.fixAroundTokens(line.segs, line.toks.map { it.text }, order, pieces)

        val sb = StringBuilder()
        for (j in order.indices) {
            sb.append(pieces[j])
            sb.append(line.toks[order[j]].restore)
        }
        sb.append(pieces.last())
        return sb.toString()
    }
}

/**
 * Do thuc nghiem: voi MOT kieu mat na, bao nhieu cau trong kho mau ([corpus])
 * duoc bo dich giu nguyen ven (moi mat na xuat hien dung 1 lan, khong sot ky
 * tu la). Chay voi bo dich THAT (MlKitTranslator) tren thiet bi de quyet dinh
 * kieu mat na nao duoc bat; chay voi bo dich gia lap trong unit test.
 */
object MaskLab {

    class Report(
        val style: MaskStyle,
        /** So mau thuc su thu che do mat na (mau khong co token / chi co tu dien thi khong tinh). */
        val attempted: Int,
        val survived: Int,
        /** Cac mau mat mat na (de xem bang mat va chinh khoi mau / kieu mat na). */
        val failures: List<String>
    ) {
        val rate: Double get() = if (attempted == 0) 0.0 else survived.toDouble() / attempted
    }

    suspend fun run(translator: TextTranslator, corpus: List<String>, style: MaskStyle): Report {
        val health = MaskHealth(minSamples = Int.MAX_VALUE)   // khong bao gio tu tat trong luc do
        val engine = TranslationEngine(
            translator,
            skipAlreadyVietnamese = false,
            maskPolicy = MaskPolicy(listOf(style), health)
        )
        var attempted = 0
        var survived = 0
        val failures = ArrayList<String>()
        for ((i, body) in corpus.withIndex()) {
            val before = health.counts()
            val unit = TranslatableUnit("lab", ResKind.STRING, "lab_$i", "", 0, body.length, body, true, null)
            try {
                engine.translateUnit(unit)
            } catch (e: TranslateFailedException) {
                // loi bo dich khong lien quan den mat na: bo qua mau nay
                continue
            }
            val after = health.counts()
            if (after.second > before.second) {
                attempted++
                failures.add(body)
            } else if (after.first > before.first) {
                attempted++
                survived++
            }
        }
        return Report(style, attempted, survived, failures)
    }
}