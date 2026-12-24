package com.usbsmartconnect.app

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import com.usbsmartconnect.app.core.permissions.PermissionChecker
import com.usbsmartconnect.app.core.utils.ActivityLauncher
import com.usbsmartconnect.app.core.utils.SettingsNavigator
import com.usbsmartconnect.app.data.local.DataStoreSessionStore
import com.usbsmartconnect.app.data.local.DataStoreSettingsRepository
import com.usbsmartconnect.app.data.local.HistoryStore
import com.usbsmartconnect.app.data.local.UsbConnectionMonitor
import com.usbsmartconnect.app.data.repository.ConnectionCoordinator
import com.usbsmartconnect.app.data.repository.HistoryRepository
import com.usbsmartconnect.app.data.repository.SettingsRepository
import com.usbsmartconnect.app.domain.statemachine.MachineEvent
import com.usbsmartconnect.app.notification.AppNotifier
import com.usbsmartconnect.app.service.UsbAccessibilityService
import com.usbsmartconnect.app.tethering.AccessibilityController
import com.usbsmartconnect.app.tethering.NativeTetheringController
import com.usbsmartconnect.app.tethering.SettingsFallbackController
import com.usbsmartconnect.app.tethering.ShizukuController
import com.usbsmartconnect.app.tethering.TetheringExecutor
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class UsbSmartConnectApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        registerActivityLifecycleCallbacks(container.launcher)
        container.notifier.createChannels()
        container.coordinator.start()
    }

    companion object {
        fun container(context: Context): AppContainer =
            (context.applicationContext as UsbSmartConnectApp).container
    }
}

/** Manual dependency wiring; the graph is small enough not to need a framework. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val keyguard = app.getSystemService(KeyguardManager::class.java)

    val settings: SettingsRepository = DataStoreSettingsRepository(app)
    val history: HistoryRepository = HistoryStore(File(app.filesDir, "history.jsonl"), scope, Dispatchers.IO)
    val navigator = SettingsNavigator(app)
    val launcher = ActivityLauncher()
    val monitor: UsbConnectionMonitor =
        UsbConnectionMonitor(app, scope) { coordinator.send(MachineEvent.Unlocked) }
    val shizuku = ShizukuController(app, monitor)
    val permissions = PermissionChecker(app, shizuku)
    val notifier = AppNotifier(
        appContext = app,
        navigator = navigator,
        canPrompt = permissions::canPrompt,
        hasInternet = { permissions.read().internet },
    )
    private val executor = TetheringExecutor(
        controllers = listOf(
            NativeTetheringController(app),
            shizuku,
            AccessibilityController(
                automation = { UsbAccessibilityService.instance },
                navigator = navigator,
                launcher = launcher,
                isLocked = keyguard::isKeyguardLocked,
                clock = SystemClock::elapsedRealtime,
            ),
            SettingsFallbackController(navigator, launcher),
        ),
        usb = monitor,
        settings = settings,
    )
    val coordinator: ConnectionCoordinator = ConnectionCoordinator(
        scope = scope,
        usb = monitor,
        settings = settings,
        notifier = notifier,
        executor = executor,
        history = history,
        sessions = DataStoreSessionStore(app),
        isLocked = keyguard::isKeyguardLocked,
    )
}
