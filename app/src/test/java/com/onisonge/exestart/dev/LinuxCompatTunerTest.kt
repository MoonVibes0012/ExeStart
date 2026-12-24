package com.onisonge.exestart.dev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** BH-115: peta env tuner kompatibilitas Linux/Wine-Box64. */
class LinuxCompatTunerTest {

    private fun env(tier: HardwareTier) = LinuxCompatTuner.environment(
        tier = tier,
        prefixDir = "/data/data/x/files/prefix",
        workDir = "/data/data/x/files/work",
        tmpDir = "/data/data/x/files/tmp",
        timezoneId = "UTC",
    )

    @Test fun `kontrak dasar env ada di semua tier`() {
        val e = env(HardwareTier.BALANCED)
        assertEquals("/data/data/x/files/prefix", e["WINEPREFIX"])
        assertEquals("/data/data/x/files/tmp", e["TMPDIR"])
        assertEquals("2", e["MALLOC_ARENA_MAX"])
        assertEquals("C.UTF-8", e["LC_ALL"])
        assertEquals("0", e["BOX64_DYNACACHE"])
        assertEquals("0", e["WINEESYNC"])
    }

    @Test fun `LOW lebih hemat - dynarec 0 dan log senyap`() {
        val low = env(HardwareTier.LOW)
        assertEquals("0", low["BOX64_DYNAREC"])
        assertEquals("0", low["BOX64_LOG"])
        assertEquals("-all", low["WINEDEBUG"])
    }

    @Test fun `HIGH membuka dynarec dan log diagnostik ringan`() {
        val high = env(HardwareTier.HIGH)
        assertEquals("1", high["BOX64_DYNAREC"])
        assertEquals("1", high["BOX64_LOG"])
        assertEquals("warn+err", high["WINEDEBUG"])
        assertEquals("high", high["EXESTART_TIER"])
    }

    @Test fun `render env file satu baris per key tanpa nilai kosong`() {
        val lines = LinuxCompatTuner.renderEnvFile(env(HardwareTier.BALANCED))
        assertTrue(lines.any { it.startsWith("WINEPREFIX=") })
        assertFalse(lines.any { it.endsWith("=") })
        assertEquals(env(HardwareTier.BALANCED).size, lines.size)
    }
}
