package com.onisonge.exestart

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

/** Streaming stdout/stderr proses Wine ke UI. */
class LogCapture {
    private val _lines = MutableSharedFlow<String>(
        replay = 200, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val lines: SharedFlow<String> = _lines
    val history = mutableListOf<String>()

    suspend fun attach(process: Process) {
        val out = Thread {
            try {
                BufferedReader(InputStreamReader(process.inputStream)).forEachLine {
                    history.add(it); _lines.tryEmit(it)
                }
            } catch (_: Exception) {}
        }
        val err = Thread {
            try {
                BufferedReader(InputStreamReader(process.errorStream)).forEachLine {
                    history.add(it); _lines.tryEmit(it)
                }
            } catch (_: Exception) {}
        }
        out.start(); err.start()
        out.join(); err.join()
    }

    fun export(): String = history.joinToString("\n")

    fun emit(line: String) {
        history.add(line); _lines.tryEmit(line)
    }
}
