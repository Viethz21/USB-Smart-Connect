package com.usbsmartconnect.app.tethering

import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod

sealed interface ActionResult {
    /** The action ran. [switchState] is the state read from the system switch, if one was seen. */
    data class Done(val switchState: Boolean? = null) : ActionResult

    /** A settings page is open and the user has to flip the switch. */
    data class NeedsUser(val reason: ControlError = ControlError.MANUAL_ACTION_NEEDED) : ActionResult

    /**
     * The method ran and failed. [final] stops the search for another method, [transient] means the
     * same method may work shortly, and [acted] means it already tried to change the state.
     */
    data class Failed(
        val error: ControlError,
        val detail: String? = null,
        val final: Boolean = false,
        val transient: Boolean = false,
        val acted: Boolean = false,
    ) : ActionResult
}

interface TetheringController {
    val method: ControlMethod

    /** Null when the method is ready, otherwise the reason it is not. */
    fun unavailableReason(): ControlError?

    /** Like [unavailableReason], but gives a method that is still starting a bounded time to finish. */
    suspend fun awaitAvailable(): ControlError? = unavailableReason()

    suspend fun setEnabled(enable: Boolean): ActionResult
}
