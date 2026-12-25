package com.usbsmartconnect.app.data.repository

import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.data.diagnostics.Tracer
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

data class OperationSummary(
    val enable: Boolean,
    val outcome: ControlOutcome,
    val attempts: Int,
    val durationMillis: Long,
)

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
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val tracer: Tracer = Tracer.NONE,
) {
    private val events = Channel<MachineEvent>(Channel.UNLIMITED)
    private val _state = MutableStateFlow(MachineState())
    val state: StateFlow<MachineState> = _state.asStateFlow()

    private val _lastOperation = MutableStateFlow<OperationSummary?>(null)

    /** The most recent finished request in this process, for the diagnostics screen. */
    val lastOperation: StateFlow<OperationSummary?> = _lastOperation.asStateFlow()

    private var controlJob: Job? = null
    private var currentSettings = AppSettings()

    fun start() {
        scope.launch {
            currentSettings = settings.settings.first()
            _state.value = sessions.restore()
            _state.value.let { trace("PROCESS_STARTED", "restored=${it.sessionId != 0L} uncertain=${it.uncertain}") }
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
        if (transition.state.phase != before.phase || transition.state.sessionId != before.sessionId) {
            trace("STATE", "${before.phase} -> ${transition.state.phase} because ${event.describe()}")
        }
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
                trace("PROMPT_SHOWN", "host=${effect.hostConfirmed}")
            }
            MachineEffect.CancelPrompt -> notifier.cancelPrompt()
            is MachineEffect.StartControl -> startControl(effect)
            MachineEffect.CancelControl -> {
                controlJob?.cancel()
                trace("OPERATION_CANCELLED")
            }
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
        val previous = controlJob
        previous?.cancel()
        controlJob = scope.launch {
            // Two operations must never drive the Settings page at the same time.
            previous?.join()
            val startedAt = clock()
            var attempts = 1
            tracer.trace("OPERATION_STARTED", effect.sessionId, effect.requestId, "enable=${effect.enable}")
            val outcome = try {
                withTimeout(CONTROL_TIMEOUT_MS) {
                    executor.execute(effect.enable) { step, attempt ->
                        attempts = attempt
                        tracer.trace("STEP", effect.sessionId, effect.requestId, "$step attempt=$attempt")
                        send(MachineEvent.ControlProgress(effect.requestId, step, attempt))
                    }
                }
            } catch (_: TimeoutCancellationException) {
                ControlOutcome.Failed(null, ControlError.TIMEOUT)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ControlOutcome.Failed(null, ControlError.INTERNAL, e.toString())
            }
            val duration = clock() - startedAt
            _lastOperation.value = OperationSummary(effect.enable, outcome, attempts, duration)
            tracer.trace("OPERATION_FINISHED", effect.sessionId, effect.requestId, "${duration}ms attempts=$attempts $outcome")
            send(MachineEvent.ControlFinished(effect.requestId, outcome))
        }
    }

    private suspend fun report(effect: MachineEffect.ReportOutcome) {
        notifier.showOutcome(effect.sessionId, effect.enable, effect.outcome)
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

    private fun trace(event: String, detail: String = "") =
        _state.value.let { tracer.trace(event, it.sessionId, it.requestId, detail) }

    private fun MachineEvent.describe(): String = when (this) {
        is MachineEvent.LinkChanged -> "link $link"
        is MachineEvent.TetherChanged -> "tether $status"
        is MachineEvent.ControlProgress -> "step $step"
        is MachineEvent.ControlFinished -> "finished"
        is MachineEvent.Accepted -> "user yes"
        is MachineEvent.Declined -> "user no"
        is MachineEvent.PromptDismissed -> "prompt dismissed"
        is MachineEvent.ControlRequested -> "user request enable=$enable"
        MachineEvent.CancelRequested -> "user cancel"
        MachineEvent.Unlocked -> "unlocked"
        MachineEvent.ConfigChanged -> "config"
        MachineEvent.MonitoringGap -> "monitoring gap"
    }

    private companion object {
        /** Backstop only: the executor keeps its own, shorter deadline. */
        const val CONTROL_TIMEOUT_MS = ConnectionTiming.OPERATION_DEADLINE + 10_000L
    }
}
