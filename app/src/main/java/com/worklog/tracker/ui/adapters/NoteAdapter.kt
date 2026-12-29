package com.worklog.tracker.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.worklog.tracker.R
import com.worklog.tracker.data.WorkNote
import com.worklog.tracker.util.TimeFormatters

class NoteAdapter(
    private val onClick: (WorkNote) -> Unit
) : RecyclerView.Adapter<NoteAdapter.VH>() {

    private var items: List<WorkNote> = emptyList()
    private var jobNames: Map<Long, String> = emptyMap()

    fun submitList(newItems: List<WorkNote>, jobsMap: Map<Long, String>) {
        items = newItems
        jobNames = jobsMap
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_note, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val note = items[position]
        holder.title.text = note.title.ifBlank { "Untitled note" }
        holder.body.text = note.body.ifBlank { "(empty)" }
        val dateTxt = TimeFormatters.formatDateHeader(note.updatedAt)
        val jobTxt = note.jobId?.let { jobNames[it] }
        holder.meta.text = if (jobTxt != null) "$dateTxt • $jobTxt" else dateTxt
        holder.itemView.setOnClickListener { onClick(note) }
    }

    override fun getItemCount(): Int = items.size

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.tv_note_title)
        val body: TextView = v.findViewById(R.id.tv_note_body)
        val meta: TextView = v.findViewById(R.id.tv_note_meta)
    }
}
