package com.usbsmartconnect.app.domain.usecase

import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.data.repository.UsbSource
import com.usbsmartconnect.app.domain.model.PortState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

enum class Readiness {
    READY,

    /** Plugged in, but no host has configured the phone. Allowed, as some devices never report it. */
    USB_STATE_UNVERIFIED,
    CONNECTION_LOST,
}

/** Waits, for a bounded time, until the computer has finished setting up the USB connection. */
class UsbReadiness(private val usb: UsbSource, private val waitMillis: Long = ConnectionTiming.USB_READY) {
    fun isReady(): Boolean = usb.port.value == PortState.CONFIGURED

    suspend fun await(): Readiness {
        usb.reconcile()
        withTimeoutOrNull(waitMillis) { usb.port.first { it == PortState.CONFIGURED } }
        return when (usb.port.value) {
            PortState.CONFIGURED -> Readiness.READY
            PortState.UNKNOWN, PortState.UNPLUGGED -> Readiness.CONNECTION_LOST
            PortState.POWER_ONLY, PortState.ENUMERATING -> Readiness.USB_STATE_UNVERIFIED
        }
    }
}
