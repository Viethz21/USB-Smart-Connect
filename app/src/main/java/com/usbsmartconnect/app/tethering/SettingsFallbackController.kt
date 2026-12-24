package com.usbsmartconnect.app.tethering

import com.usbsmartconnect.app.core.utils.ActivityLauncher
import com.usbsmartconnect.app.core.utils.SettingsNavigator
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod

/** Always-available last resort: opens the closest settings page so the user flips the switch. */
class SettingsFallbackController(
    private val navigator: SettingsNavigator,
    private val launcher: ActivityLauncher,
) : TetheringController {
    override val method = ControlMethod.SETTINGS

    override fun unavailableReason(): ControlError? = null

    override suspend fun setEnabled(enable: Boolean): ActionResult {
        val intent = navigator.tetheringIntent()
            ?: return ActionResult.Failed(ControlError.SETTINGS_NOT_AVAILABLE)
        if (!launcher.canLaunch) return ActionResult.Failed(ControlError.BACKGROUND_START_BLOCKED)
        return if (launcher.launch(intent)) {
            ActionResult.NeedsUser()
        } else {
            ActionResult.Failed(ControlError.SETTINGS_NOT_AVAILABLE)
        }
    }
}
