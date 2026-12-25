package com.usbsmartconnect.app

import com.usbsmartconnect.app.data.repository.ConnectionCoordinator
import com.usbsmartconnect.app.data.repository.ControlExecutor
import com.usbsmartconnect.app.data.repository.HistoryRepository
import com.usbsmartconnect.app.data.repository.Notifier
import com.usbsmartconnect.app.data.repository.SessionStore
import com.usbsmartconnect.app.data.repository.SettingsRepository
import com.usbsmartconnect.app.data.repository.UsbSource
import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.HistoryEntry
import com.usbsmartconnect.app.domain.model.HistoryType
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.OperatingMode
import com.usbsmartconnect.app.domain.model.PortState
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.statemachine.MachineEvent
import com.usbsmartconnect.app.domain.statemachine.MachineState
import com.usbsmartconnect.app.tethering.ActionResult
import com.usbsmartconnect.app.tethering.TetheringController
import com.usbsmartconnect.app.tethering.TetheringExecutor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FakeUsb : UsbSource {
    override val link = MutableStateFlow<LinkKind?>(null)
    override val tether = MutableStateFlow(TetherStatus.INACTIVE)
    override val port = MutableStateFlow(PortState.CONFIGURED)
    override val steady = MutableStateFlow(true)
    var onReconcile: () -> Unit = {}
    override fun reconcile() = onReconcile()
}

internal class FakeSettings(initial: AppSettings) : SettingsRepository {
    override val settings = MutableStateFlow(initial)
    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        settings.value = transform(settings.value)
    }
    override suspend fun reset() = update { AppSettings() }
}

internal class FakeNotifier : Notifier {
    val log = mutableListOf<String>()
    override fun canNotify() = true
    override fun showPrompt(sessionId: Long, hostConfirmed: Boolean) { log += "prompt" }
    override fun cancelPrompt() { log += "cancel" }
    override fun showOutcome(sessionId: Long, enable: Boolean, outcome: ControlOutcome) { log += "outcome:$outcome" }
    override fun showActivated() { log += "activated" }
    override fun clearOutcome() = Unit
}

internal class FakeHistory : HistoryRepository {
    override val entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    override suspend fun add(entry: HistoryEntry) { entries.value += entry }
    override suspend fun clear() { entries.value = emptyList() }
}

internal class FakeSessions(var saved: MachineState = MachineState()) : SessionStore {
    override suspend fun restore() = saved
    override suspend fun save(state: MachineState) { saved = state }
}

internal class FakeController(
    override val method: ControlMethod,
    private val reason: ControlError? = null,
    private val action: suspend (Boolean) -> ActionResult,
) : TetheringController {
    var calls = 0
    override fun unavailableReason() = reason
    override suspend fun setEnabled(enable: Boolean): ActionResult {
        calls++
        return action(enable)
    }
}

/** Integration of coordinator, state machine and executor with fake Android edges. */
@OptIn(ExperimentalCoroutinesApi::class)
class CoordinatorTest {
    private val usb = FakeUsb()
    private val settings = FakeSettings(AppSettings(monitoringEnabled = true))
    private val notifier = FakeNotifier()
    private val history = FakeHistory()
    private val sessions = FakeSessions()

    private fun TestScope.coordinator(executor: ControlExecutor) = ConnectionCoordinator(
        backgroundScope, usb, settings, notifier, executor, history, sessions, isLocked = { false }, now = { 0 },
    ).also {
        it.start()
        runCurrent()
    }

    private fun executor(vararg controllers: TetheringController) =
        TetheringExecutor(controllers.toList(), usb, settings)

