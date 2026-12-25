package com.usbsmartconnect.app.domain.statemachine

import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.ControlStep
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.OperatingMode
import com.usbsmartconnect.app.domain.model.TetherStatus

data class MachineState(
    val phase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val link: LinkKind = LinkKind.NONE,
    val tether: TetherStatus = TetherStatus.UNKNOWN,
    /** Identifies one physical cable connection; 0 when unplugged. */
    val sessionId: Long = 0,
    /** Identifies the control request in flight; 0 when idle. */
    val requestId: Long = 0,
    val lastId: Long = 0,
    /** The user has been asked, or auto mode has already acted, in this session. */
    val handled: Boolean = false,
    /** The user chose "charge only" in this session. */
    val declined: Boolean = false,
    /** Auto mode is waiting for the user to unlock the phone. */
    val waitingUnlock: Boolean = false,
    val error: ControlError? = null,
    /** The user answered the prompt of this session, so a second answer is a duplicate. */
    val answered: Boolean = false,
    /** Monitoring was interrupted, so this may no longer be the same cable connection. */
    val uncertain: Boolean = false,
    /** Auto mode must ask first, because it cannot tell whether this connection was handled before. */
    val confirmFirst: Boolean = false,
    /** Activation attempt in progress, counted from 1; 0 when idle. */
    val attempt: Int = 0,
) {
    val busy: Boolean get() = requestId != 0L
}

/** The part of the app's configuration that decisions depend on. */
data class MachineConfig(
    val monitoring: Boolean = true,
    val mode: OperatingMode = OperatingMode.ASK,
    val askOncePerSession: Boolean = true,
    val askOnUsbPower: Boolean = false,
    val canNotify: Boolean = true,
    val locked: Boolean = false,
)

sealed interface MachineEvent {
    data class LinkChanged(val link: LinkKind) : MachineEvent
    data class TetherChanged(val status: TetherStatus) : MachineEvent
    data class Accepted(val sessionId: Long) : MachineEvent
    data class Declined(val sessionId: Long) : MachineEvent
    data class PromptDismissed(val sessionId: Long) : MachineEvent

    /** From the dashboard or the Quick Settings tile. */
    data class ControlRequested(val enable: Boolean, val sessionId: Long? = null) : MachineEvent

    /** The user stops the request in flight. */
    data object CancelRequested : MachineEvent
    data class ControlProgress(val requestId: Long, val step: ControlStep, val attempt: Int) : MachineEvent
    data class ControlFinished(val requestId: Long, val outcome: ControlOutcome) : MachineEvent
    data object Unlocked : MachineEvent

    /** Nothing watched the port for a while. */
    data object MonitoringGap : MachineEvent
    data object ConfigChanged : MachineEvent
}

sealed interface MachineEffect {
    data class ShowPrompt(val sessionId: Long, val hostConfirmed: Boolean) : MachineEffect
    data object CancelPrompt : MachineEffect
    data class StartControl(val requestId: Long, val sessionId: Long, val enable: Boolean) : MachineEffect
    data object CancelControl : MachineEffect
    data class ReportOutcome(val sessionId: Long, val enable: Boolean, val outcome: ControlOutcome) : MachineEffect

    /** A previously unverified or failed request turned out to be active. */
    data object ReportActivated : MachineEffect
    data object ClearResult : MachineEffect
    data class SessionStarted(val sessionId: Long) : MachineEffect
    data class SessionEnded(val sessionId: Long) : MachineEffect
    data class ChoiceMade(val sessionId: Long, val accepted: Boolean) : MachineEffect
}

data class Transition(val state: MachineState, val effects: List<MachineEffect> = emptyList())

/**
 * Pure transition function for a USB session. It has no Android dependency and performs no work;
 * callers execute the returned effects.
 *
 * Stale input is rejected by id: choices carry a session id and results carry a request id, so
 * nothing that belongs to an earlier cable connection can act on the current one.
 */
