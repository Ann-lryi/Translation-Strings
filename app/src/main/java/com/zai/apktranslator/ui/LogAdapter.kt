package com.zai.apktranslator.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.zai.apktranslator.R

/**
 * Một dòng trong feed "Bản dịch gần đây" ở màn hình dịch.
 * kept = true nghĩa là chuỗi được giữ nguyên bản gốc (không dịch hoặc máy
 * dịch lỗi) — hiển thị chấm màu vàng để người dùng tự kiểm tra.
 */
data class LogEntry(
    val src: String,
    val dst: String,
    val kept: Boolean
)

/**
 * Adapter feed log dùng ListAdapter + DiffUtil: chỉ chèn đúng phần tử mới,
 * không nạp lại toàn danh sách — giữ app mượt ngay cả khi dịch hàng nghìn chuỗi.
 */
class LogAdapter : ListAdapter<LogEntry, LogAdapter.VH>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<LogEntry>() {
            override fun areItemsTheSame(old: LogEntry, new: LogEntry) =
                old.src == new.src && old.dst == new.dst

            override fun areContentsTheSame(old: LogEntry, new: LogEntry) =
                old == new
        }
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val txtLogDot: TextView = v.findViewById(R.id.txtLogDot)
        val txtLogSrc: TextView = v.findViewById(R.id.txtLogSrc)
        val txtLogDst: TextView = v.findViewById(R.id.txtLogDst)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_log, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = getItem(position)
        holder.txtLogSrc.text = e.src
        holder.txtLogDst.setTextColor(
            holder.itemView.context.getColor(
                if (e.kept) R.color.on_surface_variant else R.color.on_surface
            )
        )
        holder.txtLogDst.text = e.dst
        // v3.1.0 — badge pill trust state: "GIỮ NGUYÊN" (hổ phách) khi chuỗi
        // được giữ nguyên bản gốc, "ĐÃ DỊCH" (xanh lá) khi máy đã dịch
        holder.txtLogDot.setText(
            if (e.kept) R.string.log_badge_kept else R.string.log_badge_done
        )
        holder.txtLogDot.setTextColor(
            holder.itemView.context.getColor(
                if (e.kept) R.color.warning else R.color.success
            )
        )
    }
}
