package com.usbsmartconnect.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.usbsmartconnect.app.UsbSmartConnectApp
import com.usbsmartconnect.app.domain.usecase.UiNode
import com.usbsmartconnect.app.tethering.ScreenAutomation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Flips the USB tethering switch after the user asked for it. Outside such a request it subscribes
 * to no events and reads no window content.
 */
class UsbAccessibilityService : AccessibilityService(), ScreenAutomation {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val container by lazy { UsbSmartConnectApp.container(this) }

    override fun onServiceConnected() {
        listen(false)
        container.launcher.accessibilityService = this
        _connected.value = this
        container.diagnostics.trace("ACCESSIBILITY_CONNECTED", 0, 0, "")
        container.monitor.reconcile()
        scope.launch {
            // The system keeps this service bound, so it also covers for the monitor service when
            // the device kills or refuses to restart it.
            container.settings.settings.map { it.monitoringEnabled }.distinctUntilChanged().collect { enabled ->
                if (enabled) {
                    container.monitor.acquire(this@UsbAccessibilityService)
                    if (!UsbMonitorService.isRunning.value) UsbMonitorService.start(applicationContext)
                } else {
                    container.monitor.release(this@UsbAccessibilityService)
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        changes.trySend(Unit)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        detach()
        super.onDestroy()
    }

    private fun detach() {
        scope.cancel()
        container.monitor.release(this)
        if (_connected.compareAndSet(this, null)) {
            container.diagnostics.trace("ACCESSIBILITY_DISCONNECTED", 0, 0, "")
        }
        if (container.launcher.accessibilityService === this) container.launcher.accessibilityService = null
    }

    override fun beginSession() = listen(true)

    override fun endSession() = listen(false)

    private fun listen(active: Boolean) {
        val info = serviceInfo ?: return
        info.eventTypes = if (active) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        } else {
            0
        }
        serviceInfo = info
    }

    override suspend fun root(packages: Set<String>): UiNode? = withContext(Dispatchers.Default) {
        // The framework caches nodes and can miss changes to a page that is still loading.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clearCache()
        rootInActiveWindow?.also(::refreshIfCached)?.takeIf { it.packageName?.toString() in packages }?.let(::AccessibilityUiNode)
    }

    override fun click(node: UiNode): Boolean =
        (node as AccessibilityUiNode).info.performAction(AccessibilityNodeInfo.ACTION_CLICK)

    override fun scrollForward(node: UiNode): Boolean =
        (node as AccessibilityUiNode).info.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)

    override fun goBack() {
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    override suspend fun awaitChange(maxMillis: Long) {
        withTimeoutOrNull(maxMillis) { changes.receive() }
        // Let a burst of content changes settle instead of scanning the tree for each one.
        delay(100)
    }

    companion object {
        private val _connected = MutableStateFlow<UsbAccessibilityService?>(null)

        /** The service while the system has it connected, which can lag behind the granted permission. */
        val connected: StateFlow<UsbAccessibilityService?> = _connected.asStateFlow()
    }
}

/** Reads lazily: every child or parent lookup is a call into the inspected app. */
class AccessibilityUiNode(val info: AccessibilityNodeInfo) : UiNode {
    override val text get() = info.text?.toString()
    override val description get() = info.contentDescription?.toString()
    override val resourceId get() = info.viewIdResourceName
    override val checkable get() = info.isCheckable

    @Suppress("DEPRECATION") // Its replacement needs API 36; switches have no partial state.
    override val checked get() = info.isChecked
    override val enabled get() = info.isEnabled
    override val clickable get() = info.isClickable
    override val scrollable get() = info.isScrollable
    override val visible get() = info.isVisibleToUser
    private val bounds by lazy(LazyThreadSafetyMode.NONE) { Rect().also(info::getBoundsInScreen) }
    override val top get() = bounds.top
    override val bottom get() = bounds.bottom
    override val parent get() = info.parent?.let(::AccessibilityUiNode)
    override val children by lazy(LazyThreadSafetyMode.NONE) {
        (0 until info.childCount).mapNotNull { index -> info.getChild(index)?.also(::refreshIfCached)?.let(::AccessibilityUiNode) }
    }
}

/** Before Android 13 the cache cannot be cleared as a whole, so nodes are re-read one by one. */
private fun refreshIfCached(node: AccessibilityNodeInfo) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) node.refresh()
}
