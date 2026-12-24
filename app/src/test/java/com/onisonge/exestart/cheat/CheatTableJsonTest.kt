package com.onisonge.exestart.cheat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BH-103: CheatTable.toJson harus meng-escape kutip, backslash, dan karakter
 * kontrol dari input label/nama exe agar berkas tabel tetap JSON valid.
 */
class CheatTableJsonTest {

    @Test fun `table JSON escapes quotes, newline and tab`() {
        val table = GameTrainerBridge.CheatTable(
            exeName = "ga\"me\n.exe",
            entries = listOf(
                GameTrainerBridge.CheatEntry(label = "HP\t\"99\"", addr = 0x1000L, value = 99, frozen = true)
            )
        )
        val json = table.toJson()
        assertTrue(json.contains("ga\\\"me\\n.exe"))
        assertTrue(json.contains("HP\\t\\\"99\\\""))
        // Tidak ada karakter kontrol mentah yang keluar ke berkas.
        assertFalse(json.any { it == '\n' || it == '\r' || it == '\t' })
        assertTrue(json.contains("\"frozen\":true"))
        assertTrue(json.contains("\"value\":99"))
    }
}
