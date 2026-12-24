package com.usbsmartconnect.app.data.repository

import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.HistoryEntry
import com.usbsmartconnect.app.domain.model.HistoryResult
import com.usbsmartconnect.app.domain.model.HistoryType
import com.usbsmartconnect.app.domain.statemachine.ConnectionStateMachine
import com.usbsmartconnect.app.domain.statemachine.MachineConfig
import com.usbsmartconnect.app.domain.statemachine.MachineEffect
import com.usbsmartconnect.app.domain.statemachine.MachineEvent
import com.usbsmartconnect.app.domain.statemachine.MachineState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Owns the connection state. Every event goes through one queue, so transitions never race;
 * long-running control work happens in a separate job that reports back as an event.
 */
class ConnectionCoordinator(
    private val scope: CoroutineScope,
    private val usb: UsbSource,
    private val settings: SettingsRepository,
    private val notifier: Notifier,
    private val executor: ControlExecutor,
    private val history: HistoryRepository,
    private val sessions: SessionStore,
    private val isLocked: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val events = Channel<MachineEvent>(Channel.UNLIMITED)
    private val _state = MutableStateFlow(MachineState())
    val state: StateFlow<MachineState> = _state.asStateFlow()

    private var controlJob: Job? = null
    private var currentSettings = AppSettings()

    fun start() {
        scope.launch {
            currentSettings = settings.settings.first()
            _state.value = sessions.restore()
            launch {
                settings.settings.collect {
                    currentSettings = it
                    send(MachineEvent.ConfigChanged)
                }
            }
            launch { usb.tether.collect { send(MachineEvent.TetherChanged(it)) } }
            launch { usb.link.filterNotNull().collect { send(MachineEvent.LinkChanged(it)) } }
            for (event in events) process(event)
        }
    }

    fun send(event: MachineEvent) {
        events.trySend(event)
    }

    private suspend fun process(event: MachineEvent) {
        val before = _state.value
        val transition = ConnectionStateMachine.reduce(before, event, config())
        _state.value = transition.state
        if (transition.state != before) sessions.save(transition.state)
        transition.effects.forEach { apply(it) }
    }

    private fun config() = MachineConfig(
        monitoring = currentSettings.monitoringEnabled,
        mode = currentSettings.mode,
        askOncePerSession = currentSettings.askOncePerSession,
        askOnUsbPower = currentSettings.askOnUsbPower,
        canNotify = notifier.canNotify(),
        locked = isLocked(),
    )

    private suspend fun apply(effect: MachineEffect) {
        when (effect) {
            is MachineEffect.ShowPrompt -> {
                notifier.clearOutcome()
                notifier.showPrompt(effect.sessionId, effect.hostConfirmed)
            }
            MachineEffect.CancelPrompt -> notifier.cancelPrompt()
            is MachineEffect.StartControl -> startControl(effect)
            MachineEffect.CancelControl -> controlJob?.cancel()
            is MachineEffect.ReportOutcome -> report(effect)
            MachineEffect.ReportActivated -> notifier.showActivated()
            MachineEffect.ClearResult -> notifier.clearOutcome()
            is MachineEffect.SessionStarted -> log(effect.sessionId, HistoryType.USB_CONNECTED)
            is MachineEffect.SessionEnded -> log(effect.sessionId, HistoryType.USB_DISCONNECTED)
            is MachineEffect.ChoiceMade ->
                log(effect.sessionId, if (effect.accepted) HistoryType.USER_ACCEPTED else HistoryType.USER_DECLINED)
        }
    }

    private fun startControl(effect: MachineEffect.StartControl) {
        controlJob?.cancel()
        controlJob = scope.launch {
            val outcome = try {
                withTimeout(CONTROL_TIMEOUT_MS) {
                    executor.execute(effect.enable) { send(MachineEvent.ControlStarted(effect.requestId)) }
                }
            } catch (_: TimeoutCancellationException) {
                ControlOutcome.Failed(null, ControlError.TIMEOUT)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ControlOutcome.Failed(null, ControlError.INTERNAL, e.toString())
            }
            send(MachineEvent.ControlFinished(effect.requestId, outcome))
        }
    }

    private suspend fun report(effect: MachineEffect.ReportOutcome) {
        notifier.showOutcome(effect.enable, effect.outcome)
        val type = if (effect.enable) HistoryType.ENABLE_RESULT else HistoryType.DISABLE_RESULT
        val base = HistoryEntry(now(), effect.sessionId, type)
        history.add(
            when (val outcome = effect.outcome) {
                is ControlOutcome.Verified -> base.copy(method = outcome.method, result = HistoryResult.VERIFIED)
                is ControlOutcome.Unverified ->
                    base.copy(method = outcome.method, result = HistoryResult.UNVERIFIED, error = outcome.reason)
                is ControlOutcome.Failed -> base.copy(
                    method = outcome.method,
                    result = HistoryResult.FAILED,
                    error = outcome.error,
                    detail = outcome.detail,
                )
            },
        )
    }

    private suspend fun log(sessionId: Long, type: HistoryType) = history.add(HistoryEntry(now(), sessionId, type))

    private companion object {
        const val CONTROL_TIMEOUT_MS = 45_000L
    }
}
