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
import com.usbsmartconnect.app.core.constants.ConnectionTiming
import com.usbsmartconnect.app.data.diagnostics.Tracer
import com.usbsmartconnect.app.data.repository.UsbSource
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.PortState
import com.usbsmartconnect.app.domain.model.TetherStatus
import com.usbsmartconnect.app.domain.usecase.ClassifyLink
import com.usbsmartconnect.app.domain.usecase.LinkSettler
import com.usbsmartconnect.app.domain.usecase.ReadPortState
import com.usbsmartconnect.app.domain.usecase.ReadTetherStatus
import com.usbsmartconnect.app.domain.usecase.SessionContinuity
import com.usbsmartconnect.app.domain.usecase.UsbSnapshot
import com.usbsmartconnect.app.domain.usecase.steady
import com.usbsmartconnect.app.receiver.UsbConnectionReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val tracer: Tracer,
    private val onGap: () -> Unit,
    private val onUnlocked: () -> Unit,
) : UsbSource {
    private val holders = mutableSetOf<Any>()
    private val snapshot = MutableStateFlow<UsbSnapshot?>(null)
    private val settler = LinkSettler(
        scope,
        snapshot.filterNotNull().map { ClassifyLink(it) to ReadPortState(it) },
    )

    override val link: StateFlow<LinkKind?> = settler.link
    override val tether: StateFlow<TetherStatus> = snapshot
        .map { it?.let(ReadTetherStatus::invoke) ?: TetherStatus.UNKNOWN }
        .stateIn(scope, SharingStarted.Eagerly, TetherStatus.UNKNOWN)

    override val port: StateFlow<PortState> = snapshot
        .map { it?.let(ReadPortState::invoke) ?: PortState.UNKNOWN }
        .stateIn(scope, SharingStarted.Eagerly, PortState.UNKNOWN)

    override val steady: StateFlow<Boolean> = port.steady().stateIn(scope, SharingStarted.Eagerly, false)

    /** Whether the USB port currently exposes a network function (RNDIS or NCM). */
    val tetherFunction: Boolean? get() = snapshot.value?.tetherFunction

    private val usbReceiver = UsbConnectionReceiver(::recheckSoon) { change ->
        snapshot.update { change(it ?: UsbSnapshot()) }
    }
    private var recheck: Job? = null
    private var releasedAt: Long? = null
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) onUnlocked()
        }
    }
    private var interfaceCallback: Any? = null

    init {
        scope.launch { snapshot.filterNotNull().collect { tracer.trace("USB_SNAPSHOT", 0, 0, it.toString()) } }
    }

    @Synchronized
    fun acquire(holder: Any) {
        if (!holders.add(holder) || holders.size > 1) return
        // While nobody was watching, the cable may have been unplugged and plugged in again.
        val gap = releasedAt?.let { !SessionContinuity.holds(it, clock()) } ?: false
        if (gap) {
            onGap()
            settler.restart()
        }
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
        releasedAt = clock()
        recheck?.cancel()
        context.unregisterReceiver(usbReceiver)
        context.unregisterReceiver(unlockReceiver)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) unregisterInterfaceCallback()
    }

    override fun reconcile() = usbReceiver.refresh(context)

    private fun recheckSoon() {
        recheck?.cancel()
        recheck = scope.launch {
            for (wait in ConnectionTiming.RECHECK_AFTER_PLUG) {
                delay(wait)
                reconcile()
            }
        }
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
