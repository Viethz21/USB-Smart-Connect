package com.usbsmartconnect.app.ui.components

import androidx.annotation.StringRes
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.HistoryResult
import com.usbsmartconnect.app.domain.model.HistoryType
import com.usbsmartconnect.app.domain.model.MethodPreference
import com.usbsmartconnect.app.domain.model.OperatingMode

@get:StringRes
val ConnectionPhase.label: Int
    get() = when (this) {
        ConnectionPhase.DISCONNECTED -> R.string.phase_disconnected
        ConnectionPhase.USB_CONNECTED -> R.string.phase_usb_connected
        ConnectionPhase.CONNECTION_UNVERIFIED -> R.string.phase_connection_unverified
        ConnectionPhase.WAITING_USER_CONFIRMATION -> R.string.phase_waiting
        ConnectionPhase.CHARGING_ONLY -> R.string.phase_charging
        ConnectionPhase.CHECKING_PERMISSION -> R.string.phase_checking
        ConnectionPhase.WAITING_FOR_USB -> R.string.phase_waiting_usb
        ConnectionPhase.WAITING_FOR_ACCESSIBILITY -> R.string.phase_waiting_accessibility
        ConnectionPhase.VERIFYING_TETHERING -> R.string.phase_verifying
        ConnectionPhase.RETRY_WAIT -> R.string.phase_retry
        ConnectionPhase.ENABLING_TETHERING -> R.string.phase_enabling
        ConnectionPhase.TETHERING_ACTIVE -> R.string.phase_active
        ConnectionPhase.TETHERING_UNVERIFIED -> R.string.phase_unverified
        ConnectionPhase.DISABLING_TETHERING -> R.string.phase_disabling
        ConnectionPhase.PERMISSION_REQUIRED -> R.string.phase_permission
        ConnectionPhase.ERROR -> R.string.phase_error
    }

@get:StringRes
val ControlError.message: Int
    get() = when (this) {
        ControlError.USB_NOT_CONNECTED -> R.string.error_usb_not_connected
        ControlError.NOTIFICATIONS_DISABLED -> R.string.error_notifications
        ControlError.ACCESSIBILITY_DISABLED -> R.string.error_accessibility
        ControlError.ACCESSIBILITY_NOT_READY -> R.string.error_accessibility_not_ready
        ControlError.SETTINGS_NOT_READY -> R.string.error_settings_not_ready
        ControlError.METHOD_UNSUPPORTED -> R.string.error_unsupported
        ControlError.SHIZUKU_UNAVAILABLE -> R.string.error_shizuku_unavailable
        ControlError.SHIZUKU_COMMAND_FAILED -> R.string.error_shizuku_command
        ControlError.SCREEN_LOCKED -> R.string.error_locked
        ControlError.SWITCH_NOT_FOUND -> R.string.error_switch_not_found
        ControlError.SWITCH_HIDDEN -> R.string.error_switch_hidden
        ControlError.SWITCH_DISABLED -> R.string.error_switch_disabled
        ControlError.SETTINGS_NOT_AVAILABLE -> R.string.error_settings_missing
        ControlError.BACKGROUND_START_BLOCKED -> R.string.error_background
        ControlError.MANUAL_ACTION_NEEDED -> R.string.error_manual
        ControlError.NOT_VERIFIED -> R.string.error_not_verified
        ControlError.TIMEOUT -> R.string.error_timeout
        ControlError.INTERNAL -> R.string.error_internal
    }

@get:StringRes
val ControlMethod.label: Int
    get() = when (this) {
        ControlMethod.NATIVE -> R.string.method_native
        ControlMethod.SHIZUKU -> R.string.method_shizuku
        ControlMethod.ACCESSIBILITY -> R.string.method_accessibility
        ControlMethod.SETTINGS -> R.string.method_settings
    }

@get:StringRes
val MethodPreference.label: Int
    get() = when (this) {
        MethodPreference.AUTOMATIC -> R.string.method_automatic
        MethodPreference.SHIZUKU -> R.string.method_shizuku
        MethodPreference.ACCESSIBILITY -> R.string.method_accessibility
        MethodPreference.SETTINGS -> R.string.method_settings
    }

@get:StringRes
val OperatingMode.label: Int
    get() = when (this) {
        OperatingMode.ASK -> R.string.mode_ask
        OperatingMode.AUTO -> R.string.mode_auto
        OperatingMode.MANUAL -> R.string.mode_manual
    }

@get:StringRes
val OperatingMode.description: Int
    get() = when (this) {
        OperatingMode.ASK -> R.string.mode_ask_desc
        OperatingMode.AUTO -> R.string.mode_auto_desc
        OperatingMode.MANUAL -> R.string.mode_manual_desc
    }

@get:StringRes
val HistoryType.label: Int
    get() = when (this) {
        HistoryType.USB_CONNECTED -> R.string.history_connected
        HistoryType.USB_DISCONNECTED -> R.string.history_disconnected
        HistoryType.USER_ACCEPTED -> R.string.history_accepted
        HistoryType.USER_DECLINED -> R.string.history_declined
        HistoryType.ENABLE_RESULT -> R.string.history_enable
        HistoryType.DISABLE_RESULT -> R.string.history_disable
    }

@get:StringRes
val HistoryResult.label: Int
    get() = when (this) {
        HistoryResult.VERIFIED -> R.string.history_verified
        HistoryResult.UNVERIFIED -> R.string.history_unverified
        HistoryResult.FAILED -> R.string.history_failed
    }
