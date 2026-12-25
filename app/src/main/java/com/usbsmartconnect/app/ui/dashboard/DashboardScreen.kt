package com.usbsmartconnect.app.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.core.permissions.PermissionSnapshot
import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.model.PortState
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.statemachine.MachineState
import com.usbsmartconnect.app.ui.MainViewModel
import com.usbsmartconnect.app.ui.components.Page
import com.usbsmartconnect.app.ui.components.Section
import com.usbsmartconnect.app.ui.components.StatusRow
import com.usbsmartconnect.app.ui.components.SwitchRow
import com.usbsmartconnect.app.ui.components.label
import com.usbsmartconnect.app.ui.components.message
import com.usbsmartconnect.app.ui.theme.LocalStatusColors

@Composable
private fun ConnectionPhase.color(): Color {
    val colors = LocalStatusColors.current
    return when (this) {
        ConnectionPhase.TETHERING_ACTIVE, ConnectionPhase.USB_CONNECTED -> colors.ok
        ConnectionPhase.DISCONNECTED, ConnectionPhase.CHARGING_ONLY -> colors.idle
        ConnectionPhase.ERROR -> colors.error
        else -> colors.warning
    }
}

@Composable
fun DashboardScreen(
    state: MachineState,
    port: PortState,
    settings: AppSettings,
    permissions: PermissionSnapshot,
    monitorRunning: Boolean,
    onShare: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onDetails: () -> Unit,
    onMonitoring: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalStatusColors.current
    val active = state.phase == ConnectionPhase.TETHERING_ACTIVE
    // The cable is in, but the connection still has to prove stable before the user is asked.
    val settling = state.phase == ConnectionPhase.DISCONNECTED && port != PortState.UNKNOWN && port != PortState.UNPLUGGED
    Page {
        Section {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val tint = state.phase.color()
                Box(
                    Modifier
                        .size(88.dp)
                        .background(tint.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_usb), contentDescription = null, Modifier.size(44.dp), tint)
                }
                Text(
                    stringResource(if (settling) R.string.phase_settling else state.phase.label),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                val hint = when {
                    state.waitingUnlock -> R.string.home_unlock_hint
                    state.error != null -> state.error.message
                    active -> R.string.home_active_hint
                    settling -> R.string.home_settling_hint
                    state.phase == ConnectionPhase.DISCONNECTED -> R.string.home_plug_hint
                    else -> null
                }
                if (hint != null) {
                    Text(
                        stringResource(hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                if (state.attempt > 1) {
                    Text(
                        stringResource(R.string.home_attempt, state.attempt, ConnectionTiming.MAX_ATTEMPTS),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { if (state.busy) onCancel() else onShare(!active) },
                    enabled = state.sessionId != 0L,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    Text(
                        stringResource(
                            when {
                                state.busy -> R.string.cancel
                                active -> R.string.home_turn_off
                                state.error != null -> R.string.retry
                                else -> R.string.home_turn_on
                            },
                        ),
                    )
                }
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.home_open_settings)) }
                if (state.error != null) {
                    TextButton(onDetails) { Text(stringResource(R.string.home_error_details)) }
                }
            }
        }
        Section {
            SwitchRow(
                stringResource(R.string.home_monitoring),
                settings.monitoringEnabled,
                stringResource(R.string.home_monitor_blocked).takeIf { settings.monitoringEnabled && !monitorRunning },
                onMonitoring,
            )
        }
        Section {
            val (tetherText, tetherColor) = when (state.tether) {
                TetherStatus.ACTIVE -> R.string.status_on to colors.ok
                TetherStatus.INACTIVE -> R.string.status_off to colors.idle
                TetherStatus.UNKNOWN -> R.string.status_unknown to colors.warning
            }
            StatusRow(stringResource(R.string.home_tether), stringResource(tetherText), tetherColor)
            StatusRow(
                stringResource(R.string.home_accessibility),
                stringResource(if (permissions.accessibility) R.string.status_on else R.string.status_off),
                if (permissions.accessibility) colors.ok else colors.warning,
            )
            StatusRow(
                stringResource(R.string.home_method),
                stringResource(MainViewModel.effectiveMethod(settings.method, permissions).label),
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatusRow(
                stringResource(R.string.home_mode),
                stringResource(settings.mode.label),
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatusRow(
                stringResource(R.string.home_internet),
                stringResource(if (permissions.internet) R.string.status_online else R.string.status_offline),
                if (permissions.internet) colors.ok else colors.warning,
            )
        }
    }
}
