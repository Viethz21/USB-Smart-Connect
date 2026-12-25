package com.usbsmartconnect.app.notification

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.usbsmartconnect.app.UsbSmartConnectApp
import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.core.constants.IntentActions
import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.statemachine.MachineEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Invisible activity behind the "Yes" action and the Quick Settings tile. While it is on top, the
 * app may open Settings without violating background activity start rules.
 */
class ControlActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        if (savedInstanceState != null) {
            finish()
            return
        }
        val container = UsbSmartConnectApp.container(this)
        val coordinator = container.coordinator
        container.monitor.acquire(this)
        lifecycleScope.launch {
            // A freshly started process needs a moment to restore the session and read the port.
            withTimeoutOrNull(ConnectionTiming.USB_READY) { coordinator.state.first { it.sessionId != 0L } }
            when (intent.action) {
                IntentActions.ACCEPT ->
                    coordinator.send(MachineEvent.Accepted(intent.getLongExtra(IntentActions.EXTRA_SESSION, 0)))
                IntentActions.RETRY -> coordinator.send(
                    MachineEvent.ControlRequested(true, intent.getLongExtra(IntentActions.EXTRA_SESSION, 0)),
                )
                IntentActions.TOGGLE -> {
                    val active = coordinator.state.value.phase == ConnectionPhase.TETHERING_ACTIVE
                    coordinator.send(MachineEvent.ControlRequested(enable = !active))
                }
            }
            val started = withTimeoutOrNull(1_000) { coordinator.state.first { it.busy } } != null
            if (started) {
                withTimeoutOrNull(ConnectionTiming.OPERATION_DEADLINE + 1_000) { coordinator.state.first { !it.busy } }
                delay(300)
            }
            finish()
        }
    }

    override fun onStop() {
        super.onStop()
        // Settings is now in front, or the user left.
        finish()
    }

    override fun onDestroy() {
        UsbSmartConnectApp.container(this).monitor.release(this)
        super.onDestroy()
    }

    companion object {
        fun intent(context: Context, action: String, sessionId: Long = 0): Intent =
            Intent(context, ControlActivity::class.java)
                .setAction(action)
                .putExtra(IntentActions.EXTRA_SESSION, sessionId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