    @Test
    fun `accepting falls through to the working method and verifies`() = runTest {
        val native = FakeController(ControlMethod.NATIVE) { ActionResult.Failed(ControlError.METHOD_UNSUPPORTED) }
        val shizuku = FakeController(ControlMethod.SHIZUKU, ControlError.SHIZUKU_UNAVAILABLE) { error("must not run") }
        val access = FakeController(ControlMethod.ACCESSIBILITY) {
            usb.tether.value = TetherStatus.ACTIVE
            ActionResult.Done(true)
        }
        val c = coordinator(executor(native, shizuku, access))
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        assertEquals(listOf("prompt"), notifier.log)
        c.send(MachineEvent.Accepted(c.state.value.sessionId))
        runCurrent()
        assertEquals(ConnectionPhase.TETHERING_ACTIVE, c.state.value.phase)
        assertEquals("outcome:${ControlOutcome.Verified(ControlMethod.ACCESSIBILITY)}", notifier.log.last())
        assertEquals(
            listOf(HistoryType.USB_CONNECTED, HistoryType.USER_ACCEPTED, HistoryType.ENABLE_RESULT),
            history.entries.value.map { it.type },
        )
    }

    @Test
    fun `success is not claimed when the system still says off`() = runTest {
        val access = FakeController(ControlMethod.ACCESSIBILITY) { ActionResult.Done(true) }
        val c = coordinator(executor(access))
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        c.send(MachineEvent.Accepted(c.state.value.sessionId))
        advanceTimeBy(10_000)
        assertEquals(ConnectionPhase.TETHERING_UNVERIFIED, c.state.value.phase)
    }

    @Test
    fun `declining runs nothing`() = runTest {
        val access = FakeController(ControlMethod.ACCESSIBILITY) { ActionResult.Done(true) }
        val c = coordinator(executor(access))
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        c.send(MachineEvent.Declined(c.state.value.sessionId))
        runCurrent()
        assertEquals(0, access.calls)
        assertEquals(listOf("prompt", "cancel"), notifier.log)
    }

    @Test
    fun `unplugging cancels running automation without a result`() = runTest {
        var cancelled = false
        val c = coordinator(
            executor(
                FakeController(ControlMethod.ACCESSIBILITY) {
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled = true
                    }
                },
            ),
        )
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        c.send(MachineEvent.Accepted(c.state.value.sessionId))
        runCurrent()
        assertEquals(ConnectionPhase.ENABLING_TETHERING, c.state.value.phase)
        usb.link.value = LinkKind.NONE
        runCurrent()
        assertTrue(cancelled)
        assertEquals(ConnectionPhase.DISCONNECTED, c.state.value.phase)
        assertTrue(notifier.log.none { it.startsWith("outcome") })
    }

    @Test
    fun `stuck automation times out`() = runTest {
        val c = coordinator(executor(FakeController(ControlMethod.ACCESSIBILITY) { awaitCancellation() }))
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        c.send(MachineEvent.Accepted(c.state.value.sessionId))
        advanceTimeBy(46_000)
        assertEquals(ConnectionPhase.ERROR, c.state.value.phase)
        assertEquals(ControlError.TIMEOUT, c.state.value.error)
    }

    @Test
    fun `controller crash becomes an error`() = runTest {
        val c = coordinator(executor(FakeController(ControlMethod.ACCESSIBILITY) { error("boom") }))
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        c.send(MachineEvent.Accepted(c.state.value.sessionId))
        runCurrent()
        assertEquals(ControlError.INTERNAL, c.state.value.error)
    }

    @Test
    fun `restarted process does not ask again for the same cable`() = runTest {
        sessions.saved = MachineState(
            ConnectionPhase.CONNECTION_UNVERIFIED, LinkKind.USB_POWER_ONLY, sessionId = 7, lastId = 7, handled = true,
        )
        val c = coordinator(executor())
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        assertTrue(notifier.log.isEmpty())
        assertEquals(7, c.state.value.sessionId)
    }

    @Test
    fun `auto mode enables without asking`() = runTest {
        settings.settings.value = settings.settings.value.copy(mode = OperatingMode.AUTO)
        val access = FakeController(ControlMethod.ACCESSIBILITY) {
            usb.tether.value = TetherStatus.ACTIVE
            ActionResult.Done(true)
        }
        val c = coordinator(executor(access))
        usb.link.value = LinkKind.USB_DATA
        runCurrent()
        assertEquals(ConnectionPhase.TETHERING_ACTIVE, c.state.value.phase)
        assertEquals(1, access.calls)
        assertTrue("prompt" !in notifier.log)
    }
}
