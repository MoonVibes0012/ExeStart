package com.onisonge.exestart.dev

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Hasil pengukuran hardware fisik perangkat (di Android, bukan di unit test). */
data class DeviceHardware(
    val cpuCores: Int,
    val totalRamMiB: Long,
    val abi: String,
    val tier: HardwareTier,
    val workerThreads: Int,
) {
    fun summaryLine(): String =
        "${tier.label} · $cpuCores core · ${totalRamMiB} MiB RAM · $abi · threads $workerThreads"
}

/** Pengumpul profil; logika keputusan ada di [HardwareProfilePolicy] (dapat diuji). */
object HardwareProfile {

    fun collect(context: Context): DeviceHardware {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val ramMiB = totalRamMiB(context)
        val tier = HardwareProfilePolicy.tier(cores.toInt(), ramMiB * HardwareProfilePolicy.BYTES_PER_MIB)
        return DeviceHardware(
            cpuCores = cores,
            totalRamMiB = ramMiB,
            abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
            tier = tier,
            workerThreads = HardwareProfilePolicy.workerThreads(tier, cores),
        )
    }

    private fun totalRamMiB(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val info = ActivityManager.MemoryInfo()
        runCatching { am.getMemoryInfo(info) }
        return (info.totalMem / HardwareProfilePolicy.BYTES_PER_MIB).coerceAtLeast(0L)
    }
}
