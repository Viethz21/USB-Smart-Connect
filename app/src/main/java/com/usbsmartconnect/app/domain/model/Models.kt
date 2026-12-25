package com.usbsmartconnect.app.domain.model

enum class OperatingMode { ASK, AUTO, MANUAL }

enum class MethodPreference { AUTOMATIC, SHIZUKU, ACCESSIBILITY, SETTINGS }

enum class ControlMethod { NATIVE, SHIZUKU, ACCESSIBILITY, SETTINGS }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** What the phone can tell about the other end of the cable. */
enum class LinkKind {
    /** Nothing plugged in. */
    NONE,

    /** Power from a non-USB source; no USB data session. */
    CHARGER,

    /** Power reported as USB, but no host has enumerated the phone. May be a charger. */
    USB_POWER_ONLY,

    /** A USB host (normally a computer) has enumerated the phone. */
    USB_DATA,
}

/** The port as reported right now, without waiting for it to settle. */
enum class PortState {
    /** Nothing has been read yet. */
    UNKNOWN,
    UNPLUGGED,
    POWER_ONLY,

    /** A host is talking to the phone but has not finished setting it up. */
    ENUMERATING,
    CONFIGURED,
}

enum class TetherStatus { ACTIVE, INACTIVE, UNKNOWN }

enum class ConnectionPhase {
    DISCONNECTED,
    USB_CONNECTED,
    CONNECTION_UNVERIFIED,
    WAITING_USER_CONFIRMATION,
    CHARGING_ONLY,
    CHECKING_PERMISSION,
    WAITING_FOR_USB,
    WAITING_FOR_ACCESSIBILITY,
    ENABLING_TETHERING,
    VERIFYING_TETHERING,
    RETRY_WAIT,
    TETHERING_ACTIVE,
    TETHERING_UNVERIFIED,
    DISABLING_TETHERING,
    PERMISSION_REQUIRED,
    ERROR,
}

/** Progress of a control request, reported by the executor. */
enum class ControlStep { WAITING_FOR_USB, WAITING_FOR_ACCESSIBILITY, ACTING, VERIFYING, RETRY_WAIT }

enum class ControlError {
    USB_NOT_CONNECTED,
    NOTIFICATIONS_DISABLED,
    ACCESSIBILITY_DISABLED,

    /** The permission is granted, but the system has not connected the service. */
    ACCESSIBILITY_NOT_READY,
    METHOD_UNSUPPORTED,
    SHIZUKU_UNAVAILABLE,
    SHIZUKU_COMMAND_FAILED,
    SCREEN_LOCKED,
    SWITCH_NOT_FOUND,
    SWITCH_DISABLED,

    /** The page is open, but Android withholds the switch from accessibility services. */
    SWITCH_HIDDEN,
    SETTINGS_NOT_AVAILABLE,

    /** The page was requested but never became readable, or it was left. */
    SETTINGS_NOT_READY,
    BACKGROUND_START_BLOCKED,
    MANUAL_ACTION_NEEDED,
    NOT_VERIFIED,
    TIMEOUT,
    INTERNAL,
    ;

    /** Errors the user resolves by granting something, rather than by retrying. */
    val needsPermission: Boolean
        get() = this == NOTIFICATIONS_DISABLED || this == ACCESSIBILITY_DISABLED ||
            this == SHIZUKU_UNAVAILABLE || this == BACKGROUND_START_BLOCKED
}

/** Outcome of a request to change USB tethering. */
sealed interface ControlOutcome {
    val method: ControlMethod?

    /** The requested state was read back from the system. */
    data class Verified(override val method: ControlMethod?) : ControlOutcome

    /** The action was performed, but the system state could not be confirmed. */
    data class Unverified(override val method: ControlMethod?, val reason: ControlError) : ControlOutcome

    data class Failed(
        override val method: ControlMethod?,
        val error: ControlError,
        val detail: String? = null,
    ) : ControlOutcome
}

data class AppSettings(
    val onboardingDone: Boolean = false,
    val monitoringEnabled: Boolean = false,
    val mode: OperatingMode = OperatingMode.ASK,
    val startOnBoot: Boolean = true,
    val detailedStatusNotification: Boolean = true,
    val askOncePerSession: Boolean = true,
    val askOnUsbPower: Boolean = false,
    val method: MethodPreference = MethodPreference.AUTOMATIC,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val detailedDiagnostics: Boolean = false,
)

enum class HistoryType {
    USB_CONNECTED,
    USB_DISCONNECTED,
    USER_ACCEPTED,
    USER_DECLINED,
    ENABLE_RESULT,
    DISABLE_RESULT,
}

enum class HistoryResult { VERIFIED, UNVERIFIED, FAILED }

data class HistoryEntry(
    val time: Long,
    val sessionId: Long,
    val type: HistoryType,
    val method: ControlMethod? = null,
    val result: HistoryResult? = null,
    val error: ControlError? = null,
    val detail: String? = null,
)
