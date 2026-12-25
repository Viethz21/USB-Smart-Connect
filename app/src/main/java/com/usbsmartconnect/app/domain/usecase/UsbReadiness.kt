package com.usbsmartconnect.app.domain.usecase

import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.data.repository.UsbSource
import com.usbsmartconnect.app.domain.model.PortState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withTimeoutOrNull

enum class Readiness {
    READY,

    /** Plugged in, but no host has configured the phone. Allowed, as some devices never report it. */
    USB_STATE_UNVERIFIED,
    CONNECTION_LOST,
}

/** True once a plugged-in port has stayed the same for [ConnectionTiming.USB_STEADY]. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<PortState>.steady(): Flow<Boolean> = transformLatest { state ->
    emit(false)
    if (state != PortState.UNKNOWN && state != PortState.UNPLUGGED) {
        delay(ConnectionTiming.USB_STEADY)
        emit(true)
    }
}

/** Waits, for a bounded time, until the USB connection has stopped changing. */
class UsbReadiness(private val usb: UsbSource, private val waitMillis: Long = ConnectionTiming.USB_READY) {
    fun isReady(): Boolean = usb.steady.value

    suspend fun await(): Readiness {
        usb.reconcile()
        withTimeoutOrNull(waitMillis) { usb.steady.first { it } }
        return when (usb.port.value) {
            PortState.CONFIGURED -> Readiness.READY
            PortState.UNKNOWN, PortState.UNPLUGGED -> Readiness.CONNECTION_LOST
            PortState.POWER_ONLY, PortState.ENUMERATING -> Readiness.USB_STATE_UNVERIFIED
        }
    }
}
