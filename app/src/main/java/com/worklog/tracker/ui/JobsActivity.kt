package com.worklog.tracker.ui

import android.os.Bundle
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.ui.adapters.JobAdapter
import com.worklog.tracker.ui.dialogs.DialogHelpers

class JobsActivity : AppCompatActivity(), AppStateNotifier.Listener {

    private lateinit var app: WorkLogApp
    private lateinit var adapter: JobAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as WorkLogApp
        setContentView(R.layout.activity_jobs)

        findViewById<ImageButton>(R.id.btn_jobs_back).setOnClickListener { finish() }
        val rv = findViewById<RecyclerView>(R.id.rv_jobs)
        adapter = JobAdapter { job -> DialogHelpers.showJobDialog(this, app, job) }
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        findViewById<FloatingActionButton>(R.id.fab_add_job).setOnClickListener {
            DialogHelpers.showJobDialog(this, app, null)
        }

        AppStateNotifier.register(this)
        refreshJobs()
    }

    override fun onDestroy() {
        AppStateNotifier.unregister(this)
        super.onDestroy()
    }

    override fun onDataChanged() {
        refreshJobs()
    }

    private fun refreshJobs() {
        adapter.submitList(app.db.getAllJobs())
    }
}
