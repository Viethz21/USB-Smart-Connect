package com.usbsmartconnect.app

import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.usecase.TetherSwitchFinder
import com.usbsmartconnect.app.domain.usecase.UiNode
import com.usbsmartconnect.app.tethering.AccessibilityController
import com.usbsmartconnect.app.tethering.ActionResult
import com.usbsmartconnect.app.tethering.ScreenAutomation
import java.text.Normalizer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class Node(
    override val text: String? = null,
    override val description: String? = null,
    override val resourceId: String? = null,
    override val checkable: Boolean = false,
    override var checked: Boolean = false,
    override var enabled: Boolean = true,
    override val clickable: Boolean = false,
    override val scrollable: Boolean = false,
    override val top: Int = 0,
    override val bottom: Int = 100,
    override val children: List<Node> = emptyList(),
) : UiNode {
    override val visible = true
    override var parent: UiNode? = null

    init {
        children.forEach { it.parent = this }
    }
}

private fun row(label: String, index: Int, on: Boolean = false, enabled: Boolean = true, summary: String? = null) = Node(
    clickable = true, enabled = enabled, top = index * 200, bottom = index * 200 + 200,
    children = listOfNotNull(
        Node(text = label, enabled = enabled, top = index * 200 + 40, bottom = index * 200 + 90),
        summary?.let { Node(text = it, top = index * 200 + 95, bottom = index * 200 + 150) },
        Node(checkable = true, checked = on, enabled = enabled, top = index * 200 + 60, bottom = index * 200 + 140),
    ),
)

private fun page(vararg rows: Node) = Node(children = listOf(Node(scrollable = true, children = rows.toList(), bottom = 2000)), bottom = 2000)

@OptIn(ExperimentalCoroutinesApi::class)
class AutomationTest {
    @Test
    fun `finds the usb row among others in both languages`() {
        val labels = listOf(
            "Chia sẻ kết nối qua USB", "Chia sẻ kết nối USB", "Chia sẻ mạng qua USB",
            "USB tethering", "USB Internet sharing", "USB network sharing",
        )
        for (label in labels) {
            val usb = row(label, 1, summary = "Chia sẻ kết nối Internet của điện thoại qua USB")
            val found = TetherSwitchFinder.findSwitch(page(row("Điểm phát sóng cá nhân", 0), usb, row("Bluetooth", 2)))
            assertSame(label, usb, found?.clickTarget)
        }
    }

    @Test
    fun `decomposed vietnamese text matches`() {
        val label = Normalizer.normalize("CHIA SẺ KẾT NỐI QUA USB", Normalizer.Form.NFD)
        assertNotNull(TetherSwitchFinder.findSwitch(page(row(label, 0), row("Bluetooth", 1))))
    }

    @Test
    fun `flat list pairs label and switch by row`() {
        val usb = Node(checkable = true, clickable = true, top = 200, bottom = 260)
        val other = Node(checkable = true, clickable = true, top = 0, bottom = 60)
        val root = Node(
            bottom = 2000,
            children = listOf(
                Node(text = "Bluetooth tethering", top = 0, bottom = 60), other,
                Node(text = "USB tethering", top = 200, bottom = 260), usb,
            ),
        )
        assertSame(usb, TetherSwitchFinder.findSwitch(root)?.toggle)
    }

    @Test
    fun `never picks an unrelated switch`() {
        assertNull(TetherSwitchFinder.findSwitch(page(row("Bluetooth tethering", 0), row("USB debugging", 1))))
        val lone = page(
            Node(text = "USB tethering", clickable = true, top = 0, bottom = 60),
            Node(checkable = true, clickable = true, top = 900, bottom = 960),
        )
        assertNull(TetherSwitchFinder.findSwitch(lone))
    }

    private inner class FakeScreen(private val scope: TestScope, var root: Node?) : ScreenAutomation {
        var clicks = 0
        var onClick: (UiNode) -> Unit = {}
        var active = false
        override fun beginSession() { active = true }
        override fun endSession() { active = false }
        override suspend fun root(packages: Set<String>): UiNode? = root
        override fun click(node: UiNode): Boolean {
            clicks++
            onClick(node)
            return true
        }
        override fun scrollForward(node: UiNode) = false
        var backs = 0
        override fun goBack() { backs++ }
        override suspend fun awaitChange(maxMillis: Long) = delay(maxMillis)

        var locked = false
        var cable = true
        val service = MutableStateFlow<ScreenAutomation?>(this)
        fun controller() = AccessibilityController(
            automation = service,
            permissionGranted = { true },
            cablePresent = { cable },
            openPage = { true },
            packages = { setOf("com.android.settings") },
            isLocked = { locked },
            clock = { scope.currentTime },
        )
    }

    private fun toggle(node: UiNode) {
        (node.children.last() as Node).run { checked = !checked }
    }

    @Test
    fun `turns the switch on with one tap`() = runTest {
        val screen = FakeScreen(this, page(row("USB tethering", 0), row("Bluetooth", 1))).apply { onClick = ::toggle }
        assertEquals(ActionResult.Done(true), screen.controller().setEnabled(true))
        assertEquals(1, screen.clicks)
        assertFalse(screen.active)
    }

    @Test
    fun `leaves a switch that is already on alone`() = runTest {
        val screen = FakeScreen(this, page(row("USB tethering", 0, on = true)))
        assertEquals(ActionResult.Done(true), screen.controller().setEnabled(true))
        assertEquals(0, screen.clicks)
    }

