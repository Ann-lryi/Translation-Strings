package com.zai.apktranslator.apk

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import com.reandroid.apk.ApkModule
import com.reandroid.archive.ByteInputSource
import com.reandroid.archive.writer.ZipAligner
import com.reandroid.arsc.chunk.xml.ResXmlAttribute
import com.reandroid.arsc.chunk.xml.ResXmlElement
import com.reandroid.arsc.chunk.xml.ResXmlTextNode
import com.reandroid.arsc.value.ValueType
import com.zai.apktranslator.log.AppLog
import com.zai.apktranslator.store.CheckpointStore
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.Date
import java.util.zip.ZipEntry
import javax.security.auth.x500.X500Principal

/**
 * Danh sach thuoc tinh giao dien duoc dich trong binary XML — DUNG CHUNG
 * giua ApkScanner va ApkWriter de buoc walk o hai pha luon khop.
 */
object ApkTextAttrs {
    val TRANSLATABLE = setOf(
        "text", "hint", "contentDescription", "title", "summary", "subtitle",
        "textOn", "textOff", "description", "label"
    )
}

/**
 * Ghi ban dich da luu trong checkpoint vao dung vi tri trong ApkModule
 * (arsc / binary XML / assets XML), dong goi thanh APK moi.
 *
 * Nguyen tac an toan (ke thua OutputGuard v1.8.0): moi applier chay trong
 * runCatching — 1 vi tri loi khong bao gio lam hong cac vi tri khac, khong
 * bao gio ghi ket qua gia vao file. v2.1.0: moi loi bi nuot deu duoc ghi
 * vao log (AppLog) de co the chan doan.
 */
object ApkWriter {

    data class ApplyResult(val arsc: Int, val xml: Int, val assets: Int)

    /**
     * Giai doan ap dung ban dich. Checkpoint chua: ban dich hoac chinh
     * originalBody ("giu nguyen"). Chi ghi khi gia tri moi KHAC ban goc.
     */
    fun applyTranslations(
        module: ApkModule,
        plan: ApkScanPlan,
        checkpoint: CheckpointStore
    ): ApplyResult {
        val originals = plan.units.associate { it.checkpointKey to it.originalBody }

        var arsc = 0
        for ((key, fns) in plan.arscAppliers) {
            val v = checkpoint.get(key) ?: continue
            if (v == originals[key]) continue
            for (fn in fns) {
                if (runCatching { fn(v) }.isSuccess) arsc++
            }
        }

        var xml = 0
        for ((path, targets) in plan.xmlTargets) {
            xml += applyBinaryXmlOnce(module, path, targets, checkpoint)
        }

        var assets = 0
        for ((path, targets) in plan.assetTargets) {
            assets += applyAssetsOnce(module, path, targets, checkpoint)
        }
        return ApplyResult(arsc, xml, assets)
    }

    // ------------------------------------------------------------------
    // Binary XML: di lai dung thu tu walk cua scan, set gia tri dung vi tri
    // (attrName, occurrence). Co ban dich duoc ap -> thay InputSource cua
    // file trong zip entry map bang BlockInputSource (method giu nguyen).
    // ------------------------------------------------------------------
    private fun applyBinaryXmlOnce(
        module: ApkModule,
        path: String,
        targets: List<XmlTextTarget>,
        checkpoint: CheckpointStore
    ): Int {
        val changed = targets.groupBy { it.unitKey }.any { (_, list) ->
            val t = list.first()
            (checkpoint.get(t.unitKey) ?: t.original) != t.original
        }
        if (!changed) return 0

        return runCatching {
            val doc = module.loadResXmlDocument(path)
            val byPos = targets.associateBy { "${it.attrName}\u0000${it.occurrence}" }
            val attrOcc = HashMap<String, Int>()
            var textOcc = 0
            var applied = 0

            val elItr = doc.recursiveElements()
            while (elItr.hasNext()) {
                val el = elItr.next() as ResXmlElement
                val aItr = el.getAttributes()
                while (aItr.hasNext()) {
                    val attr = aItr.next() as ResXmlAttribute
                    // Bo loc PHAI GIONG HET buoc quet (STRING + whitelist +
                    // co chu cai) truoc khi tang bo dem occurrence — neu khong
                    // thi attr khong dich duoc (vd "123") lam lech chi so
                    // cua cac attr phia sau.
                    val vt = runCatching { attr.getValueType() }.getOrNull() ?: continue
                    if (vt != ValueType.STRING) continue
                    val an = runCatching { attr.getName() }.getOrNull() ?: continue
                    if (an !in ApkTextAttrs.TRANSLATABLE) continue
                    val text0 = runCatching { attr.getValueAsString() }.getOrNull() ?: continue
                    if (!text0.hasLetters()) continue
                    val occ = attrOcc.getOrDefault(an, 0)
                    attrOcc[an] = occ + 1
                    val t = byPos["${an}\u0000$occ"] ?: continue
                    val v = checkpoint.get(t.unitKey) ?: continue
                    if (v != t.original) {
                        runCatching { attr.setValueAsString(v) }
                        applied++
                    }
                }
                if (runCatching { el.hasText() }.getOrDefault(false)) {
                    val tItr = el.getTexts()
                    while (tItr.hasNext()) {
                        val tn = tItr.next() as ResXmlTextNode
                        if (runCatching { tn.isIndent() }.getOrDefault(false)) continue
                        val t0 = runCatching { tn.getText() }.getOrNull()
                        if (t0.isNullOrBlank() || !t0.hasLetters()) continue
                        val occ = textOcc++
                        val t = byPos["\u0000$occ"] ?: continue
                        val v = checkpoint.get(t.unitKey) ?: continue
                        if (v != t.original) {
                            runCatching { tn.setText(v) }
                            applied++
                        }
                    }
                }
            }
            if (applied > 0) {
                val zip = module.getZipEntryMap()
                val orig = zip.getInputSource(path)
                // Serialize ResXmlDocument ve byte roi thay InputSource —
                // an toan hon viec truyen truc tiep Block vao zip entry map.
                val bos = java.io.ByteArrayOutputStream()
                doc.writeBytes(bos)
                val src = ByteInputSource(bos.toByteArray(), path)
                src.setMethod(orig?.method ?: ZipEntry.DEFLATED)
                zip.remove(path)
                zip.add(src)
            }
            applied
        }.getOrElse {
            AppLog.e("Write", "Ghi binary XML thất bại: " + path, it)
            0
        }
    }

