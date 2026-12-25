package com.usbsmartconnect.app.tethering

import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.core.utils.ActivityLauncher
import com.usbsmartconnect.app.core.utils.SettingsNavigator
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.usecase.TetherSwitchFinder
import com.usbsmartconnect.app.domain.usecase.UiNode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** What the automation needs from the accessibility service. */
interface ScreenAutomation {
    /** Receives window events only between these two calls. */
    fun beginSession()
    fun endSession()

    /** Root of the active window, or null when it does not belong to one of [packages]. */
    suspend fun root(packages: Set<String>): UiNode?
    fun click(node: UiNode): Boolean
    fun scrollForward(node: UiNode): Boolean
    fun goBack()

    /** Suspends until the screen changes or [maxMillis] pass. */
    suspend fun awaitChange(maxMillis: Long)
}

/** Opens the tethering page and flips the USB switch on the user's behalf, at most once per attempt. */
class AccessibilityController(
    private val automation: StateFlow<ScreenAutomation?>,
    private val permissionGranted: () -> Boolean,
    private val cablePresent: () -> Boolean,
    private val openPage: () -> Boolean,
    private val packages: () -> Set<String>,
    private val isLocked: () -> Boolean,
    private val clock: () -> Long,
) : TetheringController {

    constructor(
        automation: StateFlow<ScreenAutomation?>,
        permissionGranted: () -> Boolean,
        cablePresent: () -> Boolean,
        navigator: SettingsNavigator,
        launcher: ActivityLauncher,
        isLocked: () -> Boolean,
        clock: () -> Long,
    ) : this(
        automation = automation,
        permissionGranted = permissionGranted,
        cablePresent = cablePresent,
        openPage = { navigator.tetheringIntent()?.let(launcher::launch) ?: false },
        packages = navigator::settingsPackages,
        isLocked = isLocked,
        clock = clock,
    )

    override val method = ControlMethod.ACCESSIBILITY

    /** A granted permission is not enough: after a process start the service still has to connect. */
    override fun unavailableReason(): ControlError? = when {
        automation.value != null -> null
        permissionGranted() -> ControlError.ACCESSIBILITY_NOT_READY
        else -> ControlError.ACCESSIBILITY_DISABLED
    }

    override suspend fun awaitAvailable(): ControlError? {
        if (unavailableReason() == ControlError.ACCESSIBILITY_NOT_READY) {
            withTimeoutOrNull(ConnectionTiming.ACCESSIBILITY_READY) { automation.first { it != null } }
        }
        return unavailableReason()
    }

    override suspend fun setEnabled(enable: Boolean): ActionResult {
        val screen = automation.value ?: return ActionResult.Failed(ControlError.ACCESSIBILITY_NOT_READY, transient = true)
        // "Yes" on the lock screen runs right after the PIN, while the keyguard is still going away.
        val unlocked = withTimeoutOrNull(UNLOCK_MS) {
            while (isLocked()) delay(100)
            true
        }
        if (unlocked == null) return ActionResult.Failed(ControlError.SCREEN_LOCKED, final = true)
        val allowed = packages()
        screen.beginSession()
        try {
            if (!openPage()) return ActionResult.Failed(ControlError.SETTINGS_NOT_AVAILABLE)
            return Session(screen, allowed, enable).run()
        } finally {
            screen.endSession()
        }
    }

    private inner class Session(
        private val screen: ScreenAutomation,
        private val allowed: Set<String>,
        private val enable: Boolean,
    ) {
        private val deadline = clock() + SESSION_MS
        private var hops = 0
        private var scrolls = 0
        private var clickedAt: Long? = null
        private var agreedSince: Long? = null
        private var disabledSince: Long? = null
        private var missingSince: Long? = null
        private val openedAt = clock()
        private var pageSeen = false
        private var lostSince: Long? = null

        suspend fun run(): ActionResult {
            while (clock() < deadline) {
                if (isLocked()) return ActionResult.Failed(ControlError.SCREEN_LOCKED, final = true)
                val root = screen.root(allowed)
                if (automation.value !== screen) {
                    return ActionResult.Failed(
                        ControlError.ACCESSIBILITY_NOT_READY, "service disconnected", transient = true, acted = clickedAt != null,
                    )
                }
                if (root != null) {
                    pageSeen = true
                    lostSince = null
                    step(root)?.let { return it }
                } else {
                    onNoPage()?.let { return it }
                }
                screen.awaitChange(POLL_MS)
            }
            val error = when {
                clickedAt != null -> ControlError.NOT_VERIFIED
                disabledSince != null -> ControlError.SWITCH_DISABLED
                else -> ControlError.SWITCH_NOT_FOUND
            }
            return ActionResult.Failed(
                error, "deadline, hops=$hops, scrolls=$scrolls", final = true, acted = clickedAt != null,
            )
        }

        /** Another window is in front: the page is still loading, a system dialog covers it, or the user left. */
        private fun onNoPage(): ActionResult? {
            val now = clock()
            val since = lostSince ?: now.also { lostSince = it }
            return when {
                !pageSeen && now - openedAt > PAGE_MS ->
                    ActionResult.Failed(ControlError.SETTINGS_NOT_READY, "page never appeared", transient = true)
                // Reopening a page the user has left would be intrusive, so this one is not retried.
                pageSeen && now - since > PAGE_MS -> ActionResult.Failed(
                    ControlError.SETTINGS_NOT_READY, "page was left", final = true, acted = clickedAt != null,
                )
                else -> null
            }
        }

        private suspend fun step(root: UiNode): ActionResult? {
            val now = clock()
            val switch = TetherSwitchFinder.findSwitch(root) ?: return onMissing(root, now)
            missingSince = null

            if (switch.checked == enable) {
                disabledSince = null
                val since = agreedSince ?: now.also { agreedSince = it }
                // The switch can flip back when the system rejects the change.
                if (now - since < STABLE_MS) return null
                repeat(hops + 1) {
                    if (screen.root(allowed) != null) screen.goBack()
                    delay(BACK_MS)
                }
                return ActionResult.Done(switchState = enable)
            }
            agreedSince = null

            clickedAt?.let { clicked ->
                // One tap per attempt: only the executor can tell whether another one is safe.
                return if (now - clicked > APPLY_MS) {
                    ActionResult.Failed(
                        ControlError.NOT_VERIFIED, "switch did not change", final = true, transient = true, acted = true,
                    )
                } else {
                    null
                }
            }
            if (!switch.enabled) {
                val since = disabledSince ?: now.also { disabledSince = it }
                return if (now - since > DISABLED_MS) {
                    // The switch stays grey until Android has finished setting up the USB connection.
                    ActionResult.Failed(ControlError.SWITCH_DISABLED, final = true, transient = true)
                } else {
                    null
                }
            }
            disabledSince = null
            if (!cablePresent()) return null
            if (screen.click(switch.clickTarget)) clickedAt = now
            return null
        }

        /**
         * The page can appear before its USB row, which Android adds once the tethering service has
         * reported its interfaces. So navigate carefully, and keep watching before giving up.
         */
        private fun onMissing(root: UiNode, now: Long): ActionResult? {
            agreedSince = null
            val since = missingSince ?: now.also { missingSince = it }
            val waited = now - since
            if (clickedAt != null || waited < HOP_AFTER_MS) return null
            if (TetherSwitchFinder.isTetheringPage(root)) {
                // Since Android 14, Settings marks the USB row as sensitive and Android hides it from
                // services that are not assistive tools. That protection is respected: the page stays
                // open and the user flips the switch.
                return if (waited < HIDDEN_AFTER_MS) {
                    null
                } else {
                    ActionResult.NeedsUser(ControlError.SWITCH_HIDDEN)
                }
            }
            if (hops < MAX_HOPS) {
                val entry = TetherSwitchFinder.findPageEntry(root)
                if (entry != null && screen.click(entry)) {
                    hops++
                    scrolls = 0
                    missingSince = null
                    return null
                }
            }
            if (waited >= SCROLL_AFTER_MS && scrolls < MAX_SCROLLS) {
                val list = TetherSwitchFinder.findScrollable(root)
                if (list != null && screen.scrollForward(list)) {
                    scrolls++
                    return null
                }
            }
            if (waited < GIVE_UP_MS) return null
            return ActionResult.Failed(ControlError.SWITCH_NOT_FOUND, "hops=$hops, scrolls=$scrolls", final = true)
        }
    }

    private companion object {
        const val UNLOCK_MS = 3_000L
        const val SESSION_MS = 25_000L
        const val PAGE_MS = 4_000L
        const val POLL_MS = 400L
        const val STABLE_MS = 1_000L
        const val APPLY_MS = 4_000L
        const val DISABLED_MS = 4_000L
        const val HOP_AFTER_MS = 1_200L
        const val SCROLL_AFTER_MS = 3_000L
        const val HIDDEN_AFTER_MS = 2_500L
        const val GIVE_UP_MS = 8_000L
        const val BACK_MS = 250L
        const val MAX_HOPS = 2
        const val MAX_SCROLLS = 6
    }
}
