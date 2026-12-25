package com.usbsmartconnect.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.usbsmartconnect.app.domain.usecase.UsbSnapshot

/**
 * Turns power, USB and tethering broadcasts into [UsbSnapshot]s. It must be registered at runtime:
 * Android 8+ does not deliver these broadcasts to receivers declared in the manifest.
 */
class UsbConnectionReceiver(
    private val onPlugEvent: () -> Unit,
    private val onUpdate: ((UsbSnapshot) -> UsbSnapshot) -> Unit,
) : BroadcastReceiver() {

    /** Registers and immediately applies the current (sticky) values. */
    fun register(context: Context) {
        ContextCompat.registerReceiver(
            context,
            this,
            IntentFilter(ACTION_USB_STATE),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // Tethering runs in the network stack process under its own uid, not as "system", so Android
        // withholds this broadcast from non-exported receivers. Only the system may send it.
        ContextCompat.registerReceiver(
            context,
            this,
            IntentFilter(ACTION_TETHER_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )
        refresh(context)
        // Battery level changes often; only the plug and unplug events are worth waking up for.
        val power = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(
            context,
            this,
            power,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Applies the latest values the system holds, without waiting for an event. */
    fun refresh(context: Context) {
        for (action in listOf(Intent.ACTION_BATTERY_CHANGED, ACTION_USB_STATE, ACTION_TETHER_STATE_CHANGED)) {
            context.applicationContext.registerReceiver(null, IntentFilter(action))?.let(::handle)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        handle(intent)
        // The plug type is not part of the power events, so read the battery state alongside them.
        context.applicationContext
            .registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.let(::handle)
        if (intent.action == Intent.ACTION_POWER_DISCONNECTED) {
            // The battery broadcast can lag behind the unplug event.
            onUpdate { it.copy(pluggedUsb = false, pluggedOther = false) }
        }
        if (intent.action == Intent.ACTION_POWER_DISCONNECTED || intent.action == Intent.ACTION_POWER_CONNECTED) {
            onPlugEvent()
        }
    }

    private fun handle(intent: Intent) {
        when (intent.action) {
            ACTION_USB_STATE -> {
                val connected = intent.getBooleanExtra("connected", false)
                val function = intent.getBooleanExtra("rndis", false) || intent.getBooleanExtra("ncm", false)
                // Not every build reports it; without it, "connected" is the best evidence there is.
                val configured = if (intent.hasExtra("configured")) intent.getBooleanExtra("configured", false) else null
                onUpdate { it.copy(dataConnected = connected, configured = configured, tetherFunction = function) }
            }
            ACTION_TETHER_STATE_CHANGED -> {
                val active = intent.getStringArrayListExtra(EXTRA_ACTIVE_TETHER)
                onUpdate { it.copy(tetheredInterfaces = active?.toList()) }
            }
            Intent.ACTION_BATTERY_CHANGED -> {
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val usb = plugged and BatteryManager.BATTERY_PLUGGED_USB != 0
                onUpdate { it.copy(pluggedUsb = usb, pluggedOther = plugged != 0 && !usb) }
            }
        }
    }

    private companion object {
        // Sent by the platform but not part of the public SDK; absence is handled as "unknown".
        const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
        const val ACTION_TETHER_STATE_CHANGED = "android.net.conn.TETHER_STATE_CHANGED"
        const val EXTRA_ACTIVE_TETHER = "tetherArray"
    }
}
