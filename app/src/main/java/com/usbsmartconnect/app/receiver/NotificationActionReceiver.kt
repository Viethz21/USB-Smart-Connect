package com.usbsmartconnect.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.usbsmartconnect.app.UsbSmartConnectApp
import com.usbsmartconnect.app.core.constants.IntentActions
import com.usbsmartconnect.app.core.constants.NotificationIds
import com.usbsmartconnect.app.domain.statemachine.MachineEvent
import kotlinx.coroutines.launch

/** Not exported: only this app's own notifications can reach it. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = UsbSmartConnectApp.container(context)
        val sessionId = intent.getLongExtra(IntentActions.EXTRA_SESSION, 0)
        when (intent.action) {
            IntentActions.DECLINE -> {
                // Close it even if the session is already gone and the event is ignored.
                NotificationManagerCompat.from(context).cancel(NotificationIds.PROMPT)
                container.coordinator.send(MachineEvent.Declined(sessionId))
            }
            IntentActions.DISMISS -> container.coordinator.send(MachineEvent.PromptDismissed(sessionId))
            IntentActions.STOP_MONITORING -> {
                val pending = goAsync()
                container.scope.launch {
                    container.settings.update { it.copy(monitoringEnabled = false) }
                    pending.finish()
                }
            }
        }
    }
}
