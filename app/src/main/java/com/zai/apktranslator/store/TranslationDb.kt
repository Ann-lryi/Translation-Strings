package com.zai.apktranslator.store

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * v2.3.0 — CSDL CACHE DỊCH BỀN VỮNG (Room DB — tính năng 10).
 *
 * Mỗi dòng là một bản dịch trong bộ nhớ dịch (Translation Memory): khóa =
 * hash(SHA-256) văn bản gốc + cặp ngôn ngữ (do TranslationMemory sinh) nên
 * tra cứu O(1) qua chỉ mục khóa chính.
 *
 * Chỉ dùng truy vấn ĐỒNG BỘ (không suspend) — các worker gọi trên
 * Dispatchers.IO, Room tự xếp hàng an toàn đa luồng. Tra cứu từng chuỗi trên
 * khóa chính mất vài trăm micro giây, không phải điểm nghẽn so với AI.
 */
@Entity(tableName = "translation_memory")
data class TranslationRecord(
    @PrimaryKey val key: String,
    val original: String,
    val translation: String,
    val sourceLang: String,
    val targetLang: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Dao
interface TranslationDao {

    @Query("SELECT translation FROM translation_memory WHERE `key` = :key")
    fun findTranslation(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(record: TranslationRecord)

    @Query("SELECT COUNT(*) FROM translation_memory")
    fun count(): Int

    /** Xóa bộ nhớ của MỘT cặp ngôn ngữ (người dùng muốn dịch lại ngôn ngữ khác). */
    @Query("DELETE FROM translation_memory WHERE sourceLang = :source AND targetLang = :target")
    fun deleteByLangPair(source: String, target: String): Int

    /** Các bản dịch gần đây nhất (cho màn hình thống kê/quản lý). */
    @Query("SELECT * FROM translation_memory ORDER BY updatedAt DESC LIMIT :limit")
    fun recent(limit: Int): List<TranslationRecord>

    /**
     * v2.4.0 — ứng viên SO KHỚP MỜ của một cặp ngôn ngữ: các bản dịch đã có
     * bản gốc (original != ''), mới nhất trước, giới hạn số dòng để tra mờ
     * vẫn nhanh trên APK hàng nghìn chuỗi.
     */
    @Query(
        "SELECT * FROM translation_memory WHERE sourceLang = :source AND targetLang = :target " +
            "AND original != '' ORDER BY updatedAt DESC LIMIT :limit"
    )
    fun candidatesForPair(source: String, target: String, limit: Int): List<TranslationRecord>

    /**
     * v2.6.0 — TOÀN BỘ bản dịch của một cặp ngôn ngữ có bản gốc (nền cho xuất
     * TMX/CSV). Chỉ lấy dòng có original != '' (các bản cũ không lưu bản gốc
     * không hữu ích khi tái sử dụng).
     */
    @Query(
        "SELECT * FROM translation_memory WHERE sourceLang = :source AND targetLang = :target " +
            "AND original != '' ORDER BY createdAt ASC"
    )
    fun entriesForPair(source: String, target: String): List<TranslationRecord>

    @Query("DELETE FROM translation_memory")
    fun clearAll()
}

@Database(
    entities = [TranslationRecord::class],
    version = 1,
    exportSchema = false
)
abstract class TranslationDb : RoomDatabase() {

    abstract fun dao(): TranslationDao

    companion object {
        @Volatile
        private var instance: TranslationDb? = null

        fun get(context: Context): TranslationDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                TranslationDb::class.java,
                "apktranslator.db"
            )
                // Chỉ có 1 bảng cache dịch — nếu schema tương lai thay đổi thì
                // dựng lại an toàn (dữ liệu dịch có thể tạo lại bằng AI).
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}

/** Cài đặt [MemoryStore] trên Room DAO — dùng ở runtime; test JVM dùng RAM. */
class RoomTranslationMemoryStore(private val dao: TranslationDao) : MemoryStore {

    override fun get(key: String): String? = runCatching { dao.findTranslation(key) }.getOrNull()

    override fun put(key: String, value: String) {
        putWithOriginal(key, value, "")
    }

    override fun putWithOriginal(key: String, value: String, original: String) {
        val now = System.currentTimeMillis()
        val langs = extractLangs(key)
        runCatching {
            dao.insert(
                TranslationRecord(
                    key = key,
                    // v2.4.0: lưu cả bản gốc — nền cho so khớp mờ giữa các phiên bản APK
                    original = original,
                    translation = value,
                    sourceLang = langs.first,
                    targetLang = langs.second,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    override fun candidates(sourceLang: String, targetLang: String, limit: Int): List<Pair<String, String>> =
        runCatching {
            dao.candidatesForPair(sourceLang, targetLang, limit).map { it.key to it.original }
        }.getOrDefault(emptyList())

    /** v2.6.0 — toàn bộ bản dịch của cặp ngôn ngữ (xuất TMX/CSV); lỗi -> rỗng. */
    override fun entries(sourceLang: String, targetLang: String): List<MemoryEntry> =
        runCatching {
            dao.entriesForPair(sourceLang, targetLang)
                .map { MemoryEntry(it.original, it.translation) }
        }.getOrDefault(emptyList())

    override fun size(): Int = runCatching { dao.count() }.getOrDefault(0)
    override fun clear() = runCatching { dao.clearAll() }.getOrDefault(Unit)

    /**
     * Khóa dạng "tm|en>vi|<hash>" — tách cặp ngôn ngữ để hiển thị/xóa theo
     * cặp (tính năng quản lý bộ nhớ dịch).
     */
    private fun extractLangs(key: String): Pair<String, String> {
        val pair = key.substringAfter("tm|", "").substringBefore('|')
        val source = pair.substringBefore('>', "")
        val target = pair.substringAfter('>', "")
        return source to target
    }
}