object ConnectionStateMachine {

    fun reduce(state: MachineState, event: MachineEvent, config: MachineConfig): Transition = when (event) {
        is MachineEvent.LinkChanged -> onLink(state, event.link, config)
        is MachineEvent.TetherChanged -> onTether(state, event.status, config)
        is MachineEvent.Accepted -> onAccepted(state, event.sessionId)
        is MachineEvent.Declined -> onDeclined(state, event.sessionId)
        is MachineEvent.PromptDismissed ->
            if (state.phase == ConnectionPhase.WAITING_USER_CONFIRMATION && event.sessionId == state.sessionId) {
                Transition(state.copy(phase = restingPhase(state)))
            } else {
                Transition(state)
            }
        is MachineEvent.ControlRequested -> onControlRequested(state, event)
        MachineEvent.CancelRequested -> onCancel(state)
        is MachineEvent.ControlProgress -> onProgress(state, event)
        is MachineEvent.ControlFinished -> onFinished(state, event)
        MachineEvent.Unlocked -> onUnlocked(state, config)
        MachineEvent.ConfigChanged -> onConfig(state, config)
        MachineEvent.MonitoringGap ->
            if (state.sessionId == 0L || state.busy) Transition(state) else Transition(state.copy(uncertain = true))
    }

    private fun onLink(state: MachineState, link: LinkKind, config: MachineConfig): Transition {
        if (link == LinkKind.NONE) {
            if (state.sessionId == 0L) return Transition(state.copy(link = link))
            val effects = buildList {
                add(MachineEffect.CancelPrompt)
                if (state.busy) add(MachineEffect.CancelControl)
                add(MachineEffect.ClearResult)
                add(MachineEffect.SessionEnded(state.sessionId))
            }
            // Tethering cannot outlive the cable, but its status is still re-read from the system.
            return Transition(MachineState(tether = state.tether, lastId = state.lastId), effects)
        }

        // Reusing the old session could silently swallow the question for a new connection.
        if (state.uncertain && config.monitoring && !state.busy) {
            val id = state.lastId + 1
            val fresh = MachineState(link = link, tether = state.tether, sessionId = id, lastId = id, confirmFirst = true)
            val next = decide(fresh.copy(phase = restingPhase(fresh)), config)
            return next.copy(
                effects = listOf(
                    MachineEffect.CancelPrompt,
                    MachineEffect.ClearResult,
                    MachineEffect.SessionEnded(state.sessionId),
                    MachineEffect.SessionStarted(id),
                ) + next.effects,
            )
        }

        if (state.sessionId == 0L) {
            val id = state.lastId + 1
            val fresh = MachineState(link = link, tether = state.tether, sessionId = id, lastId = id)
            return decide(fresh.copy(phase = restingPhase(fresh)), config)
                .prepend(MachineEffect.SessionStarted(id))
        }

        val updated = state.copy(link = link)
        // Switching the USB function makes the phone re-enumerate, so the data link drops briefly
        // while tethering starts or runs. Only phases that merely describe the link follow it.
        return when (state.phase) {
            ConnectionPhase.USB_CONNECTED,
            ConnectionPhase.CONNECTION_UNVERIFIED,
            ConnectionPhase.CHARGING_ONLY,
            -> decide(updated.copy(phase = restingPhase(updated)), config)
            else -> Transition(updated)
        }
    }

