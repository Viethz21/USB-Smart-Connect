package com.usbsmartconnect.app.data.local

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TetheringInterface
import android.net.TetheringManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.usbsmartconnect.app.data.repository.UsbSource
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.usecase.ClassifyLink
import com.usbsmartconnect.app.domain.usecase.ReadTetherStatus
import com.usbsmartconnect.app.domain.usecase.UsbSnapshot
import com.usbsmartconnect.app.receiver.UsbConnectionReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Event-driven view of the USB port. Receivers are registered only while someone holds the monitor
 * (the foreground service, a visible screen, the tile), and nothing is polled.
 */
class UsbConnectionMonitor(
    private val context: Context,
    scope: CoroutineScope,
    private val onUnlocked: () -> Unit,
) : UsbSource {
    private val holders = mutableSetOf<Any>()
    private val snapshot = MutableStateFlow<UsbSnapshot?>(null)
    private val _link = MutableStateFlow<LinkKind?>(null)

    override val link: StateFlow<LinkKind?> = _link.asStateFlow()
    override val tether: StateFlow<TetherStatus> = snapshot
        .map { it?.let(ReadTetherStatus::invoke) ?: TetherStatus.UNKNOWN }
        .stateIn(scope, SharingStarted.Eagerly, TetherStatus.UNKNOWN)

    /** Whether the USB port currently exposes a network function (RNDIS or NCM). */
    val tetherFunction: Boolean? get() = snapshot.value?.tetherFunction

    private val usbReceiver = UsbConnectionReceiver { change -> snapshot.update { change(it ?: UsbSnapshot()) } }
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) onUnlocked()
        }
    }
    private var interfaceCallback: Any? = null

    init {
        scope.launch {
            // collectLatest restarts the delay on every change, which debounces a flapping cable.
            snapshot.filterNotNull().map(ClassifyLink::invoke).distinctUntilChanged().collectLatest { kind ->
                if (kind != _link.value) {
                    delay(ClassifyLink.settleMillis(kind))
                    _link.value = kind
                }
            }
        }
    }

    @Synchronized
    fun acquire(holder: Any) {
        if (!holders.add(holder) || holders.size > 1) return
        usbReceiver.register(context)
        ContextCompat.registerReceiver(
            context,
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) registerInterfaceCallback()
    }

    @Synchronized
    fun release(holder: Any) {
        if (!holders.remove(holder) || holders.isNotEmpty()) return
        context.unregisterReceiver(usbReceiver)
        context.unregisterReceiver(unlockReceiver)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) unregisterInterfaceCallback()
    }

    /** Android 16 added a public way to observe tethered interfaces; prefer it when present. */
    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private fun registerInterfaceCallback() {
        val manager = context.getSystemService(TetheringManager::class.java) ?: return
        val callback = object : TetheringManager.TetheringEventCallback {
            override fun onTetheredInterfacesChanged(interfaces: Set<TetheringInterface>) {
                val names = interfaces.map { it.`interface` }
                snapshot.update { (it ?: UsbSnapshot()).copy(tetheredInterfaces = names) }
            }
        }
        try {
            manager.registerTetheringEventCallback(context.mainExecutor, callback)
            interfaceCallback = callback
        } catch (_: RuntimeException) {
            // The broadcast still provides the same information.
        }
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private fun unregisterInterfaceCallback() {
        val callback = interfaceCallback as? TetheringManager.TetheringEventCallback ?: return
        interfaceCallback = null
        context.getSystemService(TetheringManager::class.java)?.unregisterTetheringEventCallback(callback)
    }
}
