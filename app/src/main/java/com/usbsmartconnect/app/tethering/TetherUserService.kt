package com.usbsmartconnect.app.tethering

import androidx.annotation.Keep
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs in a separate process started by Shizuku with the shell uid. It exposes one fixed operation
 * rather than a general command runner.
 */
@Keep
class TetherUserService : ITetherUserService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun setUsbFunction(function: Int): String? {
        val command = mutableListOf("/system/bin/svc", "usb", "setFunctions")
        when (function) {
            FUNCTION_NONE -> Unit
            FUNCTION_RNDIS -> command += "rndis"
            FUNCTION_NCM -> command += "ncm"
            else -> return "unsupported function"
        }
        return try {
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroy()
                return "svc usb timed out"
            }
            val output = process.inputStream.bufferedReader().readText().trim()
            if (process.exitValue() == 0) null else "exit ${process.exitValue()}: ${output.take(200)}"
        } catch (e: Exception) {
            e.toString()
        }
    }

    companion object {
        const val FUNCTION_NONE = 0
        const val FUNCTION_RNDIS = 1
        const val FUNCTION_NCM = 2
    }
}
