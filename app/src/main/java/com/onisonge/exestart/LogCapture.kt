package com.onisonge.exestart

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.ArrayDeque

/**
 * Streaming stdout/stderr proses Wine ke UI (thread-safe & bounded ring buffer).
 * Fix bug sebelumnya: mutableListOf() tanpa sinkronisasi (race condition antara
 * thread stdout & stderr) serta pertumbuhan memori tak terbatas (risiko OOM di Android 8).
 */
class LogCapture(private val maxLines: Int = DEFAULT_MAX_LINES) {
    private val _lines = MutableSharedFlow<String>(
        replay = 200,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val lines: SharedFlow<String> = _lines

    private val lock = Any()
    private val ring = ArrayDeque<String>(maxLines.coerceAtLeast(16))

    private fun record(line: String) {
        synchronized(lock) {
            if (ring.size >= maxLines) ring.removeFirst()
            ring.addLast(line)
        }
        _lines.tryEmit(line)
    }

    suspend fun attach(process: Process) {
        val out = Thread({
            try {
                BufferedReader(InputStreamReader(process.inputStream)).forEachLine { record(it) }
            } catch (_: Exception) {}
        }, "exestart-stdout")
        val err = Thread({
            try {
                BufferedReader(InputStreamReader(process.errorStream)).forEachLine { record(it) }
            } catch (_: Exception) {}
        }, "exestart-stderr")
        out.start()
        err.start()
        out.join()
        err.join()
    }

    fun snapshot(): List<String> = synchronized(lock) { ring.toList() }

    fun export(): String = synchronized(lock) { ring.joinToString("\n") }

    fun emit(line: String) = record(line)

    fun clear() = synchronized(lock) { ring.clear() }

    companion object {
        const val DEFAULT_MAX_LINES = 2000
    }
}
