package com.zai.apktranslator

import com.reandroid.arsc.chunk.PackageBlock
import com.reandroid.arsc.chunk.TableBlock
import com.reandroid.arsc.model.ResourceType
import com.reandroid.arsc.value.Entry
import com.zai.apktranslator.apk.ApkScanner
import com.zai.apktranslator.core.TranslatableUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression v2.1.2 — phat hien tu APK that Appteka_24.0.apk (log nguoi dung
 * 12-24 21:43: ClassCastException tai ApkScan.kt:177):
 *
 *   com.reandroid.arsc.model.ResourceType cannot be cast to
 *   com.reandroid.arsc.chunk.TypeBlock
 *
 * Nguyen goc: ARSCLib 1.4.0 PackageBlock.getTypes() tra ve
 * Iterator<ResourceType> (model wrapper theo typeId), KHONG phai chunk
 * TypeBlock. Ban v2.1.1 cast `as TypeBlock` nen quet arsc nem
 * ClassCastException voi MOI APK. v2.1.2 di dung API chunk:
 * PackageBlock.getSpecTypePairs() -> SpecTypePair.getTypeBlocks().
 *
 * 2 test dau khoo hanh vi thu vien (getTypes() la model; specTypePairs la
 * chunk that) + 1 test end-to-end qua collectArsc: truoc khi sua, test nay
 * nem dung ClassCastException cua v2.1.1.
 */
class ApkScanArscTest {

    /** PackageBlock giong resources.arsc that: 1 chuoi config mac dinh. */
    private fun buildPackage(): Triple<TableBlock, PackageBlock, Entry> {
        val table = TableBlock()
        val pkg = table.newPackage(2, "com.example.app")
        val tb = pkg.getOrCreateTypeBlock("", "string")
        val entry = tb.getOrCreateEntry("hello")
        entry.setValueAsString("Hello world")
        return Triple(table, pkg, entry)
    }

    @Test
    fun arsclib_140_getTypes_returns_model_not_chunk() {
        val (_, pkg, _) = buildPackage()
        // Khoo hanh vi thu vien da lam chay v2.1.1: getTypes() la model.
        val next = pkg.getTypes().next()
        assertTrue(
            "getTypes() phai tra ve model ResourceType, con lai la: "
                + next.javaClass.name,
            next is ResourceType
        )
    }

    @Test
    fun arsclib_140_specTypePairs_yields_real_type_blocks() {
        val (_, pkg, _) = buildPackage()
        // Duong dan chunk ma ApkScanner.collectArsc dung sau khi sua.
        val tb = pkg.getSpecTypePairs().next().getTypeBlocks().next()
        assertEquals("string", tb.getTypeName())
        assertEquals("", tb.getQualifiers())
    }

    @Test
    fun collectArsc_scans_default_config_string_and_applier_works() {
        val (table, _, entry) = buildPackage()
        val units = ArrayList<TranslatableUnit>()
        val appliers = HashMap<String, MutableList<(String) -> Unit>>()
        val stats = HashMap<String, Int>()

        ApkScanner.collectArsc(table, "t", units, appliers, stats)

        assertEquals("1 unit string duoc quet", 1, units.size)
        assertEquals("Hello world", units[0].originalBody)
        assertEquals("apk://t/pkg2/values/strings.xml", units[0].fileRelPath)
        assertEquals(1, stats["strings"])

        // Applier ghi thuc su vao Entry arsc trong bo nho.
        val fns = appliers[units[0].checkpointKey]
        assertEquals("1 applier cho unit", 1, fns?.size)
        fns!![0]("Xin chào thế giới")
        assertEquals("Applier phai ghi vao dung Entry arsc", "Xin chào thế giới", entry.getValueAsString())
    }

    @Test
    fun collectArsc_skips_non_default_config() {
        val table = TableBlock()
        val pkg = table.newPackage(2, "com.example.app")
        pkg.getOrCreateTypeBlock("", "string").let { tb ->
            val e = tb.getOrCreateEntry("default_cfg")
            e.setValueAsString("Default only")
        }
        pkg.getOrCreateTypeBlock("-vi", "string").let { tb ->
            val e = tb.getOrCreateEntry("vi_cfg")
            e.setValueAsString("Tiếng Việt sẵn có")
        }
        val units = ArrayList<TranslatableUnit>()
        val appliers = HashMap<String, MutableList<(String) -> Unit>>()
        val stats = HashMap<String, Int>()

        ApkScanner.collectArsc(table, "t", units, appliers, stats)

        // Chi config mac dinh (qualifier rong) duoc quet.
        assertEquals(1, units.size)
        assertEquals("Default only", units[0].originalBody)
        assertEquals("default_cfg", units[0].name)
        assertEquals(1, stats["skip_config"])
    }
}
