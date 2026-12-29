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
import com.worklog.tracker.ui.adapters.NoteAdapter
import com.worklog.tracker.ui.dialogs.DialogHelpers

class NotesFragment : Fragment(), AppStateNotifier.Listener {

    private lateinit var app: WorkLogApp
    private lateinit var rvNotes: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var btnToggle: ImageButton
    private lateinit var adapter: NoteAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_notes, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        app = requireActivity().application as WorkLogApp
        rvNotes = view.findViewById(R.id.rv_notes)
        tvEmpty = view.findViewById(R.id.tv_notes_empty)
        btnToggle = view.findViewById(R.id.btn_notes_view_toggle)

        adapter = NoteAdapter { note ->
            DialogHelpers.showNoteDialog(requireContext(), app, note)
        }
        rvNotes.adapter = adapter
        applyLayoutMode()

        btnToggle.setOnClickListener {
            app.prefs.notesGrid = !app.prefs.notesGrid
            applyLayoutMode()
        }
        view.findViewById<FloatingActionButton>(R.id.fab_add_note).setOnClickListener {
            DialogHelpers.showNoteDialog(requireContext(), app, null)
        }

        AppStateNotifier.register(this)
        refreshNotes()
    }

    override fun onResume() {
        super.onResume()
        refreshNotes()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) refreshNotes()
    }

    override fun onDestroyView() {
        AppStateNotifier.unregister(this)
        super.onDestroyView()
    }

    override fun onDataChanged() {
        if (isAdded) refreshNotes()
    }

    private fun applyLayoutMode() {
        val isGrid = app.prefs.notesGrid
        rvNotes.layoutManager = if (isGrid) {
            GridLayoutManager(requireContext(), 2)
        } else {
            LinearLayoutManager(requireContext())
        }
        btnToggle.setImageResource(if (isGrid) R.drawable.ic_view_list else R.drawable.ic_view_grid)
    }

    private fun refreshNotes() {
        val notes = app.db.getAllNotes()
        val jobsMap = app.db.getAllJobs().associate { it.id to it.name }
        adapter.submitList(notes, jobsMap)
        tvEmpty.visibility = if (notes.isEmpty()) View.VISIBLE else View.GONE
        rvNotes.visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
    }
}
