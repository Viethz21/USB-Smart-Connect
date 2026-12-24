package com.usbsmartconnect.app

import com.usbsmartconnect.app.data.local.HistoryStore
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.HistoryEntry
import com.usbsmartconnect.app.domain.model.HistoryResult
import com.usbsmartconnect.app.domain.model.HistoryType
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.MethodPreference
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.usecase.ChooseMethods
import com.usbsmartconnect.app.domain.usecase.ClassifyLink
import com.usbsmartconnect.app.domain.usecase.ReadTetherStatus
import com.usbsmartconnect.app.domain.usecase.UsbSnapshot
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UseCasesTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `link classification`() {
        assertEquals(LinkKind.NONE, ClassifyLink(UsbSnapshot()))
        assertEquals(LinkKind.CHARGER, ClassifyLink(UsbSnapshot(pluggedOther = true, dataConnected = false)))
        assertEquals(LinkKind.USB_POWER_ONLY, ClassifyLink(UsbSnapshot(pluggedUsb = true, dataConnected = false)))
        assertEquals(LinkKind.USB_POWER_ONLY, ClassifyLink(UsbSnapshot(pluggedUsb = true, dataConnected = null)))
        assertEquals(LinkKind.USB_DATA, ClassifyLink(UsbSnapshot(pluggedOther = true, dataConnected = true)))
    }

    @Test
    fun `tether status is active only with a usb interface`() {
        assertEquals(TetherStatus.UNKNOWN, ReadTetherStatus(UsbSnapshot()))
        assertEquals(TetherStatus.ACTIVE, ReadTetherStatus(UsbSnapshot(tetheredInterfaces = listOf("rndis0"))))
        assertEquals(TetherStatus.ACTIVE, ReadTetherStatus(UsbSnapshot(tetheredInterfaces = listOf("ncm0"))))
        // A Wi-Fi hotspot is not USB sharing.
        assertEquals(TetherStatus.INACTIVE, ReadTetherStatus(UsbSnapshot(tetheredInterfaces = listOf("wlan1"))))
        assertEquals(TetherStatus.UNKNOWN, ReadTetherStatus(UsbSnapshot(tetherFunction = true, tetheredInterfaces = emptyList())))
        assertEquals(TetherStatus.INACTIVE, ReadTetherStatus(UsbSnapshot(tetherFunction = false)))
    }

    @Test
    fun `every preference ends with the settings fallback`() {
        MethodPreference.entries.forEach { assertEquals(ControlMethod.SETTINGS, ChooseMethods(it).last()) }
    }

    @Test
    fun `history survives reload, is capped and tolerates damage`() = runTest {
        val file = File(folder.root, "history")
        val io = StandardTestDispatcher(testScheduler)
        val store = HistoryStore(file, backgroundScope, io)
        val entry = HistoryEntry(
            5, 2, HistoryType.ENABLE_RESULT, ControlMethod.ACCESSIBILITY, HistoryResult.FAILED,
            ControlError.TIMEOUT, "chi tiết \"x\"",
        )
        repeat(HistoryStore.MAX_ENTRIES + 5) { store.add(entry.copy(time = it.toLong())) }
        file.appendText("\n{broken\n{\"time\":1,\"session\":1,\"type\":\"GONE\"}")
        val reloaded = HistoryStore(file, backgroundScope, io)
        reloaded.add(entry)
        assertEquals(HistoryStore.MAX_ENTRIES, reloaded.entries.value.size)
        assertEquals(entry, reloaded.entries.value.first())
        assertEquals(HistoryStore.MAX_ENTRIES + 4L, reloaded.entries.value[1].time)
        reloaded.clear()
        assertEquals("", file.readText())
        assertNull(HistoryStore.decode("nope"))
    }
}
