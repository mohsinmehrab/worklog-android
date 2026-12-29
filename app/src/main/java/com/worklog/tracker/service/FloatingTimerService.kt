package com.worklog.tracker.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.worklog.tracker.R
import com.worklog.tracker.WorkLogApp
import com.worklog.tracker.data.AppStateNotifier
import com.worklog.tracker.data.ShiftStatus
import com.worklog.tracker.data.WorkLogPrefs
import com.worklog.tracker.ui.MainActivity
import com.worklog.tracker.ui.views.FloatingBubbleRingView
import com.worklog.tracker.util.PermissionHelper
import com.worklog.tracker.util.TimeFormatters
import kotlin.math.abs
import kotlin.math.hypot

class FloatingTimerService : Service(), AppStateNotifier.Listener {

    private lateinit var app: WorkLogApp
    private lateinit var windowManager: WindowManager
    private lateinit var themedInflater: LayoutInflater
    private val handler = Handler(Looper.getMainLooper())

    private var bubbleView: View? = null
    private var bubbleRing: FloatingBubbleRingView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var popupView: View? = null
    private var popupParams: WindowManager.LayoutParams? = null
    private var isPopupShowing = false

    private var dismissView: View? = null
    private var dismissParams: WindowManager.LayoutParams? = null
    private var isDismissShowing = false

    private var snapAnimator: ValueAnimator? = null
    private var lastNotifUpdateMs = 0L

    private val tickRunnable = object : Runnable {
        override fun run() {
            refreshOverlayContent()
            val now = System.currentTimeMillis()
            if (now - lastNotifUpdateMs >= 30_000L) {
                updateNotification()
                lastNotifUpdateMs = now
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        app = applicationContext as WorkLogApp
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val ctx = buildThemedContext()
        themedInflater = LayoutInflater.from(ctx)
        AppStateNotifier.register(this)
    }

    private fun buildThemedContext(): Context {
        val cfg = Configuration(resources.configuration)
        val nightBits = when (app.prefs.themeMode) {
            WorkLogPrefs.THEME_DAY -> Configuration.UI_MODE_NIGHT_NO
            WorkLogPrefs.THEME_NIGHT -> Configuration.UI_MODE_NIGHT_YES
            else -> cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK
        }
        cfg.uiMode = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightBits
        return ContextThemeWrapper(createConfigurationContext(cfg), R.style.Theme_WorkLog)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                app.prefs.floatingEnabled = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                handleTogglePause()
            }
            ACTION_END_WORK -> {
                handleEndWork()
            }
            ACTION_START_WORK -> {
                handleStartWork()
            }
        }

        if (!PermissionHelper.canDrawOverlays(this)) {
            app.prefs.floatingEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()
        if (bubbleView == null) {
            createBubbleOverlay()
        }
        refreshOverlayContent()
        updateNotification()
        lastNotifUpdateMs = System.currentTimeMillis()
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, 1000L)
        app.prefs.floatingEnabled = true
        return START_STICKY
    }

    override fun onDataChanged() {
        refreshOverlayContent()
        updateNotification()
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this, 100, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val activeShift = app.db.getAnyActiveShift()
        val jobName = if (activeShift != null) {
            app.db.getJob(activeShift.jobId)?.name ?: "Work"
        } else {
            app.db.getJob(app.prefs.selectedJobId)?.name ?: "WorkLog"
        }

        val builder = NotificationCompat.Builder(this, WorkLogApp.CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_notif_timer)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)