    /** Applies the operating mode to a session that nobody has acted on yet. */
    private fun decide(state: MachineState, config: MachineConfig): Transition {
        if (state.busy || state.handled || state.declined || !config.monitoring) return Transition(state)
        if (state.phase == ConnectionPhase.TETHERING_ACTIVE) return Transition(state)
        val eligible = state.link == LinkKind.USB_DATA ||
            (state.link == LinkKind.USB_POWER_ONLY && config.askOnUsbPower)
        if (!eligible) return Transition(state)

        return when (config.mode) {
            OperatingMode.MANUAL -> Transition(state)
            OperatingMode.ASK -> prompt(state, config)
            OperatingMode.AUTO -> when {
                // Without a confirmed host, auto mode asks instead of acting on a guess.
                state.link != LinkKind.USB_DATA || state.confirmFirst -> prompt(state, config)
                config.locked -> Transition(state.copy(waitingUnlock = true))
                else -> startEnable(state.copy(handled = true, waitingUnlock = false))
            }
        }
    }

    private fun prompt(state: MachineState, config: MachineConfig): Transition {
        if (!config.canNotify) {
            return Transition(
                state.copy(
                    phase = ConnectionPhase.PERMISSION_REQUIRED,
                    error = ControlError.NOTIFICATIONS_DISABLED,
                ),
            )
        }
        return Transition(
            state.copy(phase = ConnectionPhase.WAITING_USER_CONFIRMATION, handled = true, error = null),
            listOf(MachineEffect.ShowPrompt(state.sessionId, state.link == LinkKind.USB_DATA)),
        )
    }

    private fun startEnable(state: MachineState): Transition {
        val id = state.lastId + 1
        return Transition(
            state.copy(
                phase = ConnectionPhase.CHECKING_PERMISSION,
                requestId = id,
                lastId = id,
                handled = true,
                error = null,
                attempt = 1,
            ),
            listOf(MachineEffect.StartControl(id, state.sessionId, enable = true)),
        )
    }

    private fun onTether(state: MachineState, status: TetherStatus, config: MachineConfig): Transition {
        val updated = state.copy(tether = status)
        // While a request runs, its own verification decides the result.
        if (state.busy || state.sessionId == 0L) return Transition(updated)
        // Sharing was active and then became unreadable, as opposed to a request that never got confirmed.
        val lostTrack = state.phase == ConnectionPhase.TETHERING_UNVERIFIED && state.error == null
        return when {
            status == TetherStatus.ACTIVE && state.phase != ConnectionPhase.TETHERING_ACTIVE -> {
                val effects = buildList {
                    if (state.phase == ConnectionPhase.WAITING_USER_CONFIRMATION) add(MachineEffect.CancelPrompt)
                    if (state.phase == ConnectionPhase.TETHERING_UNVERIFIED ||
                        state.phase == ConnectionPhase.PERMISSION_REQUIRED ||
                        state.phase == ConnectionPhase.ERROR
                    ) {
                        add(MachineEffect.ReportActivated)
                    }
                }
                Transition(
                    updated.copy(
                        phase = ConnectionPhase.TETHERING_ACTIVE,
                        handled = true,
                        waitingUnlock = false,
                        error = null,
                    ),
                    effects,
                )
            }
            status == TetherStatus.UNKNOWN && state.phase == ConnectionPhase.TETHERING_ACTIVE ->
                Transition(updated.copy(phase = ConnectionPhase.TETHERING_UNVERIFIED, handled = true, error = null))
            // Turned off outside the app. Respect that: "handled" stays set, so nothing re-enables it.
            status == TetherStatus.INACTIVE && (state.phase == ConnectionPhase.TETHERING_ACTIVE || lostTrack) ->
                Transition(
                    updated.copy(phase = restingPhase(updated), handled = true),
                    listOf(MachineEffect.ClearResult),
                )
            else -> decide(updated, config)
        }
    }

    private fun onAccepted(state: MachineState, sessionId: Long): Transition {
        val obsolete = state.sessionId == 0L || sessionId != state.sessionId || state.uncertain
        if (obsolete || state.busy || state.declined || state.answered) return Transition(state)
        if (state.phase == ConnectionPhase.TETHERING_ACTIVE) {
            return Transition(state, listOf(MachineEffect.CancelPrompt))
        }
        val started = startEnable(state.copy(answered = true))
        return started.copy(
            effects = listOf(
                MachineEffect.CancelPrompt,
                MachineEffect.ChoiceMade(sessionId, accepted = true),
            ) + started.effects,
        )
    }

