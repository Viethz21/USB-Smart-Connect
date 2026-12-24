package com.usbsmartconnect.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.usbsmartconnect.app.UsbSmartConnectApp
import com.usbsmartconnect.app.service.UsbMonitorService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val isBoot = intent.action == Intent.ACTION_BOOT_COMPLETED
        if (!isBoot && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val container = UsbSmartConnectApp.container(context)
        val pending = goAsync()
        container.scope.launch {
            val settings = container.settings.settings.first()
            if (settings.monitoringEnabled && (settings.startOnBoot || !isBoot)) {
                UsbMonitorService.start(context.applicationContext)
            }
            pending.finish()
        }
    }
}
