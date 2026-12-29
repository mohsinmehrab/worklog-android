package com.worklog.tracker.data

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

object AppStateNotifier {
    interface Listener {
        fun onDataChanged()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<Listener>()

    fun register(listener: Listener) {
        listeners.add(listener)
    }

    fun unregister(listener: Listener) {
        listeners.remove(listener)
    }

    fun notifyDataChanged() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            listeners.forEach { it.onDataChanged() }
        } else {
            mainHandler.post { listeners.forEach { it.onDataChanged() } }
        }
    }
}
