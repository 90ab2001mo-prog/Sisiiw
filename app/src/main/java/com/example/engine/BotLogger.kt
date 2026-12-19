package com.example.engine

import com.example.model.BotState
import com.example.model.LogEntry
import com.example.model.LogLevel
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class BotLogger(private val maxEntries: Int = 250) {
    private val nextId = AtomicLong(1L)
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    fun log(
        state: BotState,
        message: String,
        level: LogLevel = LogLevel.INFO,
        confidence: Float? = null,
    ) {
        val entry = LogEntry(
            id = nextId.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            state = state,
            level = level,
            confidence = confidence,
            message = message,
        )
        _entries.update { current ->
            val updated = ArrayList<LogEntry>(minOf(current.size + 1, maxEntries))
            updated.add(entry)
            val limit = maxEntries - 1
            for (i in 0 until minOf(current.size, limit)) {
                updated.add(current[i])
            }
            updated
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }
}
