package com.usbsmartconnect.app.ui.settings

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
import com.usbsmartconnect.app.BuildConfig
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.MethodPreference
import com.usbsmartconnect.app.domain.model.OperatingMode
import com.usbsmartconnect.app.domain.model.ThemeMode
import com.usbsmartconnect.app.ui.components.ChoiceRow
import com.usbsmartconnect.app.ui.components.ConfirmDialog
import com.usbsmartconnect.app.ui.components.Page
import com.usbsmartconnect.app.ui.components.Section
import com.usbsmartconnect.app.ui.components.SwitchRow
import com.usbsmartconnect.app.ui.components.description
import com.usbsmartconnect.app.ui.components.label

private enum class Dialog { AUTO, RESET, CLEAR }

@Composable
fun SettingsScreen(
    settings: AppSettings,
    language: String,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onLanguage: (String) -> Unit,
    onPermissions: () -> Unit,
    onDiagnostics: () -> Unit,
    onReset: () -> Unit,
    onClearHistory: () -> Unit,
) {
    var dialog by rememberSaveable { mutableStateOf<Dialog?>(null) }
    Page {
        Section(stringResource(R.string.settings_mode)) {
            OperatingMode.entries.forEach { mode ->
                ChoiceRow(stringResource(mode.label), settings.mode == mode, stringResource(mode.description)) {
                    when {
                        settings.mode == mode -> Unit
                        mode == OperatingMode.AUTO -> dialog = Dialog.AUTO
                        else -> onUpdate { it.copy(mode = mode) }
                    }
                }
            }
        }
        Section(stringResource(R.string.settings_behavior)) {
            SwitchRow(
                stringResource(R.string.settings_boot),
                settings.startOnBoot,
                stringResource(R.string.settings_boot_desc),
            ) { on -> onUpdate { it.copy(startOnBoot = on) } }
            SwitchRow(
                stringResource(R.string.settings_status),
                settings.detailedStatusNotification,
                stringResource(R.string.settings_status_desc),
            ) { on -> onUpdate { it.copy(detailedStatusNotification = on) } }
            SwitchRow(
                stringResource(R.string.settings_once),
                settings.askOncePerSession,
                stringResource(R.string.settings_once_desc),
            ) { on -> onUpdate { it.copy(askOncePerSession = on) } }
            SwitchRow(
                stringResource(R.string.settings_power),
                settings.askOnUsbPower,
                stringResource(R.string.settings_power_desc),
            ) { on -> onUpdate { it.copy(askOnUsbPower = on) } }
        }
        Section(stringResource(R.string.settings_method)) {
            Text(
                stringResource(R.string.settings_method_desc),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MethodPreference.entries.forEach { method ->
                ChoiceRow(stringResource(method.label), settings.method == method) {
                    onUpdate { it.copy(method = method) }
                }
            }
        }
        Section(stringResource(R.string.settings_language)) {
            // Language names are shown in their own language.
            listOf("" to stringResource(R.string.option_system), "vi" to "Tiếng Việt", "en" to "English")
                .forEach { (tag, name) -> ChoiceRow(name, language == tag) { onLanguage(tag) } }
        }
        Section(stringResource(R.string.settings_theme)) {
            ThemeMode.entries.forEach { theme ->
                val name = when (theme) {
                    ThemeMode.SYSTEM -> R.string.option_system
                    ThemeMode.LIGHT -> R.string.option_light
                    ThemeMode.DARK -> R.string.option_dark
                }
                ChoiceRow(stringResource(name), settings.theme == theme) { onUpdate { it.copy(theme = theme) } }
            }
        }
        Section(stringResource(R.string.settings_data)) {
            val padding = Modifier.padding(horizontal = 4.dp)
            TextButton(onPermissions, padding) { Text(stringResource(R.string.nav_permissions)) }
            TextButton(onDiagnostics, padding) { Text(stringResource(R.string.nav_diagnostics)) }
            TextButton({ dialog = Dialog.CLEAR }, padding) { Text(stringResource(R.string.settings_clear)) }
            TextButton({ dialog = Dialog.RESET }, padding) { Text(stringResource(R.string.settings_reset)) }
            Text(
                stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val close = { dialog = null }
    when (dialog) {
        Dialog.AUTO -> ConfirmDialog(
            stringResource(R.string.auto_confirm_title),
            stringResource(R.string.auto_confirm_text),
            close,
        ) { onUpdate { it.copy(mode = OperatingMode.AUTO) } }
        Dialog.RESET -> ConfirmDialog(
            stringResource(R.string.settings_reset),
            stringResource(R.string.settings_reset_text),
            close,
            onReset,
        )
        Dialog.CLEAR -> ConfirmDialog(
            stringResource(R.string.settings_clear),
            stringResource(R.string.settings_clear_text),
            close,
            onClearHistory,
        )
        null -> Unit
    }
}
