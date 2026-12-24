package com.onisonge.exestart.dev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** BH-114: keputusan tier hardware dan jumlah utas. */
class HardwareProfilePolicyTest {

    @Test fun `LOW untuk core sedikit atau RAM kecil`() {
        assertEquals(HardwareTier.LOW, HardwareProfilePolicy.tier(2, 1L * HardwareProfilePolicy.BYTES_PER_MIB * 1024))
        assertEquals(HardwareTier.LOW, HardwareProfilePolicy.tier(8, 900L * HardwareProfilePolicy.BYTES_PER_MIB))
    }

    @Test fun `HIGH hanya core banyak dan RAM besar`() {
        assertEquals(HardwareTier.HIGH, HardwareProfilePolicy.tier(8, 6L * HardwareProfilePolicy.BYTES_PER_MIB * 1024))
        // core banyak tapi RAM pas-pasan → bukan HIGH
        assertEquals(HardwareTier.BALANCED, HardwareProfilePolicy.tier(8, 3L * HardwareProfilePolicy.BYTES_PER_MIB * 1024))
    }

    @Test fun `BALANCED di tengah`() {
        assertEquals(HardwareTier.BALANCED, HardwareProfilePolicy.tier(4, 3L * HardwareProfilePolicy.BYTES_PER_MIB * 1024))
    }

    @Test fun `worker threads dibatasi tier dan tidak melebihi core`() {
        assertEquals(1, HardwareProfilePolicy.workerThreads(HardwareTier.LOW, 8))
        assertEquals(2, HardwareProfilePolicy.workerThreads(HardwareTier.BALANCED, 2))
        assertEquals(4, HardwareProfilePolicy.workerThreads(HardwareTier.HIGH, 8))
        assertEquals(1, HardwareProfilePolicy.workerThreads(HardwareTier.HIGH, 1))
    }

    @Test fun `ram MiB konversi benar`() {
        assertEquals(1024L, HardwareProfilePolicy.ramMiB(1024L * HardwareProfilePolicy.BYTES_PER_MIB))
        assertTrue(HardwareProfilePolicy.ramMiB(0L) == 0L)
    }
}
