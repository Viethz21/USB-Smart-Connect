package com.usbsmartconnect.app.domain.usecase

import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.MethodPreference
import com.usbsmartconnect.app.domain.model.PortState
import com.usbsmartconnect.app.domain.model.TetherStatus

/** Raw facts read from the battery and USB_STATE broadcasts. Null means "not reported". */
data class UsbSnapshot(
    val pluggedUsb: Boolean = false,
    val pluggedOther: Boolean = false,
    val dataConnected: Boolean? = null,
    /** The host finished enumeration. Null when the system does not say. */
    val configured: Boolean? = null,
    val tetherFunction: Boolean? = null,
    /** Interfaces the system reports as tethered; null when the system reported nothing. */
    val tetheredInterfaces: List<String>? = null,
)

object ClassifyLink {
    operator fun invoke(snapshot: UsbSnapshot): LinkKind = when {
        // Some computer ports (CDP) are reported as AC power, so the data link wins over the power type.
        snapshot.dataConnected == true -> LinkKind.USB_DATA
        snapshot.pluggedUsb -> LinkKind.USB_POWER_ONLY
        snapshot.pluggedOther -> LinkKind.CHARGER
        else -> LinkKind.NONE
    }

    /** How long a new link must hold before it is acted on. */
    fun settleMillis(kind: LinkKind): Long = when (kind) {
        LinkKind.USB_DATA -> ConnectionTiming.SETTLE_DATA
        LinkKind.NONE -> ConnectionTiming.SETTLE_NONE
        LinkKind.USB_POWER_ONLY, LinkKind.CHARGER -> ConnectionTiming.SETTLE_POWER
    }
}

object ReadPortState {
    operator fun invoke(snapshot: UsbSnapshot): PortState = when {
        snapshot.dataConnected == true ->
            if (snapshot.configured == false) PortState.ENUMERATING else PortState.CONFIGURED
        snapshot.pluggedUsb || snapshot.pluggedOther -> PortState.POWER_ONLY
        else -> PortState.UNPLUGGED
    }
}

object ReadTetherStatus {
    private val usbInterface = Regex("^(rndis|usb|ncm)\\d+$")

    operator fun invoke(snapshot: UsbSnapshot): TetherStatus {
        val interfaces = snapshot.tetheredInterfaces
        return when {
            interfaces != null && interfaces.any(usbInterface::matches) -> TetherStatus.ACTIVE
            // The USB function is a precondition for tethering, so its absence is conclusive.
            snapshot.tetherFunction == false -> TetherStatus.INACTIVE
            // Function selected but no USB interface reported: starting up, or an unknown name.
            snapshot.tetherFunction == true -> TetherStatus.UNKNOWN
            interfaces != null -> TetherStatus.INACTIVE
            else -> TetherStatus.UNKNOWN
        }
    }
}

object ChooseMethods {
    /** Ordered methods to try. Settings is always last, so there is always a fallback. */
    operator fun invoke(preference: MethodPreference): List<ControlMethod> = when (preference) {
        MethodPreference.AUTOMATIC ->
            listOf(ControlMethod.NATIVE, ControlMethod.SHIZUKU, ControlMethod.ACCESSIBILITY, ControlMethod.SETTINGS)
        MethodPreference.SHIZUKU -> listOf(ControlMethod.SHIZUKU, ControlMethod.SETTINGS)
        MethodPreference.ACCESSIBILITY -> listOf(ControlMethod.ACCESSIBILITY, ControlMethod.SETTINGS)
        MethodPreference.SETTINGS -> listOf(ControlMethod.SETTINGS)
    }
}
