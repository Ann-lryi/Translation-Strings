package com.zai.apktranslator.apk

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.zai.apktranslator.R
import com.zai.apktranslator.core.TranslatableUnit
import com.zai.apktranslator.log.AppLog
import com.zai.apktranslator.qa.FormatSafety
import com.zai.apktranslator.ui.ReviewAdapter
import com.zai.apktranslator.ui.ReviewItem

/**
 * v2.3.0 — MÀN HÌNH XEM TRƯỚC & CHỈNH SỬA (tính năng 1, học từ MT Manager).
 *
 * Sau khi quét (hoặc sau khi dịch xong), người dùng xem toàn bộ danh sách
 * "bản gốc -> bản dịch", bấm vào một dòng để sửa bản dịch bằng tay:
 *   - Lưu: ghi vào checkpoint (buildApk sẽ áp dụng đúng vị trí) ĐỒNG THỜI
 *     ghi vào bộ nhớ dịch (Room) — các lượt sau tự dùng bản sửa chuẩn này.
 *   - Mỗi lần lưu đều chạy [FormatSafety.checkUnit]: hỏng placeholder/thẻ
 *     sẽ hiện cảnh báo ngay và đánh dấu ⚠ trên dòng đó.
 *   - Bộ lọc: Tất cả / Đã dịch / Chưa dịch + ô tìm kiếm theo nội dung.
 *
 * An toàn: nếu phiên đã bị xóa (ApkModeActivity kết thúc) thì thông báo và
 * thoát — không bao giờ crash vì tham chiếu null.
 */
class ReviewActivity : AppCompatActivity() {

    private lateinit var adapter: ReviewAdapter
    private lateinit var txtSummary: TextView
    private lateinit var txtSearch: EditText

    private var units: List<TranslatableUnit> = emptyList()
    private var filter = FILTER_ALL
    private var query: String = ""

    private val allItems = LinkedHashMap<String, ReviewItem>()

    companion object {
        private const val FILTER_ALL = 0
        private const val FILTER_DONE = 1
        private const val FILTER_KEPT = 2
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_review)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val sessionPlan = ReviewSession.plan
        val sessionCheckpoint = ReviewSession.checkpoint
        if (sessionPlan == null || sessionCheckpoint == null) {
            Toast.makeText(this, R.string.review_error_missing, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        units = sessionPlan.units.filter { it.translatable }
        txtSummary = findViewById(R.id.txtReviewSummary)
        txtSearch = findViewById(R.id.txtReviewSearch)

        // Dựng danh sách ban đầu từ checkpoint
        for (u in units) {
            val v = sessionCheckpoint.get(u.checkpointKey) ?: u.originalBody
            allItems[u.checkpointKey] = ReviewItem(
                key = u.checkpointKey,
                original = u.originalBody,
                value = v,
                hasWarning = false
            )
        }

        adapter = ReviewAdapter { item -> onEditClicked(item) }
        val rv = findViewById<RecyclerView>(R.id.reviewList)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        txtSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                refreshList()
            }
        })

        findViewById<MaterialButton>(R.id.btnFilterAll).setOnClickListener { setFilter(FILTER_ALL) }
        findViewById<MaterialButton>(R.id.btnFilterDone).setOnClickListener { setFilter(FILTER_DONE) }
        findViewById<MaterialButton>(R.id.btnFilterKept).setOnClickListener { setFilter(FILTER_KEPT) }

        AppLog.i("Review", "Mở xem trước: " + units.size + " chuỗi")
        refreshList()
    }

    private fun setFilter(f: Int) {
        filter = f
        refreshList()
    }

    private fun refreshList() {
        val q = query.trim().lowercase()
        val list = allItems.values.filter { item ->
            val byFilter = when (filter) {
                FILTER_DONE -> item.translated
                FILTER_KEPT -> !item.translated
                else -> true
            }
            val byQuery = q.isEmpty() ||
                item.original.lowercase().contains(q) ||
                item.value.lowercase().contains(q)
            byFilter && byQuery
        }
        adapter.submitList(list)
        val done = allItems.values.count { it.translated }
        txtSummary.text = getString(R.string.review_summary_fmt, done, allItems.size)
    }

    private fun onEditClicked(item: ReviewItem) {
        val checkpoint = ReviewSession.checkpoint ?: return missingSession()
        val edit = EditText(this)
        edit.setText(item.value)
        edit.minLines = 2
        edit.maxLines = 8

        AlertDialog.Builder(this)
            .setTitle(R.string.review_edit_title)
            .setMessage(item.original.take(300))
            .setView(edit)
            .setPositiveButton(R.string.review_save) { _, _ ->
                val newText = edit.text.toString().trim()
                if (newText.isEmpty()) {
                    Toast.makeText(this, R.string.review_empty_value, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                // Ghi checkpoint (buildApk áp dụng) + bộ nhớ dịch (lượt sau dùng lại)
                checkpoint.put(item.key, newText)
                val mem = ReviewSession.memory
                if (mem != null) {
                    mem.remember(ReviewSession.effectiveSource, ReviewSession.targetLang, item.original, newText)
                }
                // Soát an toàn định dạng ngay khi lưu (tính năng 4)
                val unit = units.firstOrNull { it.checkpointKey == item.key }
                val issues = if (unit != null) FormatSafety.checkUnit(
                    unit.originalBody, newText,
                    ReviewSession.effectiveSource, ReviewSession.targetLang, unit.formatted
                ) else emptyList()
                val warn = issues.isNotEmpty()
                if (warn) {
                    val first = issues.first()
                    Toast.makeText(this, first.message, Toast.LENGTH_LONG).show()
                    AppLog.w("Review", "Bản dịch sửa tay có cảnh báo [" + item.key + "]: " + first.message)
                }
                allItems[item.key] = item.copy(value = newText, hasWarning = warn)
                refreshList()
            }
            .setNeutralButton(R.string.review_restore) { _, _ ->
                checkpoint.put(item.key, item.original)
                allItems[item.key] = item.copy(value = item.original, hasWarning = false)
                refreshList()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun missingSession() {
        Toast.makeText(this, R.string.review_error_missing, Toast.LENGTH_LONG).show()
        finish()
    }
}
