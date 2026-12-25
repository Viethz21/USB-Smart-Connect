package com.usbsmartconnect.app.core.constants

object IntentActions {
    private const val PREFIX = "com.usbsmartconnect.app.action."
    const val ACCEPT = PREFIX + "ACCEPT"
    const val DECLINE = PREFIX + "DECLINE"
    const val DISMISS = PREFIX + "DISMISS"
    const val TOGGLE = PREFIX + "TOGGLE"
    const val RETRY = PREFIX + "RETRY"
    const val STOP_MONITORING = PREFIX + "STOP_MONITORING"
    const val EXTRA_SESSION = "session"
}

object NotificationIds {
    const val MONITOR = 1
    const val PROMPT = 2
    const val RESULT = 3
}