    private fun onDeclined(state: MachineState, sessionId: Long): Transition {
        // The phase is not required to be "waiting": the prompt outlives a restart of the app process.
        val obsolete = state.sessionId == 0L || sessionId != state.sessionId || state.declined
        if (obsolete || state.phase == ConnectionPhase.DISABLING_TETHERING) return Transition(state)
        // "No" right after "Yes" withdraws the authorization.
        if (!state.busy && state.answered) return Transition(state)
        if (state.phase == ConnectionPhase.TETHERING_ACTIVE) {
            return Transition(state, listOf(MachineEffect.CancelPrompt))
        }
        return Transition(
            state.copy(
                phase = ConnectionPhase.CHARGING_ONLY,
                requestId = 0,
                attempt = 0,
                handled = true,
                declined = true,
                answered = true,
                waitingUnlock = false,
            ),
            buildList {
                if (state.busy) add(MachineEffect.CancelControl)
                add(MachineEffect.CancelPrompt)
                add(MachineEffect.ChoiceMade(sessionId, accepted = false))
            },
        )
    }

    private fun onCancel(state: MachineState): Transition {
        if (!state.busy) return Transition(state)
        val idle = state.copy(requestId = 0, attempt = 0, handled = true, error = null)
        return Transition(idle.copy(phase = restingPhase(idle)), listOf(MachineEffect.CancelControl))
    }

    private fun onProgress(state: MachineState, event: MachineEvent.ControlProgress): Transition {
        if (!state.busy || event.requestId != state.requestId) return Transition(state)
        // Turning off has a single phase, which also marks the direction of the request.
        if (state.phase == ConnectionPhase.DISABLING_TETHERING) return Transition(state.copy(attempt = event.attempt))
        val phase = when (event.step) {
            ControlStep.WAITING_FOR_USB -> ConnectionPhase.WAITING_FOR_USB
            ControlStep.WAITING_FOR_ACCESSIBILITY -> ConnectionPhase.WAITING_FOR_ACCESSIBILITY
            ControlStep.ACTING -> ConnectionPhase.ENABLING_TETHERING
            ControlStep.VERIFYING -> ConnectionPhase.VERIFYING_TETHERING
            ControlStep.RETRY_WAIT -> ConnectionPhase.RETRY_WAIT
        }
        return Transition(state.copy(phase = phase, attempt = event.attempt))
    }

    private fun onControlRequested(state: MachineState, event: MachineEvent.ControlRequested): Transition {
        val enable = event.enable
        if (state.busy || (event.sessionId != null && event.sessionId != state.sessionId)) return Transition(state)
        if (enable) {
            if (state.sessionId == 0L || state.phase == ConnectionPhase.TETHERING_ACTIVE) return Transition(state)
            // An explicit request overrides an earlier "charge only" choice.
            val started = startEnable(state.copy(declined = false, waitingUnlock = false))
            return started.prepend(MachineEffect.CancelPrompt)
        }
        if (state.sessionId == 0L) return Transition(state)
        val id = state.lastId + 1
        return Transition(
            state.copy(
                phase = ConnectionPhase.DISABLING_TETHERING,
                requestId = id,
                lastId = id,
                handled = true,
                error = null,
                attempt = 1,
            ),
            listOf(MachineEffect.StartControl(id, state.sessionId, enable = false)),
        )
    }

