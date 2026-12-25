package com.usbsmartconnect.app.tethering

import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.data.repository.ControlExecutor
import com.usbsmartconnect.app.data.repository.SettingsRepository
import com.usbsmartconnect.app.data.repository.UsbSource
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.ControlStep
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.usecase.ChooseMethods
import com.usbsmartconnect.app.domain.usecase.Readiness
import com.usbsmartconnect.app.domain.usecase.UsbReadiness
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs one authorized request: waits until the system is ready, tries the configured methods in
 * order, and reports success only after reading the state back. Transient failures are retried a
 * few times within one deadline, and never while the actual state is unknown after an action.
 */
class TetheringExecutor(
    controllers: List<TetheringController>,
    private val usb: UsbSource,
    private val settings: SettingsRepository,
) : ControlExecutor {
    private val byMethod = controllers.associateBy { it.method }
    private val readiness = UsbReadiness(usb)

    override suspend fun execute(enable: Boolean, onStep: (ControlStep, Int) -> Unit): ControlOutcome {
        val operation = Operation(enable, onStep)
        withTimeoutOrNull(ConnectionTiming.OPERATION_DEADLINE) { operation.run() }?.let { return it }
        return operation.afterDeadline()
    }

    /** What one attempt led to. [repeatable] means another attempt may help and cannot do harm. */
    private class Attempt(val outcome: ControlOutcome, val repeatable: Boolean = false)

    private inner class Operation(private val enable: Boolean, private val onStep: (ControlStep, Int) -> Unit) {
        private val target = if (enable) TetherStatus.ACTIVE else TetherStatus.INACTIVE
        private val opposite = if (enable) TetherStatus.INACTIVE else TetherStatus.ACTIVE
        private var number = 1

        /** The method that last changed something; its effect may still be on the way. */
        private var actedBy: ControlMethod? = null
        private var lastFailure: ControlOutcome? = null

        suspend fun run(): ControlOutcome {
            while (true) {
                val attempt = attempt()
                if (!attempt.repeatable || number == ConnectionTiming.MAX_ATTEMPTS) return attempt.outcome
                lastFailure = attempt.outcome
                onStep(ControlStep.RETRY_WAIT, number + 1)
                delay(ConnectionTiming.RETRY_DELAYS[number - 1])
                number++
            }
        }

        fun afterDeadline(): ControlOutcome {
            usb.reconcile()
            val method = actedBy
            return when {
                usb.tether.value == target -> ControlOutcome.Verified(method)
                method != null -> ControlOutcome.Unverified(method, ControlError.NOT_VERIFIED)
                else -> lastFailure ?: ControlOutcome.Failed(null, ControlError.TIMEOUT)
            }
        }

        private suspend fun attempt(): Attempt {
            usb.reconcile()
            if (usb.tether.value == target) return Attempt(ControlOutcome.Verified(actedBy))
            if (!readiness.isReady()) onStep(ControlStep.WAITING_FOR_USB, number)
            if (readiness.await() == Readiness.CONNECTION_LOST) {
                return Attempt(ControlOutcome.Failed(null, ControlError.USB_NOT_CONNECTED))
            }
            // The previous action may have worked in the meantime.
            if (usb.tether.value == target) return Attempt(ControlOutcome.Verified(actedBy))
            actedBy?.let { method ->
                // Acting again on an unknown state could undo a change that is still settling.
                if (usb.tether.value != opposite) return verify(method, switchAgrees = false)
            }

            var failure: ControlOutcome.Failed? = null
            for (method in ChooseMethods(settings.settings.first().method)) {
                val controller = byMethod[method] ?: continue
                var unavailable = controller.unavailableReason()
                if (unavailable == ControlError.ACCESSIBILITY_NOT_READY) {
                    onStep(ControlStep.WAITING_FOR_ACCESSIBILITY, number)
                    unavailable = controller.awaitAvailable()
                }
                if (unavailable != null) {
                    failure = failure ?: ControlOutcome.Failed(method, unavailable)
                    continue
                }
                onStep(ControlStep.ACTING, number)
                when (val result = controller.setEnabled(enable)) {
                    is ActionResult.Done -> {
                        actedBy = method
                        return verify(method, switchAgrees = result.switchState == enable)
                    }
                    is ActionResult.NeedsUser -> return Attempt(ControlOutcome.Unverified(method, result.reason))
                    is ActionResult.Failed -> {
                        failure = ControlOutcome.Failed(method, result.error, result.detail)
                        if (result.acted) {
                            actedBy = method
                            usb.reconcile()
                            // Only a confirmed "nothing changed" justifies a second action.
                            return if (usb.tether.value == opposite) Attempt(failure, result.transient) else verify(method, false)
                        }
                        if (result.transient) return Attempt(failure, repeatable = true)
                        if (result.final) return Attempt(failure)
                    }
                }
            }
            return Attempt(failure ?: ControlOutcome.Failed(null, ControlError.METHOD_UNSUPPORTED))
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        private suspend fun verify(method: ControlMethod, switchAgrees: Boolean): Attempt {
            onStep(ControlStep.VERIFYING, number)
            usb.reconcile()
            val reached = withTimeoutOrNull(ConnectionTiming.VERIFY) {
                usb.tether.mapLatest { status ->
                    when {
                        status == target -> true
                        // Waiting on is pointless once the old state has clearly persisted.
                        status == opposite && !switchAgrees -> {
                            delay(ConnectionTiming.NO_EFFECT)
                            false
                        }
                        else -> awaitCancellation()
                    }
                }.first()
            }
            usb.reconcile()
            val status = usb.tether.value
            return when {
                status == target -> Attempt(ControlOutcome.Verified(method))
                // The system's own switch is a valid reading when the system reports nothing else.
                switchAgrees && status == TetherStatus.UNKNOWN -> Attempt(ControlOutcome.Verified(method))
                else -> Attempt(
                    ControlOutcome.Unverified(method, ControlError.NOT_VERIFIED),
                    repeatable = reached == false && status == opposite,
                )
            }
        }
    }
}
