package com.usbsmartconnect.app

import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.ControlStep
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.OperatingMode
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.statemachine.ConnectionStateMachine
import com.usbsmartconnect.app.domain.statemachine.MachineConfig
import com.usbsmartconnect.app.domain.statemachine.MachineEffect
import com.usbsmartconnect.app.domain.statemachine.MachineEvent
import com.usbsmartconnect.app.domain.statemachine.MachineState
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionStateMachineTest {
    private var config = MachineConfig()
    private var state = MachineState()
    private val effects = mutableListOf<MachineEffect>()

    private fun send(event: MachineEvent): List<MachineEffect> {
        val result = ConnectionStateMachine.reduce(state, event, config)
        state = result.state
        effects += result.effects
        return result.effects
    }

    private fun link(kind: LinkKind) = send(MachineEvent.LinkChanged(kind))
    private fun tether(status: TetherStatus) = send(MachineEvent.TetherChanged(status))
    private fun finish(outcome: ControlOutcome, id: Long = state.requestId) =
        send(MachineEvent.ControlFinished(id, outcome))

    private fun prompts() = effects.filterIsInstance<MachineEffect.ShowPrompt>()
    private fun starts() = effects.filterIsInstance<MachineEffect.StartControl>()

    @Test
    fun `computer connected and yes ends active only after verification`() {
        link(LinkKind.USB_DATA)
        assertEquals(ConnectionPhase.WAITING_USER_CONFIRMATION, state.phase)
        send(MachineEvent.Accepted(state.sessionId))
        assertEquals(ConnectionPhase.CHECKING_PERMISSION, state.phase)
        send(MachineEvent.ControlProgress(state.requestId, ControlStep.ACTING, 1))
        assertEquals(ConnectionPhase.ENABLING_TETHERING, state.phase)
        finish(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY))
        assertEquals(ConnectionPhase.TETHERING_ACTIVE, state.phase)
    }

    @Test
    fun `no never starts control and is not asked again in the session`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Declined(state.sessionId))
        link(LinkKind.USB_POWER_ONLY)
        link(LinkKind.USB_DATA)
        send(MachineEvent.ConfigChanged)
        send(MachineEvent.Unlocked)
        assertEquals(ConnectionPhase.CHARGING_ONLY, state.phase)
        assertEquals(1, prompts().size)
        assertTrue(starts().isEmpty())
    }

    @Test
    fun `no after a process restart is still honoured`() {
        state = MachineState(ConnectionPhase.CONNECTION_UNVERIFIED, LinkKind.USB_POWER_ONLY, sessionId = 4, lastId = 4, handled = true)
        send(MachineEvent.Declined(4))
        assertTrue(state.declined)
    }

    @Test
    fun `chargers do not prompt`() {
        link(LinkKind.CHARGER)
        assertEquals(ConnectionPhase.CHARGING_ONLY, state.phase)
        link(LinkKind.NONE)
        link(LinkKind.USB_POWER_ONLY)
        assertEquals(ConnectionPhase.CONNECTION_UNVERIFIED, state.phase)
        assertTrue(prompts().isEmpty())
    }

    @Test
    fun `usb power prompts when the option is on and says host is unconfirmed`() {
        config = config.copy(askOnUsbPower = true)
        link(LinkKind.USB_POWER_ONLY)
        link(LinkKind.USB_DATA)
        assertEquals(listOf(false), prompts().map { it.hostConfirmed })
    }

    @Test
    fun `computer recognised late still prompts once`() {
        link(LinkKind.USB_POWER_ONLY)
        link(LinkKind.USB_DATA)
        link(LinkKind.USB_DATA)
        assertEquals(1, prompts().size)
    }

    @Test
    fun `replugging starts a new session and old choices are ignored`() {
        link(LinkKind.USB_DATA)
        val old = state.sessionId
        link(LinkKind.NONE)
        assertTrue(MachineEffect.CancelPrompt in effects)
        send(MachineEvent.Accepted(old))
        assertEquals(ConnectionPhase.DISCONNECTED, state.phase)
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(old))
        send(MachineEvent.Declined(old))
        assertEquals(ConnectionPhase.WAITING_USER_CONFIRMATION, state.phase)
        assertEquals(2, prompts().size)
        assertTrue(starts().isEmpty())
    }

    @Test
    fun `unplugging while enabling cancels and drops the late result`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        val request = state.requestId
        assertTrue(MachineEffect.CancelControl in link(LinkKind.NONE))
        assertTrue(finish(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY), request).isEmpty())
        assertEquals(ConnectionPhase.DISCONNECTED, state.phase)
        link(LinkKind.USB_DATA)
        finish(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY), request)
        assertEquals(ConnectionPhase.WAITING_USER_CONFIRMATION, state.phase)
    }

    @Test
    fun `double yes starts control once`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        send(MachineEvent.Accepted(state.sessionId))
        send(MachineEvent.ControlRequested(true))
        assertEquals(1, starts().size)
    }

    @Test
    fun `already sharing does not prompt`() {
        tether(TetherStatus.ACTIVE)
        link(LinkKind.USB_DATA)
        assertEquals(ConnectionPhase.TETHERING_ACTIVE, state.phase)
        assertTrue(prompts().isEmpty())
    }

    @Test
    fun `turning sharing off by hand is respected`() {
        config = config.copy(mode = OperatingMode.AUTO)
        link(LinkKind.USB_DATA)
        finish(ControlOutcome.Verified(ControlMethod.SHIZUKU))
        tether(TetherStatus.INACTIVE)
        link(LinkKind.USB_POWER_ONLY)
        link(LinkKind.USB_DATA)
        assertEquals(ConnectionPhase.USB_CONNECTED, state.phase)
        assertEquals(1, starts().size)
    }

    @Test
    fun `auto mode waits for unlock and never acts on power alone`() {
        config = config.copy(mode = OperatingMode.AUTO, locked = true)
        link(LinkKind.USB_POWER_ONLY)
        assertTrue(starts().isEmpty())
        link(LinkKind.USB_DATA)
        assertTrue(state.waitingUnlock)
        assertTrue(starts().isEmpty())
        config = config.copy(locked = false)
        send(MachineEvent.Unlocked)
        send(MachineEvent.Unlocked)
        assertEquals(1, starts().size)
    }

    @Test
    fun `manual mode and disabled monitoring stay silent`() {
        config = config.copy(mode = OperatingMode.MANUAL)
        link(LinkKind.USB_DATA)
        send(MachineEvent.ControlRequested(true))
        assertEquals(1, starts().size)
        setUpAgain(MachineConfig(monitoring = false))
        link(LinkKind.USB_DATA)
        assertTrue(prompts().isEmpty())
    }

    private fun setUpAgain(newConfig: MachineConfig) {
        config = newConfig
        state = MachineState()
        effects.clear()
    }

    @Test
    fun `switching to manual withdraws the prompt`() {
        link(LinkKind.USB_DATA)
        config = config.copy(mode = OperatingMode.MANUAL)
        assertEquals(listOf<MachineEffect>(MachineEffect.CancelPrompt), send(MachineEvent.ConfigChanged))
        assertEquals(ConnectionPhase.USB_CONNECTED, state.phase)
    }

    @Test
    fun `denied notifications are reported and recover`() {
        config = config.copy(canNotify = false)
        link(LinkKind.USB_DATA)
        assertEquals(ConnectionPhase.PERMISSION_REQUIRED, state.phase)
        assertEquals(ControlError.NOTIFICATIONS_DISABLED, state.error)
        config = config.copy(canNotify = true)
        send(MachineEvent.ConfigChanged)
        assertEquals(1, prompts().size)
    }

    @Test
    fun `dismissed prompt returns after unlock only when allowed`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.PromptDismissed(state.sessionId))
        send(MachineEvent.Unlocked)
        assertEquals(1, prompts().size)
        config = config.copy(askOncePerSession = false)
        send(MachineEvent.Unlocked)
        assertEquals(2, prompts().size)
    }

    @Test
    fun `unverified result becomes active when the system confirms later`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        finish(ControlOutcome.Unverified(ControlMethod.SETTINGS, ControlError.MANUAL_ACTION_NEEDED))
        assertEquals(ConnectionPhase.TETHERING_UNVERIFIED, state.phase)
        assertEquals(listOf<MachineEffect>(MachineEffect.ReportActivated), tether(TetherStatus.ACTIVE))
        assertEquals(ConnectionPhase.TETHERING_ACTIVE, state.phase)
    }

    @Test
    fun `user flipping the switch during automation counts as success`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        tether(TetherStatus.ACTIVE)
        finish(ControlOutcome.Unverified(ControlMethod.ACCESSIBILITY, ControlError.SWITCH_HIDDEN))
        assertEquals(ConnectionPhase.TETHERING_ACTIVE, state.phase)
        assertEquals(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY), effects.filterIsInstance<MachineEffect.ReportOutcome>().single().outcome)
    }

    @Test
    fun `failures map to error or permission required`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        finish(ControlOutcome.Failed(ControlMethod.ACCESSIBILITY, ControlError.SWITCH_NOT_FOUND))
        assertEquals(ConnectionPhase.ERROR, state.phase)
        send(MachineEvent.ControlRequested(true))
        finish(ControlOutcome.Failed(ControlMethod.ACCESSIBILITY, ControlError.ACCESSIBILITY_DISABLED))
        assertEquals(ConnectionPhase.PERMISSION_REQUIRED, state.phase)
    }

    @Test
    fun `turning off returns to the connected phase`() {
        tether(TetherStatus.ACTIVE)
        link(LinkKind.USB_DATA)
        send(MachineEvent.ControlRequested(false))
        assertEquals(ConnectionPhase.DISABLING_TETHERING, state.phase)
        finish(ControlOutcome.Verified(ControlMethod.ACCESSIBILITY))
        assertEquals(ConnectionPhase.USB_CONNECTED, state.phase)
    }

    @Test
    fun `active is withdrawn as soon as the system stops confirming it`() {
        tether(TetherStatus.ACTIVE)
        link(LinkKind.USB_DATA)
        tether(TetherStatus.UNKNOWN)
        assertEquals(ConnectionPhase.TETHERING_UNVERIFIED, state.phase)
        tether(TetherStatus.INACTIVE)
        assertEquals(ConnectionPhase.USB_CONNECTED, state.phase)
        assertTrue(prompts().isEmpty())
    }

    @Test
    fun `a second yes after the operation ended is a duplicate`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        finish(ControlOutcome.Failed(null, ControlError.TIMEOUT))
        send(MachineEvent.Accepted(state.sessionId))
        assertEquals(1, starts().size)
    }

    @Test
    fun `trying again works without replugging but only for the same session`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        finish(ControlOutcome.Failed(null, ControlError.TIMEOUT))
        send(MachineEvent.ControlRequested(true, sessionId = state.sessionId + 40))
        assertEquals(1, starts().size)
        send(MachineEvent.ControlRequested(true, sessionId = state.sessionId))
        assertEquals(2, starts().size)
    }

    @Test
    fun `yes then no cancels the operation`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        val request = state.requestId
        assertTrue(MachineEffect.CancelControl in send(MachineEvent.Declined(state.sessionId)))
        assertEquals(ConnectionPhase.CHARGING_ONLY, state.phase)
        assertTrue(finish(ControlOutcome.Verified(null), request).isEmpty())
        assertEquals(ConnectionPhase.CHARGING_ONLY, state.phase)
    }

    @Test
    fun `cancelling ends the operation and nothing restarts it`() {
        config = config.copy(mode = OperatingMode.AUTO)
        link(LinkKind.USB_DATA)
        assertEquals(1, starts().size)
        assertTrue(MachineEffect.CancelControl in send(MachineEvent.CancelRequested))
        assertEquals(ConnectionPhase.USB_CONNECTED, state.phase)
        send(MachineEvent.ConfigChanged)
        send(MachineEvent.Unlocked)
        link(LinkKind.USB_POWER_ONLY)
        link(LinkKind.USB_DATA)
        assertEquals(1, starts().size)
    }

    @Test
    fun `usb function changes keep the session and its authorization`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        val before = state
        link(LinkKind.USB_POWER_ONLY)
        link(LinkKind.USB_DATA)
        assertEquals(before.sessionId, state.sessionId)
        assertEquals(before.requestId, state.requestId)
        assertEquals(1, prompts().size)
    }

    @Test
    fun `after a monitoring gap the user is asked again even in auto mode`() {
        config = config.copy(mode = OperatingMode.AUTO)
        link(LinkKind.USB_DATA)
        finish(ControlOutcome.Failed(null, ControlError.TIMEOUT))
        val old = state.sessionId
        send(MachineEvent.MonitoringGap)
        send(MachineEvent.Accepted(old))
        assertEquals(1, starts().size)
        link(LinkKind.USB_DATA)
        assertTrue(state.sessionId != old)
        assertEquals(ConnectionPhase.WAITING_USER_CONFIRMATION, state.phase)
        assertEquals(1, starts().size)
    }

    @Test
    fun `progress of an old request is ignored`() {
        link(LinkKind.USB_DATA)
        send(MachineEvent.Accepted(state.sessionId))
        send(MachineEvent.ControlProgress(state.requestId - 1, ControlStep.RETRY_WAIT, 2))
        assertEquals(ConnectionPhase.CHECKING_PERMISSION, state.phase)
        send(MachineEvent.ControlProgress(state.requestId, ControlStep.RETRY_WAIT, 2))
        assertEquals(ConnectionPhase.RETRY_WAIT, state.phase)
        assertEquals(2, state.attempt)
    }

    /** Random event sequences: safety rules must hold whatever the order. */
    @Test
    fun `invariants hold for random sequences`() {
        val random = Random(20240607)
        repeat(3_000) {
            setUpAgain(
                MachineConfig(
                    mode = OperatingMode.entries.random(random),
                    askOnUsbPower = random.nextBoolean(),
                    canNotify = random.nextInt(5) != 0,
                    locked = random.nextInt(4) == 0,
                ),
            )
            repeat(40) {
                val before = state
                val event: MachineEvent = when (random.nextInt(12)) {
                    0, 1 -> MachineEvent.LinkChanged(LinkKind.entries.random(random))
                    2 -> MachineEvent.TetherChanged(TetherStatus.entries.random(random))
                    3 -> MachineEvent.Accepted(random.nextLong(0, state.lastId + 2))
                    4 -> MachineEvent.Declined(random.nextLong(0, state.lastId + 2))
                    5 -> MachineEvent.ControlRequested(random.nextBoolean())
                    6 -> MachineEvent.ControlFinished(
                        random.nextLong(0, state.lastId + 2),
                        listOf(
                            ControlOutcome.Verified(null),
                            ControlOutcome.Unverified(null, ControlError.NOT_VERIFIED),
                            ControlOutcome.Failed(null, ControlError.TIMEOUT),
                        ).random(random),
                    )
                    7 -> MachineEvent.Unlocked
                    8 -> MachineEvent.CancelRequested
                    9 -> MachineEvent.MonitoringGap
                    10 -> MachineEvent.ControlProgress(
                        random.nextLong(0, state.lastId + 2), ControlStep.entries.random(random), random.nextInt(1, 4),
                    )
                    else -> MachineEvent.ConfigChanged
                }
                val out = send(event)
                assertEquals(state.phase == ConnectionPhase.DISCONNECTED, state.sessionId == 0L)
                if (state.phase == ConnectionPhase.TETHERING_ACTIVE) assertEquals(TetherStatus.ACTIVE, state.tether)
                val started = out.filterIsInstance<MachineEffect.StartControl>()
                assertTrue(started.size <= 1)
                if (started.isNotEmpty()) assertFalse(before.busy)
                if (before.declined && before.sessionId == state.sessionId && event !is MachineEvent.ControlRequested) {
                    assertTrue(started.isEmpty())
                    assertTrue(out.none { it is MachineEffect.ShowPrompt })
                }
                if (config.mode == OperatingMode.MANUAL) assertTrue(out.none { it is MachineEffect.ShowPrompt })
            }
            val perSession = prompts().groupingBy { it.sessionId }.eachCount()
            assertTrue(perSession.values.all { it == 1 })
        }
    }
}