        if (activeShift == null) {
            builder.setContentTitle("$jobName • Idle")
                .setContentText("Tap floating bubble to start tracking")
            val startPi = serviceActionPi(ACTION_START_WORK, 101)
            val hidePi = serviceActionPi(ACTION_STOP, 102)
            builder.addAction(0, getString(R.string.start_work), startPi)
            builder.addAction(0, "Hide bubble", hidePi)
        } else {
            val worked = activeShift.workedMs()
            val statusTxt = if (activeShift.status == ShiftStatus.PAUSED) "On break" else "Running"
            builder.setContentTitle("$jobName • $statusTxt")
                .setContentText("${TimeFormatters.formatHrMinPlain(worked)} • ${TimeFormatters.formatIncome(activeShift.income(), activeShift.currencySnapshot)}")
            if (activeShift.status == ShiftStatus.RUNNING) {
                builder.setUsesChronometer(true)
                builder.setWhen(System.currentTimeMillis() - worked)
                builder.addAction(0, getString(R.string.take_break), serviceActionPi(ACTION_TOGGLE_PAUSE, 103))
            } else {
                builder.addAction(0, getString(R.string.resume_short), serviceActionPi(ACTION_TOGGLE_PAUSE, 103))
            }
            builder.addAction(0, getString(R.string.end_work), serviceActionPi(ACTION_END_WORK, 104))
        }
        return builder.build()
    }

    private fun updateNotification() {
        if (!PermissionHelper.hasNotificationPermission(this)) return
        val nm = getSystemService(android.app.NotificationManager::class.java) ?: return
        nm.notify(NOTIF_ID, buildNotification())
    }

    private fun serviceActionPi(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, FloatingTimerService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this, reqCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun usableBounds(): Rect {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars()
            )
            Rect(
                insets.left,
                insets.top,
                metrics.bounds.width() - insets.right,
                metrics.bounds.height() - insets.bottom
            )
        } else {
            val dm = resources.displayMetrics
            val statusBarH = dp(28)
            val navBarH = dp(48)
            Rect(0, statusBarH, dm.widthPixels, dm.heightPixels - navBarH)
        }
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun createBubbleOverlay() {
        val view = themedInflater.inflate(R.layout.overlay_bubble, null)
        bubbleRing = view.findViewById(R.id.bubble_ring_view)

        val bounds = usableBounds()
        val bubblePx = dp(66)
        val initX = if (app.prefs.bubbleX >= 0) {
            app.prefs.bubbleX.coerceIn(0, (bounds.width() - bubblePx).coerceAtLeast(0))
        } else {
            (bounds.width() - bubblePx - dp(6)).coerceAtLeast(0)
        }
        val initY = if (app.prefs.bubbleY >= 0) {
            app.prefs.bubbleY.coerceIn(bounds.top, (bounds.bottom - bubblePx).coerceAtLeast(bounds.top))
        } else {
            bounds.top + (bounds.height() / 3)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initX
            y = initY
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startRawX = 0f
        var startRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startRawX
                    val dy = event.rawY - startRawY
                    if (!dragging && hypot(dx, dy) > touchSlop) {
                        dragging = true
                        hidePopup()
                        showDismissTarget()
                    }
                    if (dragging) {
                        val b = usableBounds()
                        val w = if (view.width > 0) view.width else bubblePx
                        val h = if (view.height > 0) view.height else bubblePx
                        params.x = (startX + dx.toInt()).coerceIn(0, (b.width() - w).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(b.top, (b.bottom - h).coerceAtLeast(b.top))
                        safeUpdateView(view, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val droppedOnDismiss = isNearDismissTarget(event.rawX, event.rawY)
                        hideDismissTarget()
                        if (droppedOnDismiss) {
                            app.prefs.floatingEnabled = false
                            stopSelf()
                        } else {
                            snapBubbleToEdge(view, params)
                        }
                    } else {
                        if (isPopupShowing) hidePopup() else showPopup()
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(view, params)
            bubbleView = view
            bubbleParams = params
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun snapBubbleToEdge(view: View, params: WindowManager.LayoutParams) {
        val b = usableBounds()
        val w = if (view.width > 0) view.width else dp(66)
        val margin = dp(4)
        val targetX = if (params.x + w / 2 < b.width() / 2) {
            margin
        } else {
            (b.width() - w - margin).coerceAtLeast(margin)
        }
        val startX = params.x
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(startX, targetX).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                safeUpdateView(view, params)
            }
            start()
        }
        app.prefs.bubbleX = targetX
        app.prefs.bubbleY = params.y
    }

    @SuppressLint("InflateParams")
    private fun showDismissTarget() {
        if (isDismissShowing) return
        val view = themedInflater.inflate(R.layout.overlay_dismiss_target, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(42)
        }
        try {
            windowManager.addView(view, params)
            dismissView = view
            dismissParams = params
            isDismissShowing = true
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun isNearDismissTarget(rawX: Float, rawY: Float): Boolean {
        val dm = resources.displayMetrics
        val targetX = dm.widthPixels / 2f
        val targetY = dm.heightPixels - dp(92).toFloat()
        return abs(rawX - targetX) < dp(68) && abs(rawY - targetY) < dp(78)
    }

    private fun hideDismissTarget() {
        if (!isDismissShowing) return
        dismissView?.let { safeRemoveView(it) }
        dismissView = null
        dismissParams = null
        isDismissShowing = false
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun showPopup() {
        if (isPopupShowing) return
        val view = themedInflater.inflate(R.layout.overlay_popup, null)

        view.findViewById<ImageButton>(R.id.btn_popup_close).setOnClickListener {
            hidePopup()
        }
        view.findViewById<MaterialButton>(R.id.btn_popup_start).setOnClickListener {
            handleStartWork()
        }
        view.findViewById<MaterialButton>(R.id.btn_popup_break_resume).setOnClickListener {
            handleTogglePause()
        }
        view.findViewById<MaterialButton>(R.id.btn_popup_end).setOnClickListener {
            handleEndWork()
        }
        view.findViewById<MaterialButton>(R.id.btn_popup_open_app).setOnClickListener {
            hidePopup()
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(intent)
        }

        val b = usableBounds()
        val popupW = resources.getDimensionPixelSize(R.dimen.wl_popup_width)
        val estimatedH = dp(215)
        val bp = bubbleParams
        val bx = bp?.x ?: dp(16)
        val by = bp?.y ?: (b.top + dp(120))

        val px = if (bx > b.width() / 2) {
            (b.width() - popupW - dp(12)).coerceAtLeast(dp(12))
        } else {
            dp(12)
        }
        val py = if (by + dp(72) + estimatedH < b.bottom) {
            by + dp(70)
        } else {
            (by - estimatedH - dp(8)).coerceAtLeast(b.top + dp(8))
        }

        val params = WindowManager.LayoutParams(
            popupW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = px
            y = py
        }

        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                hidePopup()
                true
            } else {
                false
            }
        }

        try {
            windowManager.addView(view, params)
            popupView = view
            popupParams = params
            isPopupShowing = true
            refreshOverlayContent()
        } catch (_: Exception) {
            isPopupShowing = false
        }
    }

    private fun hidePopup() {
        if (!isPopupShowing) return
        popupView?.let { safeRemoveView(it) }
        popupView = null
        popupParams = null
        isPopupShowing = false
    }

    private fun refreshOverlayContent() {
        val active = app.db.getAnyActiveShift()
        val selectedJob = if (active != null) {
            app.db.getJob(active.jobId)
        } else {
            app.db.getJob(app.prefs.selectedJobId) ?: app.db.getAllJobs().firstOrNull()
        }
        val elapsed = active?.workedMs() ?: 0L
        bubbleRing?.setState(elapsed, active?.status)

        val pv = popupView ?: return
        pv.findViewById<TextView>(R.id.tv_popup_job).text = selectedJob?.name ?: "WorkLog"

        val statusTv = pv.findViewById<TextView>(R.id.tv_popup_status)
        val timerTv = pv.findViewById<TextView>(R.id.tv_popup_timer)
        val incomeTv = pv.findViewById<TextView>(R.id.tv_popup_income)
        val btnStart = pv.findViewById<MaterialButton>(R.id.btn_popup_start)
        val layoutActive = pv.findViewById<LinearLayout>(R.id.layout_popup_active)
        val btnBreakResume = pv.findViewById<MaterialButton>(R.id.btn_popup_break_resume)

        if (active == null) {
            statusTv.text = getString(R.string.status_idle)
            statusTv.setTextColor(ContextCompat.getColor(this, R.color.wl_text_secondary))
            timerTv.text = "00:00:00"
            val rateTxt = selectedJob?.let { "Rate: ${TimeFormatters.formatIncome(it.hourlyRate, it.currency)}/hr" } ?: ""
            incomeTv.text = rateTxt
            btnStart.visibility = View.VISIBLE
            layoutActive.visibility = View.GONE
        } else {
            val isPaused = active.status == ShiftStatus.PAUSED
            statusTv.text = if (isPaused) getString(R.string.status_break) else getString(R.string.status_started)
            statusTv.setTextColor(
                ContextCompat.getColor(this, if (isPaused) R.color.wl_ring_min else R.color.wl_accent_blue)
            )
            timerTv.text = TimeFormatters.formatHms(elapsed)
            incomeTv.text = TimeFormatters.formatIncome(active.income(), active.currencySnapshot)
            btnStart.visibility = View.GONE
            layoutActive.visibility = View.VISIBLE
            btnBreakResume.text = if (isPaused) getString(R.string.resume_short) else getString(R.string.take_break)
        }
    }

    private fun handleStartWork() {
        val existing = app.db.getAnyActiveShift()
        if (existing != null) return
        val job = app.db.getJob(app.prefs.selectedJobId) ?: app.db.getAllJobs().firstOrNull() ?: return
        app.prefs.selectedJobId = job.id
        app.db.startNewShift(job)
        AppStateNotifier.notifyDataChanged()
    }

    private fun handleTogglePause() {
        val active = app.db.getAnyActiveShift() ?: return
        if (active.status == ShiftStatus.RUNNING) {
            app.db.pauseShift(active)
        } else if (active.status == ShiftStatus.PAUSED) {
            app.db.resumeShift(active)
        }
        AppStateNotifier.notifyDataChanged()
    }

    private fun handleEndWork() {
        val active = app.db.getAnyActiveShift() ?: return
        app.db.endShift(active)
        AppStateNotifier.notifyDataChanged()
    }

    private fun safeUpdateView(view: View, params: WindowManager.LayoutParams) {
        try {
            if (view.isAttachedToWindow) windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // Ignored
        }
    }

    private fun safeRemoveView(view: View) {
        try {
            windowManager.removeView(view)
        } catch (_: IllegalArgumentException) {
            // Ignored
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        snapAnimator?.cancel()
        AppStateNotifier.unregister(this)
        hidePopup()
        hideDismissTarget()
        bubbleView?.let { safeRemoveView(it) }
        bubbleView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIF_ID = 1001
        const val ACTION_START = "com.worklog.tracker.ACTION_BUBBLE_START"
        const val ACTION_STOP = "com.worklog.tracker.ACTION_BUBBLE_STOP"
        const val ACTION_START_WORK = "com.worklog.tracker.ACTION_WORK_START"
        const val ACTION_TOGGLE_PAUSE = "com.worklog.tracker.ACTION_WORK_TOGGLE_PAUSE"
        const val ACTION_END_WORK = "com.worklog.tracker.ACTION_WORK_END"

        fun start(context: Context) {
            val intent = Intent(context, FloatingTimerService::class.java).apply { action = ACTION_START }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingTimerService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }
}
