package com.zai.apktranslator.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.zai.apktranslator.R

/** Một dòng trong danh sách tệp đã quét ở màn hình chính. */
data class FileRow(
    val name: String,
    val units: Int,
    val done: Int
)

/**
 * Adapter danh sách tệp dùng ListAdapter + DiffUtil: chỉ vẽ lại đúng dòng
 * thay đổi, không chiếm chỗ toàn danh sách nên cuộn mượt hơn nhiều so với
 * cách inflate thủ công từng dòng như trước.
 */
class FileAdapter : ListAdapter<FileRow, FileAdapter.VH>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<FileRow>() {
            override fun areItemsTheSame(old: FileRow, new: FileRow) =
                old.name == new.name

            override fun areContentsTheSame(old: FileRow, new: FileRow) =
                old == new
        }
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val txtName: TextView = v.findViewById(R.id.txtName)
        val txtCount: TextView = v.findViewById(R.id.txtCount)
        val pbFile: LinearProgressIndicator = v.findViewById(R.id.pbFile)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_res_file, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val row = getItem(position)
        holder.txtName.text = row.name
        holder.txtCount.text = holder.itemView.context.getString(
            R.string.file_row_fmt, row.units, row.done
        )
        if (row.units > 0 && row.done > 0) {
            holder.pbFile.visibility = View.VISIBLE
            holder.pbFile.setProgressCompat(row.done * 100 / row.units, true)
        } else {
            holder.pbFile.visibility = View.GONE
        }
    }
}
