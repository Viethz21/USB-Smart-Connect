package com.usbsmartconnect.app.tethering

import com.usbsmartconnect.app.data.repository.ControlExecutor
import com.usbsmartconnect.app.data.repository.SettingsRepository
import com.usbsmartconnect.app.data.repository.UsbSource
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.usecase.ChooseMethods
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Tries the configured methods in order and only reports success after reading the state back. */
class TetheringExecutor(
    controllers: List<TetheringController>,
    private val usb: UsbSource,
    private val settings: SettingsRepository,
    private val verifyMillis: Long = 8_000,
) : ControlExecutor {
    private val byMethod = controllers.associateBy { it.method }

    override suspend fun execute(enable: Boolean, onStarted: () -> Unit): ControlOutcome {
        val link = usb.link.value
        if (link == null || link == LinkKind.NONE) {
            return ControlOutcome.Failed(null, ControlError.USB_NOT_CONNECTED)
        }
        val target = if (enable) TetherStatus.ACTIVE else TetherStatus.INACTIVE
        if (usb.tether.value == target) return ControlOutcome.Verified(null)

        var started = false
        var lastFailure: ControlOutcome.Failed? = null
        for (method in ChooseMethods(settings.settings.first().method)) {
            val controller = byMethod[method] ?: continue
            val unavailable = controller.unavailableReason()
            if (unavailable != null) {
                lastFailure = lastFailure ?: ControlOutcome.Failed(method, unavailable)
                continue
            }
            if (!started) {
                started = true
                onStarted()
            }
            when (val result = controller.setEnabled(enable)) {
                is ActionResult.Done -> return verify(method, target, result.switchState == enable)
                is ActionResult.NeedsUser -> return ControlOutcome.Unverified(method, result.reason)
                is ActionResult.Failed -> {
                    lastFailure = ControlOutcome.Failed(method, result.error, result.detail)
                    if (result.final) return lastFailure
                }
            }
        }
        return lastFailure ?: ControlOutcome.Failed(null, ControlError.METHOD_UNSUPPORTED)
    }

    private suspend fun verify(method: ControlMethod, target: TetherStatus, switchAgrees: Boolean): ControlOutcome {
        val reached = withTimeoutOrNull(verifyMillis) { usb.tether.first { it == target } } != null
        return when {
            reached -> ControlOutcome.Verified(method)
            // The system's own switch is a valid reading when the system reports nothing else.
            switchAgrees && usb.tether.value == TetherStatus.UNKNOWN -> ControlOutcome.Verified(method)
            else -> ControlOutcome.Unverified(method, ControlError.NOT_VERIFIED)
        }
    }
}
