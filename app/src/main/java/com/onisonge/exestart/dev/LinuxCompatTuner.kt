package com.onisonge.exestart.dev

import java.io.File

/**
 * BH-115 (dev): tuner kompatibilitas Linux/Wine-Box64.
 *
 * Menyusun peta environment yang menyesuaikan tier hardware ([HardwareTier]):
 * HOME/WINEPREFIX/TMPDIR, `LD_LIBRARY_PATH` prefix, `MALLOC_ARENA_MAX`,
 * locale, dan tingkat verbositas/dynarec Box64. Peta ini juga ditulis ke
 * `filesDir/dev-compat.env` sebagai kontrak bagi dispatch native
 * (Rust `exec_wine`/`exec_box64`) yang membaca knobs ini di iterasi berikutnya.
 */
object LinuxCompatTuner {

    const val COMPAT_FILE = "dev-compat.env"

    /**
     * @param tier        profil hardware hasil [HardwareProfile]
     * @param prefixDir   direktori WINEPREFIX
     * @param workDir     CWD privat per-run
     * @param tmpDir      TMPDIR di dalam app storage (bukan /tmp bersama)
     * @param timezoneId  ID zona waktu; default UTC pada test JVM
     */
    fun environment(
        tier: HardwareTier,
        prefixDir: String,
        workDir: String,
        tmpDir: String,
        timezoneId: String = "UTC",
    ): Map<String, String> {
        val wineDebug = if (tier.quietRuntime) "-all" else "warn+err"
        val box64Log = if (tier.quietRuntime) "0" else "1"
        val dynarec = if (tier == HardwareTier.LOW) "0" else "1"
        return linkedMapOf(
            "HOME" to prefixDir,
            "WINEPREFIX" to prefixDir,
            "WINEDEBUG" to wineDebug,
            "TMPDIR" to tmpDir,
            "TMP" to tmpDir,
            "TEMP" to tmpDir,
            "LD_LIBRARY_PATH" to "$prefixDir/lib",
            "MALLOC_ARENA_MAX" to "2",
            "LC_ALL" to "C.UTF-8",
            "TZ" to timezoneId,
            "BOX64_LOG" to box64Log,
            "BOX64_DYNAREC" to dynarec,
            "BOX64_DYNACACHE" to "0",
            "BOX64_TRACE" to "0",
            "WINEESYNC" to "0",
            "WINEESYNC_OFF" to "1",
            "EXESTART_TIER" to tier.key,
            "EXESTART_LOAD_SCALE" to tier.loadScale.toString(),
        )
    }

    /** Format `.env` sederhana (baris `KEY=VALUE`, tanpa ekspansi shell). */
    fun renderEnvFile(map: Map<String, String>): List<String> =
        map.map { "${it.key}=${it.value}" }

    /** Tulis ke `filesDir/dev-compat.env`; aman dipanggil di main thread ringan. */
    fun writeCompatFile(filesDir: File, map: Map<String, String>) {
        runCatching {
            File(filesDir, COMPAT_FILE).writeText(renderEnvFile(map).joinToString("\n") + "\n")
        }
    }
}