    @Test
    fun `does not tap twice when the switch does not react`() = runTest {
        val screen = FakeScreen(this, page(row("USB tethering", 0)))
        assertEquals(ControlError.NOT_VERIFIED, (screen.controller().setEnabled(true) as ActionResult.Failed).error)
        assertEquals(1, screen.clicks)
    }

    @Test
    fun `an unresponsive switch and a grey switch may be retried`() = runTest {
        val stuck = FakeScreen(this, page(row("USB tethering", 0))).controller().setEnabled(true) as ActionResult.Failed
        assertTrue(stuck.transient && stuck.acted)
        val grey = FakeScreen(this, page(row("USB tethering", 0, enabled = false)))
        val failed = grey.controller().setEnabled(true) as ActionResult.Failed
        assertTrue(failed.transient && !failed.acted)
    }

    @Test
    fun `a page that never opens is transient, one the user left is not`() = runTest {
        val never = FakeScreen(this, null).controller().setEnabled(true) as ActionResult.Failed
        assertEquals(ControlError.SETTINGS_NOT_READY, never.error)
        assertTrue(never.transient)
        val left = FakeScreen(this, page(row("USB tethering", 0, enabled = false)))
        backgroundScope.launch {
            delay(1_000)
            left.root = null
        }
        val result = left.controller().setEnabled(true) as ActionResult.Failed
        assertEquals(ControlError.SETTINGS_NOT_READY, result.error)
        assertFalse(result.transient)
    }

    @Test
    fun `waits for a service that is still connecting`() = runTest {
        val screen = FakeScreen(this, page(row("USB tethering", 0)))
        screen.service.value = null
        val controller = screen.controller()
        assertEquals(ControlError.ACCESSIBILITY_NOT_READY, controller.unavailableReason())
        backgroundScope.launch {
            delay(1_500)
            screen.service.value = screen
        }
        assertNull(controller.awaitAvailable())
        screen.service.value = null
        assertEquals(ControlError.ACCESSIBILITY_NOT_READY, controller.awaitAvailable())
    }

    @Test
    fun `a service that disconnects midway stops the automation`() = runTest {
        val screen = FakeScreen(this, page(row("Wi-Fi hotspot", 0)))
        backgroundScope.launch {
            delay(1_000)
            screen.service.value = null
        }
        assertEquals(ControlError.ACCESSIBILITY_NOT_READY, (screen.controller().setEnabled(true) as ActionResult.Failed).error)
    }

    @Test
    fun `never taps while the cable is out`() = runTest {
        val screen = FakeScreen(this, page(row("USB tethering", 0))).apply { cable = false }
        screen.controller().setEnabled(true)
        assertEquals(0, screen.clicks)
    }

    /** Android 14+ withholds the USB row; the page must stay open for the user. */
    @Test
    fun `hands over when the system hides the row`() = runTest {
        val screen = FakeScreen(this, page(row("Wi-Fi hotspot", 0), row("Bluetooth tethering", 1)))
        assertEquals(ActionResult.NeedsUser(ControlError.SWITCH_HIDDEN), screen.controller().setEnabled(true))
        assertEquals(0, screen.clicks)
        assertEquals(0, screen.backs)
    }

    @Test
    fun `reports disabled and missing switches`() = runTest {
        val disabled = FakeScreen(this, page(row("USB tethering", 0, enabled = false)))
        assertEquals(ControlError.SWITCH_DISABLED, (disabled.controller().setEnabled(true) as ActionResult.Failed).error)
        assertEquals(0, disabled.clicks)
        val missing = FakeScreen(this, page(row("Bluetooth", 0)))
        assertEquals(ControlError.SWITCH_NOT_FOUND, (missing.controller().setEnabled(true) as ActionResult.Failed).error)
        assertEquals(0, missing.clicks)
    }

    @Test
    fun `follows the entry to the tethering page`() = runTest {
        val entry = Node(clickable = true, children = listOf(Node(text = "Chia sẻ kết nối")))
        val screen = FakeScreen(this, page(entry))
        screen.onClick = { if (it === entry) screen.root = page(row("Chia sẻ kết nối qua USB", 0)) else toggle(it) }
        assertEquals(ActionResult.Done(true), screen.controller().setEnabled(true))
        assertEquals(2, screen.clicks)
    }

    /** Observed on Android 14: the USB row is added after the page is already showing. */
    @Test
    fun `waits for a row that appears late`() = runTest {
        val screen = FakeScreen(this, page(row("Wi-Fi hotspot", 0), row("Bluetooth tethering", 1)))
        screen.onClick = ::toggle
        backgroundScope.launch {
            delay(1_800)
            screen.root = page(row("Wi-Fi hotspot", 0), row("USB tethering", 1), row("Bluetooth tethering", 2))
        }
        assertEquals(ActionResult.Done(true), screen.controller().setEnabled(true))
        assertEquals(1, screen.clicks)
    }

    /** Observed on Android 14 after entering the PIN. */
    @Test
    fun `waits for the keyguard to finish going away`() = runTest {
        val screen = FakeScreen(this, page(row("USB tethering", 0))).apply { locked = true }
        screen.onClick = ::toggle
        backgroundScope.launch {
            delay(700)
            screen.locked = false
        }
        assertEquals(ActionResult.Done(true), screen.controller().setEnabled(true))
    }

    @Test
    fun `never acts on the lock screen`() = runTest {
        val screen = FakeScreen(this, page(row("USB tethering", 0))).apply { locked = true }
        assertEquals(ControlError.SCREEN_LOCKED, (screen.controller().setEnabled(true) as ActionResult.Failed).error)
        assertEquals(0, screen.clicks)
        assertTrue(!screen.active)
    }
}
