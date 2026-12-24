package com.usbsmartconnect.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.UsbSmartConnectApp
import com.usbsmartconnect.app.core.constants.IntentActions
import com.usbsmartconnect.app.core.utils.localized
import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.statemachine.MachineState
import com.usbsmartconnect.app.notification.ControlActivity
import com.usbsmartconnect.app.ui.components.label
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class UsbQuickSettingsTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container by lazy { UsbSmartConnectApp.container(this) }
    private var updates: Job? = null

    override fun onStartListening() {
        container.monitor.acquire(this)
        updates?.cancel()
        updates = scope.launch { container.coordinator.state.collect(::render) }
    }

    override fun onStopListening() {
        updates?.cancel()
        container.monitor.release(this)
    }

    override fun onDestroy() {
        scope.cancel()
        container.monitor.release(this)
        super.onDestroy()
    }

    override fun onClick() {
        if (container.coordinator.state.value.sessionId == 0L) return
        if (isLocked) unlockAndRun(::toggle) else toggle()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // The replacement only exists on Android 14+.
    private fun toggle() {
        val intent = ControlActivity.intent(this, IntentActions.TOGGLE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 3, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun render(state: MachineState) {
        val tile = qsTile ?: return
        val c = localized()
        tile.label = c.getString(R.string.tile_label)
        tile.state = when {
            state.sessionId == 0L -> Tile.STATE_UNAVAILABLE
            state.phase == ConnectionPhase.TETHERING_ACTIVE -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.subtitle = c.getString(state.phase.label)
        tile.updateTile()
    }
}
