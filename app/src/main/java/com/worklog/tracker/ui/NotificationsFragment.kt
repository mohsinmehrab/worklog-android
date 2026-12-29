package com.worklog.tracker.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.receiver.ReminderScheduler
import com.worklog.tracker.ui.adapters.ReminderAdapter
import com.worklog.tracker.ui.dialogs.DialogHelpers

class NotificationsFragment : Fragment(), AppStateNotifier.Listener {

    private lateinit var app: WorkLogApp
    private lateinit var rvReminders: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var btnToggle: ImageButton
    private lateinit var adapter: ReminderAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_notifications, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        app = requireActivity().application as WorkLogApp
        rvReminders = view.findViewById(R.id.rv_reminders)
        tvEmpty = view.findViewById(R.id.tv_reminders_empty)
        btnToggle = view.findViewById(R.id.btn_reminders_view_toggle)

        adapter = ReminderAdapter(
            onClick = { r -> DialogHelpers.showReminderDialog(requireContext(), app, r) },
            onToggle = { r, checked ->
                val updated = r.copy(enabled = checked)
                app.db.setReminderEnabled(r.id, checked)
                if (checked) ReminderScheduler.schedule(requireContext(), updated)
                else ReminderScheduler.cancel(requireContext(), r.id)
                refreshReminders()
            }
        )
        rvReminders.adapter = adapter
        applyLayoutMode()

        btnToggle.setOnClickListener {
            app.prefs.remindersGrid = !app.prefs.remindersGrid
            applyLayoutMode()
        }
        view.findViewById<FloatingActionButton>(R.id.fab_add_reminder).setOnClickListener {
            DialogHelpers.showReminderDialog(requireContext(), app, null)
        }

        AppStateNotifier.register(this)
        refreshReminders()
    }

    override fun onResume() {
        super.onResume()
        refreshReminders()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) refreshReminders()
    }

    override fun onDestroyView() {
        AppStateNotifier.unregister(this)
        super.onDestroyView()
    }

    override fun onDataChanged() {
        if (isAdded) refreshReminders()
    }

    private fun applyLayoutMode() {
        val isGrid = app.prefs.remindersGrid
        rvReminders.layoutManager = if (isGrid) {
            GridLayoutManager(requireContext(), 2)
        } else {
            LinearLayoutManager(requireContext())
        }
        btnToggle.setImageResource(if (isGrid) R.drawable.ic_view_list else R.drawable.ic_view_grid)
    }

    private fun refreshReminders() {
        val items = app.db.getAllReminders()
        adapter.submitList(items)
        tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        rvReminders.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }
}
