package com.usbsmartconnect.app.domain.usecase

import com.usbsmartconnect.app.core.constants.ConnectionTiming

/** Decides whether a cable seen before a gap in monitoring can be assumed to be the same connection. */
object SessionContinuity {
    /** [stoppedAt] and [now] share one clock; null means the end of the last process is unknown. */
    fun holds(stoppedAt: Long?, now: Long): Boolean =
        stoppedAt != null && now - stoppedAt in 0..ConnectionTiming.CONTINUITY_GAP
}
