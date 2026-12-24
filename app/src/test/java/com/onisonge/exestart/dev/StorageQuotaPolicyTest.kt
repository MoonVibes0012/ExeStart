package com.onisonge.exestart.dev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BH-108: kontrak murni StorageQuotaPolicy (tanpa Android):
 * OFF = tanpa batas, 1..4 GiB sah, nilai liar dinormalisasi OFF,
 * trip pada `usage >= quota`, dan OFF tidak pernah trip.
 */
class StorageQuotaPolicyTest {

    @Test fun `OFF disimpan sebagai 0 byte dan tidak pernah trip`() {
        assertEquals(0L, StorageQuotaPolicy.quotaBytes(StorageQuotaPolicy.OFF))
        assertTrue(StorageQuotaPolicy.enabled(StorageQuotaPolicy.OFF).not())
        assertFalse(StorageQuotaPolicy.tripped(Long.MAX_VALUE, StorageQuotaPolicy.OFF))
    }

    @Test fun `1 sampai 4 GiB menghitung byte dengan benar`() {
        val oneGiB = 1_073_741_824L
        for (gb in 1..4) {
            assertEquals(gb * oneGiB, StorageQuotaPolicy.quotaBytes(gb))
            assertTrue(StorageQuotaPolicy.enabled(gb))
        }
    }

    @Test fun `nilai di luar 1 sampai 4 dinormalisasi OFF`() {
        listOf(-1, 0, 5, 9, Int.MAX_VALUE, Int.MIN_VALUE).forEach { bad ->
            assertEquals(StorageQuotaPolicy.OFF, StorageQuotaPolicy.normalize(bad))
            assertEquals(0L, StorageQuotaPolicy.quotaBytes(bad))
            assertFalse(StorageQuotaPolicy.enabled(bad))
        }
    }

    @Test fun `trip tepat pada batas, tidak trip di bawah batas`() {
        val quota = StorageQuotaPolicy.quotaBytes(2) // 2 GiB
        assertTrue(StorageQuotaPolicy.tripped(quota, 2))
        assertTrue(StorageQuotaPolicy.tripped(quota + 1L, 2))
        assertFalse(StorageQuotaPolicy.tripped(quota - 1L, 2))
        assertFalse(StorageQuotaPolicy.tripped(0L, 2))
    }

    @Test fun `label OFF dan 1 sampai 4 GB konsisten`() {
        assertEquals("OFF", StorageQuotaPolicy.label(0))
        for (gb in 1..4) assertEquals("$gb GB", StorageQuotaPolicy.label(gb))
        assertEquals("OFF", StorageQuotaPolicy.label(9))
        assertTrue(StorageQuotaPolicy.labelLong(1).contains("GiB"))
        assertTrue(StorageQuotaPolicy.labelLong(0).contains("tanpa batas"))
    }

    @Test fun `daftar pilihan chip hanya OFF dan 1 sampai 4`() {
        assertEquals(listOf(0, 1, 2, 3, 4), StorageQuotaPolicy.CHOICES)
    }
}
