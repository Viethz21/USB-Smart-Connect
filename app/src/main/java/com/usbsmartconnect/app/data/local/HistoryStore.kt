package com.usbsmartconnect.app.data.local

import com.usbsmartconnect.app.data.repository.HistoryRepository
import com.usbsmartconnect.app.domain.model.ControlError
import com.usbsmartconnect.app.domain.model.ControlMethod
import com.usbsmartconnect.app.domain.model.HistoryEntry
import com.usbsmartconnect.app.domain.model.HistoryResult
import com.usbsmartconnect.app.domain.model.HistoryType
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** One JSON object per line in app-private storage, capped to the most recent entries. */
class HistoryStore(
    private val file: File,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher,
) : HistoryRepository {
    private val mutex = Mutex()
    private var loaded = false
    private val _entries = MutableStateFlow<List<HistoryEntry>>(emptyList())

    /** Newest first. */
    override val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    init {
        scope.launch { mutex.withLock { load() } }
    }

    override suspend fun add(entry: HistoryEntry) = mutex.withLock {
        load()
        _entries.value = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        persist()
    }

    override suspend fun clear() = mutex.withLock {
        loaded = true
        _entries.value = emptyList()
        persist()
    }

    private suspend fun load() {
        if (loaded) return
        _entries.value = withContext(io) {
            try {
                if (file.exists()) file.readLines().mapNotNull(::decode) else emptyList()
            } catch (_: IOException) {
                emptyList()
            }
        }
        loaded = true
    }

    private suspend fun persist() = withContext(io) {
        try {
            val temp = File(file.path + ".tmp")
            temp.writeText(_entries.value.joinToString("\n", transform = ::encode))
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        } catch (_: IOException) {
            // History is informational: a full disk must not break USB handling.
        }
    }

    companion object {
        const val MAX_ENTRIES = 300

        fun encode(entry: HistoryEntry): String = JSONObject().apply {
            put("time", entry.time)
            put("session", entry.sessionId)
            put("type", entry.type.name)
            entry.method?.let { put("method", it.name) }
            entry.result?.let { put("result", it.name) }
            entry.error?.let { put("error", it.name) }
            entry.detail?.let { put("detail", it.take(300)) }
        }.toString()

        fun decode(line: String): HistoryEntry? = try {
            val json = JSONObject(line)
            HistoryEntry(
                time = json.getLong("time"),
                sessionId = json.getLong("session"),
                type = HistoryType.valueOf(json.getString("type")),
                method = json.optString("method").ifEmpty { null }?.let(ControlMethod::valueOf),
                result = json.optString("result").ifEmpty { null }?.let(HistoryResult::valueOf),
                error = json.optString("error").ifEmpty { null }?.let(ControlError::valueOf),
                detail = json.optString("detail").ifEmpty { null },
            )
        } catch (_: JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
