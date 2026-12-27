package com.zai.apktranslator.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.zai.apktranslator.R

/** Một dòng trong màn hình xem trước: trạng thái + bản gốc + bản dịch. */
data class ReviewItem(
    val key: String,
    val original: String,
    val value: String,
    val hasWarning: Boolean
) {
    val translated: Boolean get() = value != original
}

/**
 * v2.3.0 — Adapter danh sách "bản gốc -> bản dịch" (tính năng 1, phong cách
 * MT Manager): bấm vào dòng để sửa bản dịch; biểu tượng trạng thái bên trái.
 */
class ReviewAdapter(
    private val onClick: (ReviewItem) -> Unit
) : ListAdapter<ReviewItem, ReviewAdapter.VH>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ReviewItem>() {
            override fun areItemsTheSame(a: ReviewItem, b: ReviewItem) = a.key == b.key
            override fun areContentsTheSame(a: ReviewItem, b: ReviewItem) = a == b
        }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val txtStatus: TextView = view.findViewById(R.id.txtReviewStatus)
        val txtOriginal: TextView = view.findViewById(R.id.txtReviewOriginal)
        val txtValue: TextView = view.findViewById(R.id.txtReviewValue)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_review, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        holder.txtStatus.text = when {
            item.hasWarning -> "⚠"
            item.translated -> "✓"
            else -> "◌"
        }
        holder.txtOriginal.text = item.original.replace('\n', ' ').trim()
        holder.txtValue.text = if (item.translated) item.value.replace('\n', ' ').trim()
        else holder.txtValue.context.getString(R.string.log_kept)
        holder.itemView.setOnClickListener { onClick(item) }
    }
}
