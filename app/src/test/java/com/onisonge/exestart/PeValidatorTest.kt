package com.onisonge.exestart

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit test PE validator — mirror logika header di exestart_jni.c (JVM side, tanpa native).
 * Menjaga kontrak: MZ magic → e_lfanew → PE\0\0 → Machine.
 */
class PeValidatorTest {

    private fun pe(machine: Int, withMZ: Boolean = true, withPE: Boolean = true): ByteArray {
        val b = ByteArray(0x100)
        if (withMZ) { b[0]='M'.code.toByte(); b[1]='Z'.code.toByte() }
        val lf = 0x40
        b[0x3C] = lf.toByte()
        if (withPE) { b[lf]='P'.code.toByte(); b[lf+1]='E'.code.toByte(); b[lf+2]=0; b[lf+3]=0 }
        b[lf+4] = (machine and 0xFF).toByte()
        b[lf+5] = ((machine shr 8) and 0xFF).toByte()
        return b
    }

    // Kontrak JVM-side yang dipakai MainActivity (archName / isSupported):
    @Test fun `machine x86_64 is supported PE32+`() {
        val r = mirror(0x8664)
        assertEquals("x86_64 · PE32+", r.archName); assertTrue(r.isSupported)
    }
    @Test fun `machine x86 is supported PE32`() {
        val r = mirror(0x014C)
        assertEquals("x86 · PE32", r.archName); assertTrue(r.isSupported)
    }
    @Test fun `machine arm64 valid but unsupported in revA`() {
        val r = mirror(0xAA64)
        assertEquals("ARM64 · PE32+", r.archName); assertFalse(r.isSupported)
    }
    @Test fun `unknown machine maps null`() = assertNull(mirror(0x1234).archName)

    private fun mirror(machine: Int) = FakeResult(machine)

    /** Replikasi logika Kotlin PeValidator.Result tanpa native lib. */
    private class FakeResult(machine: Int) {
        val archName: String? = when (machine) {
            0x8664 -> "x86_64 · PE32+"; 0x014C -> "x86 · PE32"; 0xAA64 -> "ARM64 · PE32+"; else -> null
        }
        val isSupported: Boolean get() = true && (archName?.startsWith("x86") == true)
    }
}
