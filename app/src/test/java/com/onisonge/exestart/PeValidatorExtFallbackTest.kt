package com.onisonge.exestart

import org.junit.Assert.*
import org.junit.Test

/** Fallback validator Kotlin (tanpa JNI) — harus memberi hasil sama dgn Rust untuk fixture. */
class PeValidatorExtFallbackTest {

    private fun buildPe(machine: Int, subsystem: Int, chars: Int, clr: Int, extra: ByteArray = ByteArray(0)): ByteArray {
        val b = ByteArray(0x200)
        b[0] = 'M'.code.toByte(); b[1] = 'Z'.code.toByte()
        val lf = 0x40
        b[0x3C] = lf.toByte()
        b[lf] = 'P'.code.toByte(); b[lf + 1] = 'E'.code.toByte()
        var o = lf + 4
        b[o] = (machine and 0xFF).toByte(); b[o + 1] = ((machine shr 8) and 0xFF).toByte()
        o = lf + 22
        b[o] = (chars and 0xFF).toByte(); b[o + 1] = ((chars shr 8) and 0xFF).toByte()
        val opt = lf + 24
        val magic = if (machine == 0x014C) 0x10B else 0x20B
        b[opt] = (magic and 0xFF).toByte(); b[opt + 1] = ((magic shr 8) and 0xFF).toByte()
        b[opt + 68] = (subsystem and 0xFF).toByte(); b[opt + 69] = ((subsystem shr 8) and 0xFF).toByte()
        val ddBase = if (magic == 0x10B) 96 else 112
        val rcOff = opt + (if (magic == 0x10B) 92 else 108)
        b[rcOff] = 16
        val clro = opt + ddBase + 14 * 8
        b[clro] = (clr and 0xFF).toByte(); b[clro + 1] = ((clr shr 8) and 0xFF).toByte()
        b[clro + 2] = ((clr shr 16) and 0xFF).toByte(); b[clro + 3] = ((clr shr 24) and 0xFF).toByte()
        return b + extra
    }

    @Test fun `x86_64 console exe valid`() {
        val r = PeValidatorExt.kotlinParse(buildPe(0x8664, 3, 0, 0))!!
        assertTrue(r.valid); assertEquals(0x8664, r.machine); assertTrue(r.isConsole); assertFalse(r.isDLL)
        assertEquals("x86_64 · PE32+", r.archName)
        assertTrue(r.isSupported)
    }

    @Test fun `x86 32bit valid with warning not error`() {
        val r = PeValidatorExt.kotlinParse(buildPe(0x014C, 3, 0, 0))!!
        assertTrue(r.valid); assertTrue(r.isSupported)
        assertFalse(r.warnings().any { it.error })
    }

    @Test fun `dll and clr rejected as error`() {
        val dll = PeValidatorExt.kotlinParse(buildPe(0x8664, 3, 0x2000, 0))!!
        assertTrue(dll.isDLL)
        assertTrue(dll.warnings().any { it.error })
        val net = PeValidatorExt.kotlinParse(buildPe(0x8664, 3, 0, 0x400000))!!
        assertTrue(net.hasCLR)
        assertTrue(net.warnings().any { it.error })
    }

    @Test fun `anticheat detected`() {
        val ac = PeValidatorExt.kotlinParse(buildPe(0x8664, 3, 0, 0, byteArrayOf(0, 0x42) + "BattlEye".toByteArray(Charsets.ISO_8859_1) + 0))!!
        assertTrue(ac.hasAntiCheat)
    }

    @Test fun `garbage returns null`() {
        assertNull(PeValidatorExt.kotlinParse(ByteArray(10)))
        assertNull(PeValidatorExt.kotlinParse("not an exe at all........".toByteArray()))
        assertNull(PeValidatorExt.kotlinParse(ByteArray(0)))
    }
}
