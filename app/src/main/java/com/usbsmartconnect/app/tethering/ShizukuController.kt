package com.usbsmartconnect.app.tethering

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import com.usbsmartconnect.app.BuildConfig
import com.usbsmartconnect.app.data.local.UsbConnectionMonitor
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, NOT_GRANTED, READY }

/**
 * Optional method: selects the USB network function with shell privileges. The system's tethering
 * service starts sharing when that function comes up, which is then verified like any other method.
 */
class ShizukuController(
    private val context: Context,
    private val monitor: UsbConnectionMonitor,
) : TetheringController {
    override val method = ControlMethod.SHIZUKU

    private val serviceArgs = Shizuku.UserServiceArgs(ComponentName(context, TetherUserService::class.java))
        .daemon(false)
        .processNameSuffix("tether")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    fun status(): ShizukuStatus = when {
        Shizuku.pingBinder() -> when {
            Shizuku.isPreV11() -> ShizukuStatus.NOT_RUNNING
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuStatus.READY
            else -> ShizukuStatus.NOT_GRANTED
        }
        isInstalled() -> ShizukuStatus.NOT_RUNNING
        else -> ShizukuStatus.NOT_INSTALLED
    }

    fun requestPermission() {
        if (status() == ShizukuStatus.NOT_GRANTED) Shizuku.requestPermission(REQUEST_CODE)
    }

    override fun unavailableReason(): ControlError? =
        if (status() == ShizukuStatus.READY) null else ControlError.SHIZUKU_UNAVAILABLE

    override suspend fun setEnabled(enable: Boolean): ActionResult {
        val failure = if (!enable) {
            call(TetherUserService.FUNCTION_NONE)
        } else {
            call(TetherUserService.FUNCTION_RNDIS) ?: run {
                // Newer devices replaced RNDIS with NCM and ignore the first request.
                if (functionAppears()) null else call(TetherUserService.FUNCTION_NCM)
            }
        }
        return if (failure == null) ActionResult.Done() else ActionResult.Failed(ControlError.SHIZUKU_COMMAND_FAILED, failure)
    }

    private suspend fun functionAppears(): Boolean = withTimeoutOrNull(5_000) {
        while (monitor.tetherFunction != true) delay(200)
        true
    } ?: false

    /** Returns null on success. */
    private suspend fun call(function: Int): String? {
        var connection: ServiceConnection? = null
        return try {
            val service = withTimeoutOrNull(8_000) {
                suspendCancellableCoroutine<ITetherUserService?> { continuation ->
                    val pending = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
                            if (continuation.isActive) continuation.resume(ITetherUserService.Stub.asInterface(binder))
                        }

                        override fun onServiceDisconnected(name: ComponentName) = Unit
                    }
                    connection = pending
                    Shizuku.bindUserService(serviceArgs, pending)
                }
            } ?: return "Shizuku service did not start"
            withContext(Dispatchers.IO) { service.setUsbFunction(function) }
        } catch (_: DeadObjectException) {
            // Changing the USB function restarts adbd, which can take the Shizuku process with it.
            // The command had been delivered, so verification decides the result.
            null
        } catch (e: RemoteException) {
            e.toString()
        } catch (e: IllegalStateException) {
            e.toString()
        } catch (e: SecurityException) {
            e.toString()
        } finally {
            connection?.let { runCatching { Shizuku.unbindUserService(serviceArgs, it, true) } }
        }
    }

    private fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 1
    }
}
