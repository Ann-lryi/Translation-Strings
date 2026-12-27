package com.zai.apktranslator

import com.zai.apktranslator.apk.ApkInfo
import com.zai.apktranslator.apk.ApkScanBuilder
import com.zai.apktranslator.core.ResKind
import com.zai.apktranslator.core.TranslatableUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.3.0 — Kiểm chứng ApkScanBuilder (tính năng 12): cộng lô đơn vị từ nhiều
 * thread, đếm chính xác số chuỗi cần dịch, build ra kế hoạch đầy đủ.
 */
class ApkScanBuilderTest {

    private val info = ApkInfo("com.demo", "1.0", "Demo", 24, 1024L)

    private fun unit(name: String, translatable: Boolean): TranslatableUnit =
        TranslatableUnit(
            "apk://demo/values/strings.xml", ResKind.STRING, name, "",
            0, 5, "hello", translatable, null
        )

    @Test
    fun `cộng nhiều lô — đếm đúng số cần dịch`() {
        val b = ApkScanBuilder(info)
        b.addUnits(listOf(unit("a", true), unit("b", false), unit("c", true)))
        b.addUnits(listOf(unit("d", true)))
        assertEquals(3, b.translatableCount())
        assertEquals(4, b.unitsSnapshot().size)
    }

    @Test
    fun `build ra kế hoạch với thống kê và appliers`() {
        val b = ApkScanBuilder(info)
        val u = unit("x", true)
        b.addUnits(listOf(u))
        b.appliers[u.checkpointKey] = ArrayList()
        b.xmlTargets["res/layout/main.xml"] = mutableListOf()
        b.stats["strings"] = 1
        val plan = b.build()
        assertEquals(1, plan.units.size)
        assertEquals(1, plan.arscAppliers.size)
        assertEquals(1, plan.xmlTargets.size)
        assertEquals(1, plan.translatableCount)
        assertTrue(plan.info.packageName == "com.demo")
    }

    @Test
    fun `đa luồng cộng lô — tổng vẫn chính xác`() {
        val b = ApkScanBuilder(info)
        val threads = (1..4).map { t ->
            Thread {
                val batch = (1..250).map { unit("t${t}_$it", it % 2 == 0) }
                b.addUnits(batch)
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(1000, b.unitsSnapshot().size)
        assertEquals(500, b.translatableCount())
    }
}
