package com.usbsmartconnect.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.usbsmartconnect.app.UsbSmartConnectApp
import com.usbsmartconnect.app.core.constants.NotificationIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps the process alive so the runtime-registered USB receivers keep working in the background. */
class UsbMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container by lazy { UsbSmartConnectApp.container(this) }
    private var promoted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!promoted && !promote()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun promote(): Boolean {
        val notification = container.notifier.monitorNotification(container.coordinator.state.value.phase, false)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NotificationIds.MONITOR, notification, type)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Foreground start refused", e)
            return false
        }
        promoted = true
        running.value = true
        container.monitor.acquire(this)
        scope.launch {
            combine(
                container.coordinator.state.map { it.phase },
                container.settings.settings.map { it.detailedStatusNotification },
                ::Pair,
            ).distinctUntilChanged().collect { (phase, detailed) -> container.notifier.updateMonitor(phase, detailed) }
        }
        scope.launch {
            container.settings.settings.collect { if (!it.monitoringEnabled) stopSelf() }
        }
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        container.monitor.release(this)
        running.value = false
        super.onDestroy()
    }

    companion object {
        private const val TAG = "UsbMonitorService"
        private val running = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = running.asStateFlow()

        /** Returns false when Android does not allow a foreground service start right now. */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, UsbMonitorService::class.java))
            true
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Service start refused", e)
            false
        }
    }
}
