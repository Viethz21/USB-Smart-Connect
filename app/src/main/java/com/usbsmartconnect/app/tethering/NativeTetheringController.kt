package com.usbsmartconnect.app.tethering

import android.annotation.SuppressLint
import android.content.Context
import android.net.TetheringManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Uses the TetheringManager API that became public in Android 16. The system decides whether this
 * app may start USB tethering; stock builds refuse it, and the refusal is remembered so later
 * requests go straight to the next method.
 */
class NativeTetheringController(private val context: Context) : TetheringController {
    override val method = ControlMethod.NATIVE

    @Volatile
    private var refused = false

    override fun unavailableReason(): ControlError? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA || refused) ControlError.METHOD_UNSUPPORTED else null

    override suspend fun setEnabled(enable: Boolean): ActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
            return ActionResult.Failed(ControlError.METHOD_UNSUPPORTED)
        }
        val error = try {
            withTimeoutOrNull(3_000) { request(enable) } ?: "no answer"
        } catch (e: RuntimeException) {
            e.toString()
        }
        if (error.isEmpty()) return ActionResult.Done()
        // Only a lasting answer is remembered; a USB port that was not ready must not count as one.
        refused = error !in TRANSIENT_ERRORS
        return ActionResult.Failed(ControlError.METHOD_UNSUPPORTED, "TetheringManager: $error")
    }

    /** Returns an empty string on success. */
    @SuppressLint("WrongConstant")
    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private suspend fun request(enable: Boolean): String = suspendCancellableCoroutine { continuation ->
        val manager = context.getSystemService(TetheringManager::class.java)
        val request = TetheringManager.TetheringRequest.Builder(TETHERING_USB).build()
        val finish = { error: String -> if (continuation.isActive) continuation.resume(error) }
        if (enable) {
            manager.startTethering(
                request,
                context.mainExecutor,
                object : TetheringManager.StartTetheringCallback {
                    override fun onTetheringStarted() = finish("")
                    override fun onTetheringFailed(error: Int) = finish("error $error")
                },
            )
        } else {
            manager.stopTethering(
                request,
                context.mainExecutor,
                object : TetheringManager.StopTetheringCallback {
                    override fun onStopTetheringSucceeded() = finish("")
                    override fun onStopTetheringFailed(error: Int) = finish("error $error")
                },
            )
        }
    }

    private companion object {
        /** TETHER_ERROR_SERVICE_UNAVAIL, _UNAVAIL_IFACE, _INTERNAL_ERROR and _TETHER_IFACE_ERROR. */
        val TRANSIENT_ERRORS = setOf("error 2", "error 4", "error 5", "error 6")

        /** Platform value of the USB tethering type; the SDK only publishes the Wi-Fi one. */
        const val TETHERING_USB = 1
    }
}
