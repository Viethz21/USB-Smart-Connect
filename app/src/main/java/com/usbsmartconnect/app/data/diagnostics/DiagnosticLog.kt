package com.usbsmartconnect.app.data.diagnostics

import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Receives trace events. Details must never contain screen content or anything about the user. */
fun interface Tracer {
    fun trace(event: String, sessionId: Long, requestId: Long, detail: String)

    companion object {
        val NONE = Tracer { _, _, _, _ -> }
    }
}

/**
 * Bounded trace of the connection flow. It stays in memory, and is written to app-private storage
 * only while the user has detailed logging on. Nothing is ever uploaded.
 *
 * Lines are "elapsed-ms s<session> r<request> EVENT detail", with a monotonic clock.
 */
class DiagnosticLog(
    private val file: File,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val clock: () -> Long,
    private val mirror: (String) -> Unit = {},
) : Tracer {
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    private val dirty = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var detailed = false

    init {
        scope.launch {
            for (signal in dirty) {
                delay(WRITE_DELAY)
                val snapshot = _lines.value
                if (detailed) withContext(io) { write(snapshot) }
            }
        }
    }

    /** Turning detailed logging on also brings back what the previous process recorded. */
    suspend fun setDetailed(enabled: Boolean) {
        if (enabled == detailed) return
        if (enabled) {
            val earlier = withContext(io) { read() }
            _lines.update { (earlier + it).takeLast(MAX_LINES) }
            detailed = true
            dirty.trySend(Unit)
        } else {
            detailed = false
            withContext(io) { file.delete() }
        }
    }

    override fun trace(event: String, sessionId: Long, requestId: Long, detail: String) {
        val line = String.format(Locale.ROOT, "%d s%d r%d %s %s", clock(), sessionId, requestId, event, detail)
            .trim()
            .replace('\n', ' ')
            .take(MAX_LINE_LENGTH)
        _lines.update { (it + line).takeLast(MAX_LINES) }
        if (detailed) {
            mirror(line)
            dirty.trySend(Unit)
        }
    }

    suspend fun clear() {
        _lines.value = emptyList()
        withContext(io) { file.delete() }
    }

    private fun read(): List<String> = try {
        if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()
    } catch (_: IOException) {
        emptyList()
    }

    private fun write(lines: List<String>) {
        try {
            file.writeText(lines.joinToString("\n"))
        } catch (_: IOException) {
            // Diagnostics must never break the connection flow.
        }
    }

    companion object {
        const val MAX_LINES = 400
        const val MAX_LINE_LENGTH = 240
        private const val WRITE_DELAY = 500L
    }
}
