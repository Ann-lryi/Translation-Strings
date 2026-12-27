package com.zai.apktranslator

import com.zai.apktranslator.apk.ApkContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * v2.3.0 — Kiểm chứng container XAPK/APKS/split (tính năng 5): nhận diện
 * đúng base, giải nén, đóng gói lại chỉ thay base, giữ nguyên split.
 * Chạy thuần JVM với java.util.zip (không cần thiết bị).
 */
class ApkContainerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun zipOf(target: java.io.File, entries: Map<String, ByteArray>, stored: Set<String> = emptySet()) {
        ZipOutputStream(target.outputStream().buffered()).use { zos ->
            for ((name, bytes) in entries) {
                val e = ZipEntry(name)
                if (name in stored) {
                    e.method = ZipEntry.STORED
                    e.size = bytes.size.toLong()
                    e.crc = java.util.zip.CRC32().apply { update(bytes) }.value
                }
                zos.putNextEntry(e)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    private fun fakeApk(withArsc: Boolean): ByteArray {
        val inner = ByteArrayOutputStream()
        ZipOutputStream(inner).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("manifest".toByteArray())
            zos.closeEntry()
            if (withArsc) {
                zos.putNextEntry(ZipEntry("resources.arsc"))
                zos.write("arsc-content".toByteArray())
                zos.closeEntry()
            }
        }
        return inner.toByteArray()
    }

    @Test
    fun `APK thường không có entry apk con — nhận diện PLAIN`() {
        val f = tmp.newFile("app.apk")
        zipOf(f, mapOf("classes.dex" to "dex".toByteArray()))
        val result = ApkContainer.inspect(f)
        assertTrue(result is ApkContainer.Result.Plain)
    }

    @Test
    fun `XAPK có base.apk + split — nhận diện container và chọn đúng base`() {
        val container = tmp.newFile("game.xapk")
        zipOf(
            container,
            mapOf(
                "manifest.json" to "{}".toByteArray(),
                "icon.png" to byteArrayOf(1, 2, 3),
                "base.apk" to fakeApk(withArsc = true),
                "config.arm64_v8a.apk" to fakeApk(withArsc = false),
                "config.xxhdpi.apk" to fakeApk(withArsc = false)
            )
        )
        val result = ApkContainer.inspect(container)
        assertTrue(result is ApkContainer.Result.Container)
        result as ApkContainer.Result.Container
        assertEquals("base.apk", result.baseName)
        assertEquals(3, result.entries.size)
    }

    @Test
    fun `APKS của BundleTool (splits/base.apk) — chọn đúng base`() {
        val container = tmp.newFile("bundle.apks")
        zipOf(
            container,
            mapOf(
                "toc.pb" to "toc".toByteArray(),
                "splits/base.apk" to fakeApk(withArsc = true),
                "splits/config.en.apk" to fakeApk(withArsc = false)
            )
        )
        val result = ApkContainer.inspect(container)
        assertTrue(result is ApkContainer.Result.Container)
        assertEquals("splits/base.apk", (result as ApkContainer.Result.Container).baseName)
    }

    @Test
    fun `không có base.apk tên tường minh — chọn APK chứa resources.arsc`() {
        val container = tmp.newFile("multi.apkm")
        zipOf(
            container,
            mapOf(
                "part1.apk" to fakeApk(withArsc = false),
                "part2.apk" to fakeApk(withArsc = true)
            )
        )
        val result = ApkContainer.inspect(container)
        assertEquals("part2.apk", (result as ApkContainer.Result.Container).baseName)
    }

    @Test
    fun `giải nén base đúng nội dung`() {
        val container = tmp.newFile("game.xapk")
        val baseBytes = fakeApk(withArsc = true)
        zipOf(
            container,
            mapOf(
                "base.apk" to baseBytes,
                "config.arm64_v8a.apk" to fakeApk(withArsc = false)
            )
        )
        val c = ApkContainer.inspect(container) as ApkContainer.Result.Container
        val out = ApkContainer.extractBase(c, tmp.newFolder("out"))
        assertEquals(baseBytes.size.toLong(), out.length())
        ZipFile(out).use { zf ->
            assertEquals(
                "arsc-content",
                zf.getInputStream(zf.getEntry("resources.arsc")).readBytes().decodeToString()
            )
        }
    }

    @Test
    fun `repack chỉ thay base — split giữ nguyên byte`() {
        val container = tmp.newFile("game.xapk")
        val splitBytes = fakeApk(withArsc = false)
        zipOf(
            container,
            mapOf(
                "manifest.json" to "{}".toByteArray(),
                "base.apk" to fakeApk(withArsc = true),
                "config.arm64_v8a.apk" to splitBytes
            )
        )
        val c = ApkContainer.inspect(container) as ApkContainer.Result.Container
        val newBase = tmp.newFile("translated.apk")
        // Bản base "đã dịch" khác bản gốc (nội dung khác, cùng cấu trúc zip)
        val inner = ByteArrayOutputStream()
        ZipOutputStream(inner).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("manifest-translated".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("resources.arsc"))
            zos.write("arsc-content-translated".toByteArray())
            zos.closeEntry()
        }
        newBase.writeBytes(inner.toByteArray())

        val out = tmp.newFile("out.xapk")
        ApkContainer.repack(c, newBase, out)

        ZipFile(out).use { zf ->
            val newBaseOut = zf.getInputStream(zf.getEntry("base.apk")).readBytes()
            assertEquals(newBase.length().toLong(), newBaseOut.size.toLong())
            assertTrue(newBaseOut.contentEquals(newBase.readBytes()))
            val splitOut = zf.getInputStream(zf.getEntry("config.arm64_v8a.apk")).readBytes()
            assertTrue(splitOut.contentEquals(splitBytes))
            assertEquals("{}", zf.getInputStream(zf.getEntry("manifest.json")).readBytes().decodeToString())
        }
    }

    @Test
    fun `repack giữ nguyên entry STORED (size/crc đúng chuẩn)`() {
        val container = tmp.newFile("game.xapk")
        val bigRaw = ByteArray(64 * 1024) { (it % 251).toByte() }
        zipOf(
            container,
            mapOf(
                "base.apk" to fakeApk(withArsc = true),
                "resources.arsc.raw" to bigRaw
            ),
            stored = setOf("resources.arsc.raw")
        )
        val c = ApkContainer.inspect(container) as ApkContainer.Result.Container
        val newBase = tmp.newFile("translated.apk")
        newBase.writeBytes(fakeApk(withArsc = true))

        val out = tmp.newFile("out.xapk")
        ApkContainer.repack(c, newBase, out)
        ZipFile(out).use { zf ->
            val e = zf.getEntry("resources.arsc.raw")
            assertEquals(ZipEntry.STORED, e.method)
            assertTrue(zf.getInputStream(e).readBytes().contentEquals(bigRaw))
        }
    }

    @Test
    fun `tên output giữ đuôi gốc và thêm _dich`() {
        assertEquals("game_dich.xapk", ApkContainer.outputName("game.xapk"))
        assertEquals("bundle_dich.apks", ApkContainer.outputName("bundle.apks"))
        assertEquals("noext_dich.xapk", ApkContainer.outputName("noext"))
    }
}
