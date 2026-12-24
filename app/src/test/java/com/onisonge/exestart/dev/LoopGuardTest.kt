package com.onisonge.exestart.dev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** BH-116: anti-loop lapis 1 (baris berulang setelah normalisasi). */
class LoopGuardTest {

    @Test fun `baris beragam tidak trip`() {
        val g = LoopGuard(maxRepeats = 8, windowSize = 40)
        val varied = listOf(
            "audio buffer initialized",
            "network socket opened",
            "config section loaded",
            "render frame presented",
            "input device attached",
            "cache directory pruned",
        )
        varied.forEach { assertFalse(g.observe(it).tripped) }
    }

    @Test fun `baris identik berulang melebihi ambang trip`() {
        val g = LoopGuard(maxRepeats = 5, windowSize = 40)
        repeat(4) { assertFalse(g.observe("respawn worker").tripped) }
        val hit = g.observe("respawn worker")
        assertTrue(hit.tripped)
        assertEquals(5, hit.repeats)
        assertTrue(g.trippedOnce)
    }

    @Test fun `angka dan path dibuang sehingga dianggap baris sama`() {
        val g = LoopGuard(maxRepeats = 4, windowSize = 20)
        g.observe("spawn pid 1001 /data/work/a.exe")
        g.observe("spawn pid 1002 /data/work/b.exe")
        g.observe("spawn pid 1003 /data/work/c.exe")
        val hit = g.observe("spawn pid 1004 /data/work/d.exe")
        assertTrue(hit.tripped)
    }

    @Test fun `jendela membuang jejak lama sebelum ambang tercapai`() {
        val g = LoopGuard(maxRepeats = 3, windowSize = 5)
        g.observe("ticking")
        g.observe("ticking")
        // Pengisi berbeda (bukan hanya angka) menggusur jendela.
        listOf("alpha boot", "beta probe", "gamma scan", "delta hook", "epsilon sync").forEach { g.observe(it) }
        assertFalse(g.observe("ticking").tripped)
    }

    @Test fun `reset menghapus latch dan jejak`() {
        val g = LoopGuard(maxRepeats = 2, windowSize = 10)
        assertFalse(g.observe("boom").tripped)
        assertTrue(g.observe("boom").tripped)
        assertTrue(g.trippedOnce)
        g.reset()
        assertFalse(g.trippedOnce)
        assertFalse(g.observe("boom").tripped)
    }

    @Test fun `baris kosong tidak dihitung`() {
        val g = LoopGuard(maxRepeats = 2)
        assertEquals(0, g.observe("").repeats)
        assertFalse(g.trippedOnce)
    }
}
