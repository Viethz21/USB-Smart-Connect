package com.usbsmartconnect.app.ui.permissions

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.core.permissions.PermissionSnapshot
import com.usbsmartconnect.app.core.utils.SettingsNavigator
import com.usbsmartconnect.app.tethering.ShizukuStatus
import com.usbsmartconnect.app.ui.components.ConfirmDialog
import com.usbsmartconnect.app.ui.components.Page
import com.usbsmartconnect.app.ui.components.Section
import com.usbsmartconnect.app.ui.components.StatusRow
import com.usbsmartconnect.app.ui.theme.LocalStatusColors

class PermissionActions(
    val navigator: SettingsNavigator,
    val open: (Intent) -> Unit,
    val requestShizuku: () -> Unit,
    val refresh: () -> Unit,
)

@Composable
fun PermissionsScreen(permissions: PermissionSnapshot, actions: PermissionActions) = Page {
    NotificationCard(permissions, actions)
    AccessibilityCard(permissions, actions)
    BackgroundCards(permissions, actions)
    ShizukuCard(permissions, actions)
}

@Composable
private fun PermissionCard(
    title: Int,
    description: Int,
    granted: Boolean?,
    status: Int = when (granted) {
        true -> R.string.perm_granted
        false -> R.string.perm_missing
        null -> R.string.perm_check
    },
    buttons: @Composable () -> Unit,
) {
    val colors = LocalStatusColors.current
    Section {
        StatusRow(stringResource(title), stringResource(status), if (granted == true) colors.ok else colors.warning)
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                stringResource(description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(Modifier.padding(horizontal = 4.dp)) { buttons() }
    }
}

@Composable
private fun Action(label: Int, onClick: () -> Unit) = TextButton(onClick) { Text(stringResource(label)) }

@Composable
fun NotificationCard(permissions: PermissionSnapshot, actions: PermissionActions) {
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { actions.refresh() }
    PermissionCard(R.string.perm_notifications, R.string.perm_notifications_desc, permissions.notifications) {
        if (!permissions.notifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Action(R.string.perm_grant) { request.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        Action(R.string.perm_open) { actions.open(actions.navigator.notificationIntent()) }
    }
}

@Composable
fun AccessibilityCard(permissions: PermissionSnapshot, actions: PermissionActions) {
    var explain by rememberSaveable { mutableStateOf(false) }
    PermissionCard(R.string.perm_accessibility, R.string.perm_accessibility_desc, permissions.accessibility) {
        Action(R.string.perm_open) {
            if (permissions.accessibility) actions.open(actions.navigator.accessibilityIntent()) else explain = true
        }
        if (!permissions.accessibility) {
            Action(R.string.perm_app_info) { actions.open(actions.navigator.appInfoIntent()) }
        }
    }
    if (explain) {
        ConfirmDialog(
            stringResource(R.string.consent_title),
            stringResource(R.string.accessibility_description),
            onDismiss = { explain = false },
            onConfirm = { actions.open(actions.navigator.accessibilityIntent()) },
        )
    }
}

@Composable
fun BackgroundCards(permissions: PermissionSnapshot, actions: PermissionActions) {
    PermissionCard(R.string.perm_background, R.string.perm_background_desc, permissions.backgroundAllowed) {
        Action(R.string.perm_open) { actions.open(actions.navigator.appInfoIntent()) }
    }
    PermissionCard(R.string.perm_battery, R.string.perm_battery_desc, permissions.batteryUnrestricted) {
        Action(R.string.perm_open) { actions.open(actions.navigator.batteryIntent()) }
    }
    PermissionCard(R.string.perm_autostart, R.string.perm_autostart_desc, granted = null) {
        Action(R.string.perm_open) { actions.open(actions.navigator.autoStartIntent()) }
    }
}

@Composable
private fun ShizukuCard(permissions: PermissionSnapshot, actions: PermissionActions) {
    val status = when (permissions.shizuku) {
        ShizukuStatus.NOT_INSTALLED -> R.string.perm_not_installed
        ShizukuStatus.NOT_RUNNING -> R.string.perm_not_running
        ShizukuStatus.NOT_GRANTED -> R.string.perm_missing
        ShizukuStatus.READY -> R.string.perm_granted
    }
    val ready = permissions.shizuku == ShizukuStatus.READY
    PermissionCard(R.string.perm_shizuku, R.string.perm_shizuku_desc, ready, status) {
        when (permissions.shizuku) {
            ShizukuStatus.NOT_GRANTED -> Action(R.string.perm_grant, actions.requestShizuku)
            ShizukuStatus.NOT_RUNNING, ShizukuStatus.READY ->
                actions.navigator.shizukuIntent()?.let { Action(R.string.perm_open) { actions.open(it) } }
            ShizukuStatus.NOT_INSTALLED -> Unit
        }
    }
}
