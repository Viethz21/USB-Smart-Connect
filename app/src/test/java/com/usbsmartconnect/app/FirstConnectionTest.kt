package com.usbsmartconnect.app

import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.data.diagnostics.DiagnosticLog
import com.usbsmartconnect.app.data.repository.ConnectionCoordinator
import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.ControlStep
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.PortState
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.statemachine.MachineEvent
import com.usbsmartconnect.app.domain.statemachine.MachineState
import com.usbsmartconnect.app.domain.usecase.LinkSettler
import com.usbsmartconnect.app.domain.usecase.ReadPortState
import com.usbsmartconnect.app.domain.usecase.SessionContinuity
import com.usbsmartconnect.app.domain.usecase.UsbSnapshot
import com.usbsmartconnect.app.domain.usecase.steady
import com.usbsmartconnect.app.tethering.ActionResult
import com.usbsmartconnect.app.tethering.TetheringController
import com.usbsmartconnect.app.tethering.TetheringExecutor
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Conditions that only occur, or mostly occur, on the first connection. Time is virtual. */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstConnectionTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val usb = FakeUsb()
    private val settings = FakeSettings(AppSettings(monitoringEnabled = true))
    private val notifier = FakeNotifier()
    private val sessions = FakeSessions()
    private val steps = mutableListOf<Pair<ControlStep, Int>>()

    private fun executor(vararg controllers: TetheringController) =
        TetheringExecutor(controllers.toList(), usb, settings)

    private suspend fun TetheringExecutor.enable() = execute(true) { step, attempt -> steps += step to attempt }

    private fun accessibility(action: suspend (Boolean) -> ActionResult) =
        FakeController(ControlMethod.ACCESSIBILITY, action = action)

    private fun working() = accessibility {
        usb.tether.value = TetherStatus.ACTIVE
        ActionResult.Done(true)
    }

    private fun TestScope.connected(vararg controllers: TetheringController): ConnectionCoordinator {
        val coordinator = ConnectionCoordinator(
            backgroundScope, usb, settings, notifier, executor(*controllers), FakeHistory(), sessions,
            isLocked = { false }, now = { 0 }, clock = { currentTime },
        )
        coordinator.start()
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        return coordinator
    }

    /** 1.0.0 failed at once with USB_NOT_CONNECTED when "Yes" started a new process. */
    @Test
    fun `waits for the first usb reading instead of failing`() = runTest {
        usb.port.value = PortState.UNKNOWN
        usb.steady.value = false
        backgroundScope.launch {
            delay(600)
            usb.port.value = PortState.CONFIGURED
            usb.steady.value = true
        }
        val controller = working()
        assertEquals(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY), executor(controller).enable())
        assertEquals(ControlStep.WAITING_FOR_USB to 1, steps.first())
    }

    @Test
    fun `acts only after the connection has become steady`() = runTest {
        usb.steady.value = false
        backgroundScope.launch {
            delay(1_200)
            usb.steady.value = true
        }
        var actedAt = 0L
        executor(accessibility {
            actedAt = currentTime
            usb.tether.value = TetherStatus.ACTIVE
            ActionResult.Done(true)
        }).enable()
        assertEquals(1_200, actedAt)
    }

    @Test
    fun `a port that never becomes steady still gets one try`() = runTest {
        usb.port.value = PortState.POWER_ONLY
        usb.steady.value = false
        assertEquals(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY), executor(working()).enable())
        assertEquals(ConnectionTiming.USB_READY, currentTime)
    }

    @Test
    fun `no cable means no action`() = runTest {
        usb.port.value = PortState.UNPLUGGED
        usb.steady.value = false
        val controller = working()
        assertEquals(ControlOutcome.Failed(null, ControlError.USB_NOT_CONNECTED), executor(controller).enable())
        assertEquals(0, controller.calls)
    }

    @Test
    fun `a switch that is grey at first is retried in the same session`() = runTest {
        var calls = 0
        val controller = accessibility {
            if (++calls < 3) {
                ActionResult.Failed(ControlError.SWITCH_DISABLED, final = true, transient = true)
            } else {
                usb.tether.value = TetherStatus.ACTIVE
                ActionResult.Done(true)
            }
        }
        val c = connected(controller)
        c.send(MachineEvent.Accepted(c.state.value.sessionId))
        runCurrent()
        assertEquals(ConnectionPhase.RETRY_WAIT, c.state.value.phase)
        advanceTimeBy(1_600)
        assertEquals(ConnectionPhase.TETHERING_ACTIVE, c.state.value.phase)
        assertEquals(3, controller.calls)
        assertEquals(1, notifier.log.count { it == "prompt" })
        assertEquals(3, c.lastOperation.value?.attempts)
    }

    @Test
    fun `retries stop at the limit with backoff`() = runTest {
        val controller = accessibility { ActionResult.Failed(ControlError.SWITCH_DISABLED, final = true, transient = true) }
        assertEquals(ControlError.SWITCH_DISABLED, (executor(controller).enable() as ControlOutcome.Failed).error)
        assertEquals(ConnectionTiming.MAX_ATTEMPTS, controller.calls)
        assertEquals(ConnectionTiming.RETRY_DELAYS.sum(), currentTime)
    }

    @Test
    fun `lasting failures are not retried`() = runTest {
        for (error in listOf(ControlError.SCREEN_LOCKED, ControlError.SWITCH_NOT_FOUND)) {
            val controller = accessibility { ActionResult.Failed(error, final = true) }
            assertEquals(error, (executor(controller).enable() as ControlOutcome.Failed).error)
            assertEquals(1, controller.calls)
        }
        val denied = FakeController(ControlMethod.ACCESSIBILITY, ControlError.ACCESSIBILITY_DISABLED) { error("must not run") }
        val page = FakeController(ControlMethod.SETTINGS) { ActionResult.NeedsUser() }
        assertEquals(ControlOutcome.Unverified(ControlMethod.SETTINGS, ControlError.MANUAL_ACTION_NEEDED), executor(denied, page).enable())
        assertEquals(1, page.calls)
    }

    @Test
    fun `never acts twice while the state is unknown`() = runTest {
        val controller = accessibility {
            usb.tether.value = TetherStatus.UNKNOWN
            ActionResult.Failed(ControlError.NOT_VERIFIED, final = true, transient = true, acted = true)
        }
        assertEquals(
            ControlOutcome.Unverified(ControlMethod.ACCESSIBILITY, ControlError.NOT_VERIFIED),
            executor(controller).enable(),
        )
        assertEquals(1, controller.calls)
    }

    @Test
    fun `acts again only when the system confirms nothing changed`() = runTest {
        var calls = 0
        val controller = accessibility {
            if (++calls == 2) usb.tether.value = TetherStatus.ACTIVE
            ActionResult.Done()
        }
        assertEquals(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY), executor(controller).enable())
        assertEquals(2, controller.calls)
    }

    /** The first connection to a computer can take long, as it installs a network driver. */
    @Test
    fun `a slow computer is waited for without a second action`() = runTest {
        val controller = accessibility {
            usb.tether.value = TetherStatus.UNKNOWN
            backgroundScope.launch {
                delay(7_000)
                usb.tether.value = TetherStatus.ACTIVE
            }
            ActionResult.Done()
        }
        assertEquals(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY), executor(controller).enable())
        assertEquals(1, controller.calls)
    }

    @Test
    fun `a missed event is found by reading the state again`() = runTest {
        var on = false
        usb.onReconcile = { if (on) usb.tether.value = TetherStatus.ACTIVE }
        val controller = accessibility {
            on = true
            ActionResult.Done()
        }
        assertEquals(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY), executor(controller).enable())
        assertEquals(0, currentTime)
    }

    @Test
    fun `already sharing needs no action`() = runTest {
        usb.tether.value = TetherStatus.ACTIVE
        val controller = working()
        assertEquals(ControlOutcome.Verified(null), executor(controller).enable())
        assertEquals(0, controller.calls)
    }

    @Test
    fun `the whole operation is bounded`() = runTest {
        assertEquals(ControlError.TIMEOUT, (executor(accessibility { awaitCancellation() }).enable() as ControlOutcome.Failed).error)
        assertEquals(ConnectionTiming.OPERATION_DEADLINE, currentTime)
    }

    private fun TestScope.stopsDuringRetryDelay(stop: (ConnectionCoordinator) -> Unit) {
        val controller = accessibility { ActionResult.Failed(ControlError.SWITCH_DISABLED, final = true, transient = true) }
        val c = connected(controller)
        c.send(MachineEvent.Accepted(c.state.value.sessionId))
        runCurrent()
        assertEquals(ConnectionPhase.RETRY_WAIT, c.state.value.phase)
        stop(c)
        advanceTimeBy(20_000)
        assertEquals(1, controller.calls)
        assertFalse(c.state.value.busy)
    }

    @Test
    fun `unplugging during the retry delay stops everything`() = runTest {
        stopsDuringRetryDelay { usb.link.value = LinkKind.NONE }
    }

    @Test
    fun `cancelling during the retry delay stops everything`() = runTest {
        stopsDuringRetryDelay { it.send(MachineEvent.CancelRequested) }
    }

    @Test
    fun `no during the retry delay stops everything`() = runTest {
        stopsDuringRetryDelay { it.send(MachineEvent.Declined(it.state.value.sessionId)) }
    }

    /** 1.0.0 kept the old session, so a cable plugged in while the process was dead was never asked about. */
    @Test
    fun `a cable found after an unobserved gap is a new connection`() = runTest {
        sessions.saved = MachineState(
            ConnectionPhase.CONNECTION_UNVERIFIED, LinkKind.USB_POWER_ONLY, sessionId = 7, lastId = 7,
            handled = true, uncertain = true,
        )
        val c = connected()
        assertEquals(1, notifier.log.count { it == "prompt" })
        assertEquals(8, c.state.value.sessionId)
    }

    @Test
    fun `continuity needs a short and known gap`() {
        assertTrue(SessionContinuity.holds(1_000, 3_000))
        assertFalse(SessionContinuity.holds(1_000, 60_000))
        assertFalse(SessionContinuity.holds(null, 60_000))
        assertFalse(SessionContinuity.holds(9_000, 3_000))
    }

    @Test
    fun `port state distinguishes enumeration from a finished setup`() {
        assertEquals(PortState.UNPLUGGED, ReadPortState(UsbSnapshot()))
        assertEquals(PortState.POWER_ONLY, ReadPortState(UsbSnapshot(pluggedUsb = true, dataConnected = false)))
        assertEquals(PortState.ENUMERATING, ReadPortState(UsbSnapshot(dataConnected = true, configured = false)))
        assertEquals(PortState.CONFIGURED, ReadPortState(UsbSnapshot(dataConnected = true, configured = true)))
        // Without the detail, "connected" is the best evidence available.
        assertEquals(PortState.CONFIGURED, ReadPortState(UsbSnapshot(dataConnected = true)))
    }

    @Test
    fun `flapping events settle to one link`() = runTest {
        val kinds = MutableStateFlow(LinkKind.NONE)
        val seen = mutableListOf<LinkKind?>()
        val settler = LinkSettler(backgroundScope, kinds.map { it to PortState.CONFIGURED })
        backgroundScope.launch { settler.link.collect { seen += it } }
        advanceTimeBy(1_100)
        repeat(5) {
            kinds.value = LinkKind.USB_DATA
            advanceTimeBy(150)
            kinds.value = LinkKind.USB_POWER_ONLY
            advanceTimeBy(150)
        }
        kinds.value = LinkKind.USB_DATA
        advanceTimeBy(ConnectionTiming.USB_STEADY - 100)
        assertEquals(listOf<LinkKind?>(null, LinkKind.NONE), seen)
        advanceTimeBy(200)
        // A short reconfiguration is not a disconnection.
        kinds.value = LinkKind.NONE
        advanceTimeBy(600)
        kinds.value = LinkKind.USB_DATA
        advanceTimeBy(ConnectionTiming.USB_STEADY + 100)
        assertEquals(listOf(null, LinkKind.NONE, LinkKind.USB_DATA), seen)
        settler.restart()
        advanceTimeBy(ConnectionTiming.USB_STEADY + 100)
        assertEquals(listOf(null, LinkKind.USB_DATA), seen.takeLast(2))
    }

    /** Reported on a real phone with 1.0.1: sharing right after plugging in fails. */
    @Test
    fun `the question waits until enumeration has been over for a while`() = runTest {
        val readings = MutableStateFlow(LinkKind.USB_POWER_ONLY to PortState.POWER_ONLY)
        val settler = LinkSettler(backgroundScope, readings)
        advanceTimeBy(1_000)
        readings.value = LinkKind.USB_DATA to PortState.ENUMERATING
        advanceTimeBy(4_000)
        readings.value = LinkKind.USB_DATA to PortState.CONFIGURED
        advanceTimeBy(ConnectionTiming.USB_STEADY - 1)
        assertEquals(null, settler.link.value)
        advanceTimeBy(2)
        assertEquals(LinkKind.USB_DATA, settler.link.value)
    }

    @Test
    fun `steadiness restarts with every port change and ends with the cable`() = runTest {
        val port = MutableStateFlow(PortState.UNKNOWN)
        var steady = false
        backgroundScope.launch { port.steady().collect { steady = it } }
        for (state in listOf(PortState.POWER_ONLY, PortState.ENUMERATING, PortState.CONFIGURED)) {
            port.value = state
            advanceTimeBy(ConnectionTiming.USB_STEADY - 1)
            assertFalse(steady)
        }
        advanceTimeBy(2)
        assertTrue(steady)
        port.value = PortState.UNPLUGGED
        advanceTimeBy(ConnectionTiming.USB_STEADY * 2)
        assertFalse(steady)
    }

    @Test
    fun `diagnostics are bounded and stored only on request`() = runTest {
        val file = File(folder.root, "log")
        val io = StandardTestDispatcher(testScheduler)
        fun log() = DiagnosticLog(file, backgroundScope, io, { currentTime })
        val first = log()
        repeat(DiagnosticLog.MAX_LINES + 50) { first.trace("E", 1, 2, "x".repeat(500)) }
        advanceTimeBy(1_000)
        assertEquals(DiagnosticLog.MAX_LINES, first.lines.value.size)
        assertTrue(first.lines.value.all { it.length <= DiagnosticLog.MAX_LINE_LENGTH })
        assertFalse(file.exists())
        first.setDetailed(true)
        advanceTimeBy(1_000)
        assertTrue(file.exists())
        val second = log()
        second.setDetailed(true)
        assertEquals(DiagnosticLog.MAX_LINES, second.lines.value.size)
        second.setDetailed(false)
        assertFalse(file.exists())
    }
}
