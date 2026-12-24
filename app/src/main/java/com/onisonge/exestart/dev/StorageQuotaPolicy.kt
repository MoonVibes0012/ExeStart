package com.onisonge.exestart.dev

/**
 * BH-108 (dev): kebijakan batas storage (quota) untuk uji lonjakan disk.
 *
 * Murni Kotlin tanpa dependensi Android agar bisa diuji unit JVM:
 *  - OFF (0) → tanpa batas (perilaku default lama).
 *  - 1..4 GiB → batas total penggunaan `filesDir + cacheDir`.
 *
 * Penegakan ada di `MainActivity` (preflight, pasca-staging, dan poll guard
 * saat exe berjalan); kelas ini hanya keputusan angka, bukan I/O.
 */
object StorageQuotaPolicy {

    const val OFF: Int = 0

    /** 1 GiB = 1024^3 byte (bukan desimal GB); konsisten dengan hitungan MB UI. */
    const val BYTES_PER_GIB: Long = 1_073_741_824L

    /** Pilihan sah di UI segmented control: OFF + 1..4 GB. */
    val CHOICES: List<Int> = listOf(OFF, 1, 2, 3, 4)

    /** Batas byte; 0 = nonaktif. Nilai di luar 1..4 dinormalisasi OFF. */
    fun quotaBytes(gb: Int): Long = if (gb in 1..4) gb.toLong() * BYTES_PER_GIB else 0L

    fun enabled(gb: Int): Boolean = gb in 1..4

    /** Normalisasi preferensi yang rusak/terlalu besar/negatif → OFF. */
    fun normalize(gb: Int): Int = if (gb in 1..4) gb else OFF

    /**
     * True bila quota aktif dan pemakaian menyentuh/melewati batas.
     * Ambang memakai `>=` agar tepat pada batas langsung menghentikan proses.
     */
    fun tripped(usageBytes: Long, quotaGb: Int): Boolean =
        enabled(quotaGb) && usageBytes >= quotaBytes(quotaGb)

    /** Label chip/status UI. */
    fun label(gb: Int): String = when (normalize(gb)) {
        OFF -> "OFF"
        else -> "${normalize(gb)} GB"
    }

    /** Label panjang untuk status bar di panel dev. */
    fun labelLong(gb: Int): String = when (normalize(gb)) {
        OFF -> "OFF · tanpa batas dev"
        else -> "${normalize(gb)} GiB · guard aktif"
    }
}
