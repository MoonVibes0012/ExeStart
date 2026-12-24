package com.onisonge.exestart.cheat

import android.content.Context
import java.io.File

/**
 * Bridge JNI + penyimpanan Cheat Table JSON lokal untuk game offline / single-player.
 * Hanya menyentuh PID proses child milik ExeStart sendiri (UID aplikasi sama, tanpa root).
 */
object GameTrainerBridge {

    const val NARROW_EXACT = 0
    const val NARROW_CHANGED = 1
    const val NARROW_UNCHANGED = 2
    const val NARROW_INCREASED = 3
    const val NARROW_DECREASED = 4

    var available: Boolean = false
        private set

    init {
        available = try {
            System.loadLibrary("exestart_jni")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    external fun trainerAttach(pid: Int): Boolean
    external fun trainerScanExactI32(value: Int): Int
    external fun trainerNarrowI32(mode: Int, value: Int): Int
    external fun trainerMatches(limit: Int): LongArray
    external fun trainerWriteI32(addr: Long, value: Int): Boolean
    external fun trainerFreezeSet(addr: Long, value: Int, enabled: Boolean): Int
    external fun trainerFreezeTick(): Int
    external fun trainerClear()

    data class CheatEntry(
        val label: String,
        val addr: Long,
        val value: Int,
        val frozen: Boolean = false,
        val type: String = "i32"
    )

    data class CheatTable(
        val exeName: String,
        val entries: List<CheatEntry>
    ) {
        fun toJson(): String {
            val sb = StringBuilder()
            sb.append("{\"exe\":").append(quote(exeName)).append(",\"entries\":[")
            entries.forEachIndexed { i, e ->
                if (i > 0) sb.append(',')
                sb.append("{\"label\":").append(quote(e.label))
                    .append(",\"addr\":").append(e.addr)
                    .append(",\"value\":").append(e.value)
                    .append(",\"frozen\":").append(e.frozen)
                    .append(",\"type\":").append(quote(e.type))
                    .append('}')
            }
            sb.append("]}")
            return sb.toString()
        }

        private fun quote(s: String): String {
            // BH-103: label/exeName dari input user bisa berisi newline, tab, atau
            // karakter kontrol; escape lengkap agar tabel cheat tetap JSON valid
            // saat dibaca ulang (tanpa dependensi org.json).
            val sb = StringBuilder(s.length + 2)
            sb.append('"')
            for (ch in s) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> if (ch.code < 0x20) sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
                }
            }
            sb.append('"')
            return sb.toString()
        }
    }

    fun tableFile(context: Context, exeName: String): File {
        val dir = File(context.filesDir, "cheats").apply { mkdirs() }
        val safe = exeName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(dir, "$safe.json")
    }

    fun saveTable(context: Context, table: CheatTable): File {
        val f = tableFile(context, table.exeName)
        f.writeText(table.toJson(), Charsets.UTF_8)
        return f
    }
}