    // ------------------------------------------------------------------
    // Assets XML: thay noi dung text run bang ban dich (escape entity),
    // giu nguyen toan bo byte con lai cua tep.
    // ------------------------------------------------------------------
    private fun applyAssetsOnce(
        module: ApkModule,
        path: String,
        targets: List<XmlTextTarget>,
        checkpoint: CheckpointStore
    ): Int {
        val changed = targets.any { (checkpoint.get(it.unitKey) ?: it.original) != it.original }
        if (!changed) return 0

        return runCatching {
            val src = module.getZipEntryMap().getInputSource(path) ?: return@runCatching 0
            val bytes = src.openStream().use { it.readBytes() }
            val content = String(bytes, Charsets.UTF_8)
            val runs = ApkTextRuns.find(content)

            val sb = StringBuilder(content.length + 256)
            var lastEnd = 0
            var applied = 0
            for (t in targets.sortedBy { it.occurrence }) {
                val run = runs.getOrNull(t.occurrence) ?: continue
                if (run[0] < lastEnd) continue
                val v = checkpoint.get(t.unitKey) ?: continue
                if (v == t.original) continue
                sb.append(content, lastEnd, run[0])
                sb.append(ApkTextRuns.escape(v))
                lastEnd = run[1]
                applied++
            }
            if (applied == 0) return@runCatching 0
            sb.append(content, lastEnd, content.length)

            val newSrc = ByteInputSource(sb.toString().toByteArray(Charsets.UTF_8), path)
            newSrc.setMethod(src.method)
            val zip = module.getZipEntryMap()
            zip.remove(path)
            zip.add(newSrc)
            applied
        }.getOrElse {
            AppLog.e("Write", "Ghi assets XML thất bại: " + path, it)
            0
        }
    }

    // ------------------------------------------------------------------
    // Dong goi: writeApk voi ZipAligner cua ARSCLib — dung quy chuan cai dat
    // Android 11+ (resources.arsc khong nen + align 4 byte).
    // ------------------------------------------------------------------
    fun writeApk(module: ApkModule, outFile: File, onProgress: (String) -> Unit) {
        val writer = module.createApkFileWriter(outFile)
        writer.setZipAligner(ZipAligner.apkAligner())
        writer.setWriteProgress { path, method, size ->
            onProgress(path)
        }
        writer.write()
    }
}

/**
 * Ky lai APK bang apksig (v1 chi khi minSdk < 24; luon bat v2 + v3).
 *
 * Khoa ky: RSA 2048 sinh 1 lan trong AndroidKeyStore cua app — cac ban
 * dich sau nay cung chu ky nen co the CAP NHAT tren ban dich truoc ma
 * khong phai go cai lai (giu du lieu).
 */
object ApkSignerUtil {

    private const val ALIAS = "apktranslator_main"

    fun sign(inApk: File, outApk: File, minSdk: Int): Boolean {
        val (key, certs) = loadOrCreateKey()
        val config = ApkSigner.SignerConfig.Builder("ApkTranslator", key, certs).build()
        val signer = ApkSigner.Builder(Collections.singletonList(config))
            .setInputApk(inApk)
            .setOutputApk(outApk)
            .setV1SigningEnabled(minSdk in 1..23)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .setOtherSignersSignaturesPreserved(false)
            .build()
        signer.sign()
        return true
    }

    private fun loadOrCreateKey(): Pair<PrivateKey, List<X509Certificate>> {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(ALIAS)) {
            val gen = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore"
            )
            gen.initialize(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setCertificateSubject(X500Principal("CN=ApkTranslator"))
                    .setCertificateNotAfter(
                        Date(System.currentTimeMillis() + 30L * 365 * 24 * 3600 * 1000L)
                    )
                    .build()
            )
            gen.generateKeyPair()
        }
        val key = ks.getKey(ALIAS, null) as PrivateKey
        val certs = ks.getCertificateChain(ALIAS)
            .filterIsInstance<X509Certificate>()
            .toList()
        return Pair(key, certs)
    }
}
