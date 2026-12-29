package com.worklog.tracker.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.recyclerview.widget.RecyclerView
import com.worklog.tracker.R
import com.worklog.tracker.data.Reminder
import com.worklog.tracker.util.TimeFormatters

class ReminderAdapter(
    private val onClick: (Reminder) -> Unit,
    private val onToggle: (Reminder, Boolean) -> Unit
) : RecyclerView.Adapter<ReminderAdapter.VH>() {

    private var items: List<Reminder> = emptyList()

    fun submitList(newItems: List<Reminder>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_reminder, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val r = items[position]
        holder.time.text = TimeFormatters.formatLocalTime(r.hour, r.minute)
        holder.title.text = r.title.ifBlank { "Work reminder" }
        holder.schedule.text = TimeFormatters.formatRepeatMask(r.repeatDaysMask, r.oneTimeEpochDay)
        holder.toggle.setOnCheckedChangeListener(null)
        holder.toggle.isChecked = r.enabled
        holder.toggle.setOnCheckedChangeListener { _, checked -> onToggle(r, checked) }
        holder.itemView.setOnClickListener { onClick(r) }
    }

    override fun getItemCount(): Int = items.size

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val time: TextView = v.findViewById(R.id.tv_reminder_time)
        val toggle: SwitchCompat = v.findViewById(R.id.switch_reminder_enabled)
        val title: TextView = v.findViewById(R.id.tv_reminder_title)
        val schedule: TextView = v.findViewById(R.id.tv_reminder_schedule)
    }
}
