package com.usbsmartconnect.app.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.usbsmartconnect.app.BuildConfig
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.core.permissions.PermissionSnapshot
import com.usbsmartconnect.app.data.repository.OperationSummary
import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.ControlOutcome
import com.usbsmartconnect.app.domain.model.PortState
import com.usbsmartconnect.app.domain.statemachine.MachineState
import com.usbsmartconnect.app.ui.components.Page
import com.usbsmartconnect.app.ui.components.Section
import com.usbsmartconnect.app.ui.components.StatusRow
import com.usbsmartconnect.app.ui.components.SwitchRow

private const val VISIBLE_LINES = 60

private class Fact(@param:StringRes val label: Int, val key: String, val value: String)

/** Class names are not usable here: the release build shortens them. */
private fun ControlOutcome.code(): String = when (this) {
    is ControlOutcome.Verified -> "VERIFIED"
    is ControlOutcome.Unverified -> "UNVERIFIED $reason"
    is ControlOutcome.Failed -> "FAILED $error"
}

/** Codes are shown untranslated on purpose: they are what a bug report needs. */
private fun facts(
    state: MachineState,
    port: PortState,
    settings: AppSettings,
    permissions: PermissionSnapshot,
    accessibilityConnected: Boolean,
    monitorRunning: Boolean,
    last: OperationSummary?,
) = listOf(
    Fact(R.string.diag_app, "app", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"),
    Fact(R.string.diag_device, "device", "${Build.MANUFACTURER} ${Build.MODEL}"),
    Fact(R.string.diag_android, "android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"),
    // ColorOS has no public version API; its build number identifies the release.
    Fact(R.string.diag_build, "build", Build.DISPLAY),
    Fact(R.string.diag_port, "usb", "$port / ${state.link}"),
    Fact(R.string.diag_phase, "state", "${state.phase} #${state.sessionId}"),
    Fact(R.string.diag_tether, "tethering", state.tether.name),
    Fact(R.string.diag_method, "method", settings.method.name),
    Fact(R.string.diag_accessibility, "accessibility", "granted=${permissions.accessibility} connected=$accessibilityConnected"),
    Fact(R.string.diag_background, "background", "monitor=$monitorRunning allowed=${permissions.backgroundAllowed}"),
    Fact(R.string.diag_attempt, "attempt", "${state.attempt}/${ConnectionTiming.MAX_ATTEMPTS}"),
    Fact(R.string.diag_error, "last error", (state.error ?: "-").toString()),
    Fact(
        R.string.diag_operation,
        "last operation",
        last?.let { "${it.durationMillis} ms, ${it.attempts}x, ${it.outcome.code()}" } ?: "-",
    ),
)

@Composable
fun DiagnosticsScreen(
    state: MachineState,
    port: PortState,
    settings: AppSettings,
    permissions: PermissionSnapshot,
    accessibilityConnected: Boolean,
    monitorRunning: Boolean,
    last: OperationSummary?,
    lines: List<String>,
    onDetailed: (Boolean) -> Unit,
    onClear: () -> Unit,
) {
    val facts = facts(state, port, settings, permissions, accessibilityConnected, monitorRunning, last)
    val context = LocalContext.current
    Page {
        Section {
            facts.forEach { StatusRow(stringResource(it.label), it.value, MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Section {
            SwitchRow(
                stringResource(R.string.diag_detailed),
                settings.detailedDiagnostics,
                stringResource(R.string.diag_detailed_desc),
                onDetailed,
            )
            val padding = Modifier.padding(horizontal = 4.dp)
            TextButton({ copy(context, facts, lines) }, padding) { Text(stringResource(R.string.diag_copy)) }
            TextButton(onClear, padding) { Text(stringResource(R.string.diag_clear)) }
        }
        if (lines.isNotEmpty()) {
            Section(stringResource(R.string.diag_events)) {
                Text(
                    lines.takeLast(VISIBLE_LINES).asReversed().joinToString("\n"),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

private fun copy(context: Context, facts: List<Fact>, lines: List<String>) {
    val report = facts.joinToString("\n") { "${it.key}: ${it.value}" } + "\n\n" + lines.joinToString("\n")
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("USB Smart Connect", report))
}
