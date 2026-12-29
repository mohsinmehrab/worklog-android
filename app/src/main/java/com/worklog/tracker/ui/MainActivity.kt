package com.worklog.tracker.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.service.FloatingTimerService
import com.worklog.tracker.util.PermissionHelper

class MainActivity : AppCompatActivity() {

    lateinit var app: WorkLogApp
        private set

    private lateinit var bottomNav: BottomNavigationView

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission handled gracefully if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as WorkLogApp
        setContentView(R.layout.activity_main)

        bottomNav = findViewById(R.id.bottom_nav)
        bottomNav.setOnItemSelectedListener { item ->
            switchFragment(item.itemId)
            true
        }

        if (savedInstanceState == null) {
            val initialTab = intent.getIntExtra(EXTRA_OPEN_TAB, R.id.nav_timer)
            bottomNav.selectedItemId = initialTab
            switchFragment(initialTab)
            requestNotificationPermissionIfNeeded()
        }

        // Restore floating bubble automatically if user had enabled it and permission is granted
        if (app.prefs.floatingEnabled && PermissionHelper.canDrawOverlays(this)) {
            try {
                FloatingTimerService.start(this)
            } catch (_: Exception) {
                // Ignored if restricted
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val tabId = intent.getIntExtra(EXTRA_OPEN_TAB, 0)
        if (tabId != 0) {
            bottomNav.selectedItemId = tabId
        }
    }

    private fun switchFragment(menuId: Int) {
        val tag = "tab_$menuId"
        val fm = supportFragmentManager
        var target = fm.findFragmentByTag(tag)
        val tx = fm.beginTransaction()

        for (existing in fm.fragments) {
            if (existing != target && existing.isVisible) {
                tx.hide(existing)
            }
        }

        if (target == null) {
            target = createFragmentFor(menuId)
            tx.add(R.id.fragment_container, target, tag)
        } else {
            tx.show(target)
        }
        tx.commitAllowingStateLoss()
    }

    private fun createFragmentFor(menuId: Int): Fragment = when (menuId) {
        R.id.nav_history -> HistoryFragment()
        R.id.nav_notes -> NotesFragment()
        R.id.nav_notifications -> NotificationsFragment()
        else -> TimerFragment()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !PermissionHelper.hasNotificationPermission(this)
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun showJobPickerMenu(anchor: View) {
        val jobs = app.db.getAllJobs()
        val menu = PopupMenu(this, anchor)
        jobs.forEachIndexed { idx, job ->
            menu.menu.add(0, idx + 1, idx, job.name)
        }
        menu.menu.add(1, MENU_MANAGE_JOBS_ID, jobs.size + 1, getString(R.string.menu_manage_jobs))
        menu.setOnMenuItemClickListener { item ->
            if (item.itemId == MENU_MANAGE_JOBS_ID) {
                startActivity(Intent(this, JobsActivity::class.java))
            } else {
                val job = jobs.getOrNull(item.itemId - 1)
                if (job != null) {
                    app.prefs.selectedJobId = job.id
                    AppStateNotifier.notifyDataChanged()
                }
            }
            true
        }
        menu.show()
    }

    fun showOverflowMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menuInflater.inflate(R.menu.menu_overflow, menu.menu)
        val bubbleItem = menu.menu.findItem(R.id.action_toggle_bubble)
        bubbleItem.title = if (app.prefs.floatingEnabled) {
            "Hide floating bubble"
        } else {
            "Show floating bubble"
        }
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_toggle_bubble -> toggleFloatingBubble()
                R.id.action_manage_jobs -> startActivity(Intent(this, JobsActivity::class.java))
                R.id.action_settings -> startActivity(Intent(this, SettingsActivity::class.java))
                R.id.action_export -> startActivity(Intent(this, ExportActivity::class.java))
            }
            true
        }
        menu.show()
    }

    private fun toggleFloatingBubble() {
        if (app.prefs.floatingEnabled) {
            app.prefs.floatingEnabled = false
            FloatingTimerService.stop(this)
            Toast.makeText(this, "Floating bubble hidden", Toast.LENGTH_SHORT).show()
        } else {
            if (!PermissionHelper.canDrawOverlays(this)) {
                Toast.makeText(
                    this,
                    "Allow 'Display over other apps' for WorkLog, then toggle again.",
                    Toast.LENGTH_LONG
                ).show()
                try {
                    startActivity(PermissionHelper.overlaySettingsIntent(this))
                } catch (_: Exception) {
                    startActivity(PermissionHelper.appDetailsIntent(this))
                }
            } else {
                FloatingTimerService.start(this)
                Toast.makeText(this, "Floating bubble started", Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        private const val MENU_MANAGE_JOBS_ID = 9999
    }
}
