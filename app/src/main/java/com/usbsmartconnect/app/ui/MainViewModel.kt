package com.usbsmartconnect.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.usbsmartconnect.app.UsbSmartConnectApp
import com.usbsmartconnect.app.core.permissions.PermissionSnapshot
import com.usbsmartconnect.app.data.repository.OperationSummary
import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.HistoryEntry
import com.usbsmartconnect.app.domain.model.MethodPreference
import com.usbsmartconnect.app.domain.model.PortState
import com.usbsmartconnect.app.domain.statemachine.MachineEvent
import com.usbsmartconnect.app.domain.statemachine.MachineState
import com.usbsmartconnect.app.service.UsbAccessibilityService
import com.usbsmartconnect.app.service.UsbMonitorService
import com.usbsmartconnect.app.tethering.ShizukuStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val container = UsbSmartConnectApp.container(app)

    /** Null until the stored settings have been read. */
    val settings: StateFlow<AppSettings?> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val connection: StateFlow<MachineState> = container.coordinator.state
    val history: StateFlow<List<HistoryEntry>> = container.history.entries
    val monitorRunning: StateFlow<Boolean> = UsbMonitorService.isRunning
    val port: StateFlow<PortState> = container.monitor.port
    val lastOperation: StateFlow<OperationSummary?> = container.coordinator.lastOperation
    val accessibilityConnected: StateFlow<UsbAccessibilityService?> = UsbAccessibilityService.connected
    val diagnosticLines: StateFlow<List<String>> = container.diagnostics.lines
    private val _permissions = MutableStateFlow(PermissionSnapshot())
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    /** Called whenever the app returns to the front, since permissions change outside of it. */
    fun refresh() {
        _permissions.value = container.permissions.read()
        container.monitor.reconcile()
        container.coordinator.send(MachineEvent.ConfigChanged)
        viewModelScope.launch {
            if (container.settings.settings.first().monitoringEnabled && !monitorRunning.value) startMonitor()
        }
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun setMonitoring(enabled: Boolean) {
        viewModelScope.launch {
            container.settings.update { it.copy(monitoringEnabled = enabled) }
            // Turning it off is handled by the service, which watches the setting.
            if (enabled) startMonitor()
        }
    }

    fun finishOnboarding() {
        update { it.copy(onboardingDone = true) }
        setMonitoring(true)
    }

    fun setSharing(enable: Boolean) = container.coordinator.send(MachineEvent.ControlRequested(enable))

    fun cancelRequest() = container.coordinator.send(MachineEvent.CancelRequested)

    fun clearDiagnostics() {
        viewModelScope.launch { container.diagnostics.clear() }
    }

    fun resetSettings() {
        viewModelScope.launch { container.settings.reset() }
    }

    fun clearHistory() {
        viewModelScope.launch { container.history.clear() }
    }

    fun requestShizuku() = container.shizuku.requestPermission()

    private fun startMonitor() {
        UsbMonitorService.start(getApplication())
    }

    companion object {
        /** The method the next request is expected to use. */
        fun effectiveMethod(preference: MethodPreference, permissions: PermissionSnapshot): ControlMethod {
            val shizuku = permissions.shizuku == ShizukuStatus.READY
            return when (preference) {
                MethodPreference.AUTOMATIC -> when {
                    shizuku -> ControlMethod.SHIZUKU
                    permissions.accessibility -> ControlMethod.ACCESSIBILITY
                    else -> ControlMethod.SETTINGS
                }
                MethodPreference.SHIZUKU -> if (shizuku) ControlMethod.SHIZUKU else ControlMethod.SETTINGS
                MethodPreference.ACCESSIBILITY ->
                    if (permissions.accessibility) ControlMethod.ACCESSIBILITY else ControlMethod.SETTINGS
                MethodPreference.SETTINGS -> ControlMethod.SETTINGS
            }
        }
    }
}
