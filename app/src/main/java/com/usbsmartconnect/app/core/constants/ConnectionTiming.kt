package com.usbsmartconnect.app.core.constants

/**
 * Every timing value of the connection flow, in milliseconds. These are engineering estimates that
 * still need tuning with traces from real devices; none of them replaces a readiness check.
 */
object ConnectionTiming {
    /**
     * How long the USB port must stay unchanged before the user is asked or sharing is turned on.
     * Sharing right after plugging in fails, because the phone and the computer are still setting
     * the connection up.
     */
    const val USB_STEADY = 5_000L
    const val SETTLE_NONE = 1_000L

    /** The battery broadcast can lag behind plug events, so the port is re-read this long after one. */
    val RECHECK_AFTER_PLUG = listOf(500L, 1_500L)

    /** A longer gap in monitoring could hide an unplug and replug. */
    const val CONTINUITY_GAP = 5_000L

    // One authorized operation: at most this many activation attempts within one deadline.
    const val OPERATION_DEADLINE = 20_000L
    const val MAX_ATTEMPTS = 3
    val RETRY_DELAYS = listOf(500L, 1_000L)

    // Bounded waits for readiness signals.
    const val USB_READY = USB_STEADY + 2_000L
    const val ACCESSIBILITY_READY = 3_000L

    // Verification.
    const val VERIFY = 8_000L

    /** The system still reports the old state this long after the action: it had no effect. */
    const val NO_EFFECT = 3_000L
}
