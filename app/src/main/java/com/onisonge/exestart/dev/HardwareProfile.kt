package com.onisonge.exestart.dev

/**
 * BH-114 (dev): profil hardware universal — **app menyesuaikan perangkat**,
 * bukan sebaliknya. Tujuannya memangkas waktu optimasi manual: tier memilih
 * utas, skala memori, dan verbositas runtime secara otomatis.
 *
 * Murni Kotlin agar diuji JVM; pengukuran fisik Android ada di [HardwareProfile].
 */
data class HardwareTier(
    val key: String,
    val label: String,
    val maxThreads: Int,
    /** Skala cache/beban relatif 0..100 (persen). */
    val loadScale: Int,
    /** Ringkas = log runtime minimal (WINEDEBUG/BOX64_LOG tidak berisik). */
    val quietRuntime: Boolean,
) {
    companion object {
        val LOW = HardwareTier("low", "LOW · hemat", 1, 50, true)
        val BALANCED = HardwareTier("balanced", "BALANCED", 2, 75, true)
        val HIGH = HardwareTier("high", "HIGH · performa", 4, 100, false)
    }
}

object HardwareProfilePolicy {

    const val BYTES_PER_MIB: Long = 1_048_576L

    /**
     * Pilih tier dari jumlah core CPU dan RAM total. Aturan sederhana:
     * - LOW: core ≤2 atau RAM < 1.5 GiB
     * - HIGH: core ≥6 dan RAM ≥ 4 GiB
     * - selain itu BALANCED.
     */
    fun tier(cpuCores: Int, totalRamBytes: Long): HardwareTier {
        val ramMiB = totalRamBytes / BYTES_PER_MIB
        if (cpuCores <= 2 || ramMiB < 1536L) return HardwareTier.LOW
        if (cpuCores >= 6 && ramMiB >= 4096L) return HardwareTier.HIGH
        return HardwareTier.BALANCED
    }

    /** Utas worker yang dipakai coroutine/urutan ekstraksi; dibatasi tier. */
    fun workerThreads(tier: HardwareTier, cpuCores: Int): Int =
        minOf(tier.maxThreads, cpuCores.coerceAtLeast(1))

    fun ramMiB(totalRamBytes: Long): Long = totalRamBytes / BYTES_PER_MIB
}