    private fun onFinished(state: MachineState, event: MachineEvent.ControlFinished): Transition {
        if (!state.busy || event.requestId != state.requestId) return Transition(state)
        val enable = state.phase != ConnectionPhase.DISABLING_TETHERING
        val idle = state.copy(requestId = 0, attempt = 0)
        val target = if (enable) TetherStatus.ACTIVE else TetherStatus.INACTIVE
        // The user may have flipped the switch while the method was still working.
        val result = if (state.tether == target) ControlOutcome.Verified(event.outcome.method) else event.outcome
        val next = when (val outcome = result) {
            is ControlOutcome.Verified ->
                if (enable) {
                    idle.copy(phase = ConnectionPhase.TETHERING_ACTIVE, tether = TetherStatus.ACTIVE, error = null)
                } else {
                    val off = idle.copy(tether = TetherStatus.INACTIVE, error = null)
                    off.copy(phase = restingPhase(off))
                }
            is ControlOutcome.Unverified ->
                idle.copy(phase = ConnectionPhase.TETHERING_UNVERIFIED, error = outcome.reason)
            is ControlOutcome.Failed -> when {
                // Failing to turn it off means it is still on.
                !enable && state.tether == TetherStatus.ACTIVE ->
                    idle.copy(phase = ConnectionPhase.TETHERING_ACTIVE, error = outcome.error)
                outcome.error.needsPermission ->
                    idle.copy(phase = ConnectionPhase.PERMISSION_REQUIRED, error = outcome.error)
                else -> idle.copy(phase = ConnectionPhase.ERROR, error = outcome.error)
            }
        }
        return Transition(next, listOf(MachineEffect.ReportOutcome(state.sessionId, enable, result)))
    }

    private fun onUnlocked(state: MachineState, config: MachineConfig): Transition {
        if (state.sessionId == 0L || state.busy || state.declined) return Transition(state)
        if (state.waitingUnlock) return decide(state.copy(waitingUnlock = false), config.copy(locked = false))
        // The prompt was swiped away without an answer and the user allows asking again.
        val mayAskAgain = !config.askOncePerSession && config.mode == OperatingMode.ASK && state.handled &&
            (state.phase == ConnectionPhase.USB_CONNECTED || state.phase == ConnectionPhase.CONNECTION_UNVERIFIED)
        return if (mayAskAgain) decide(state.copy(handled = false), config) else Transition(state)
    }

    private fun onConfig(state: MachineState, config: MachineConfig): Transition {
        val promptObsolete = state.phase == ConnectionPhase.WAITING_USER_CONFIRMATION &&
            (!config.monitoring || config.mode == OperatingMode.MANUAL)
        if (promptObsolete) {
            return Transition(state.copy(phase = restingPhase(state)), listOf(MachineEffect.CancelPrompt))
        }
        if (state.waitingUnlock && config.mode != OperatingMode.AUTO) {
            return decide(state.copy(waitingUnlock = false), config)
        }
        val notificationsRestored = state.phase == ConnectionPhase.PERMISSION_REQUIRED &&
            state.error == ControlError.NOTIFICATIONS_DISABLED && config.canNotify
        if (notificationsRestored) {
            return decide(state.copy(phase = restingPhase(state), error = null), config)
        }
        val describesLinkOnly = state.phase == ConnectionPhase.USB_CONNECTED ||
            state.phase == ConnectionPhase.CONNECTION_UNVERIFIED
        return if (state.sessionId != 0L && describesLinkOnly) decide(state, config) else Transition(state)
    }

    /** The phase that describes the cable when nothing else is going on. */
    private fun restingPhase(state: MachineState): ConnectionPhase = when {
        state.sessionId == 0L -> ConnectionPhase.DISCONNECTED
        state.tether == TetherStatus.ACTIVE -> ConnectionPhase.TETHERING_ACTIVE
        state.declined || state.link == LinkKind.CHARGER -> ConnectionPhase.CHARGING_ONLY
        state.link == LinkKind.USB_DATA -> ConnectionPhase.USB_CONNECTED
        else -> ConnectionPhase.CONNECTION_UNVERIFIED
    }

    private fun Transition.prepend(effect: MachineEffect) = copy(effects = listOf(effect) + effects)
}
