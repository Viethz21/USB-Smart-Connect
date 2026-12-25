package com.usbsmartconnect.app.data.repository

import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.ControlStep
import com.usbsmartconnect.app.domain.model.HistoryEntry
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.PortState
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.statemachine.MachineState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)

    /** Restores defaults but keeps onboarding completed. */
    suspend fun reset()
}

interface HistoryRepository {
    val entries: StateFlow<List<HistoryEntry>>
    suspend fun add(entry: HistoryEntry)
    suspend fun clear()
}

/** Remembers the current cable session so a restarted process does not ask twice. */
interface SessionStore {
    /** The saved session; [MachineState.uncertain] is set when the cable may have been replugged since. */
    suspend fun restore(): MachineState
    suspend fun save(state: MachineState)
}

interface UsbSource {
    /** Null until the first reading has settled. */
    val link: StateFlow<LinkKind?>
    val tether: StateFlow<TetherStatus>
    val port: StateFlow<PortState>

    /** The cable is in and [port] has not changed for a while. */
    val steady: StateFlow<Boolean>

    /** Re-reads the current state from the system instead of waiting for the next event. */
    fun reconcile()
}

interface Notifier {
    fun canNotify(): Boolean
    fun showPrompt(sessionId: Long, hostConfirmed: Boolean)
    fun cancelPrompt()
    fun showOutcome(sessionId: Long, enable: Boolean, outcome: ControlOutcome)
    fun showActivated()
    fun clearOutcome()
}

interface ControlExecutor {
    /** [onStep] reports real progress together with the current attempt, counted from 1. */
    suspend fun execute(enable: Boolean, onStep: (ControlStep, Int) -> Unit): ControlOutcome
}
