package com.worklog.tracker.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.worklog.tracker.R
import com.worklog.tracker.data.Job
import com.worklog.tracker.util.TimeFormatters

class JobAdapter(
    private val onClick: (Job) -> Unit
) : RecyclerView.Adapter<JobAdapter.VH>() {

    private var items: List<Job> = emptyList()

    fun submitList(newItems: List<Job>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_job, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val job = items[position]
        holder.name.text = job.name
        holder.rate.text = "${TimeFormatters.formatIncome(job.hourlyRate, job.currency)} / hr"
        holder.itemView.setOnClickListener { onClick(job) }
    }

    override fun getItemCount(): Int = items.size

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name: TextView = v.findViewById(R.id.tv_job_name)
        val rate: TextView = v.findViewById(R.id.tv_job_rate)
    }
}
