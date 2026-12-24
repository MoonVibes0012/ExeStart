package com.onisonge.exestart.dev

/**
 * BH-116 (dev · lapis 1 uji coba): anti-loop deteksi cerdas untuk log/eksekusi.
 *
 * Aturan lapis pertama (sengaja sederhana): baris log yang **identik setelah
 * dinormalisasi** berulang lebih dari [maxRepeats] di jendela terakhir
 * [windowSize] dianggap loop. Normalisasi menghapus angka dan path agar
 * "PID 1234 respawn", "PID 1235 respawn" tetap dianggap gejala yang sama.
 *
 * Objek thread-safe; dipanggil dari `pushLog` (UI + coroutine timer).
 * Trip hanya sekali (latch) sampai [reset].
 */
class LoopGuard(
    private val maxRepeats: Int = 8,
    private val windowSize: Int = 40,
) {
    private val lock = Any()
    private val signatures = ArrayDeque<String>()
    private var latched = false

    data class Decision(
        val repeats: Int,
        val tripped: Boolean,
        val normalized: String,
    )

    /** Normalisasi: lowercase, buang angka/UUID/path, ruas berlebih. */
    fun normalize(line: String): String {
        var s = line.lowercase()
        s = s.replace(Regex("/[a-z0-9_./-]+"), " <path> ")
        s = s.replace(Regex("0x[0-9a-f]+"), "<hex>")
        s = s.replace(Regex("\\b\\d+\\b"), "<n>")
        s = s.replace(Regex("\\s+"), " ").trim()
        return s.take(96)
    }

    /** Catat satu baris log; kembalikan keputusan loop saat ini. */
    fun observe(line: String): Decision = synchronized(lock) {
        if (latched) return@synchronized Decision(maxRepeats, true, normalize(line))
        val sig = normalize(line)
        if (sig.isEmpty()) return@synchronized Decision(0, false, sig)
        signatures.addLast(sig)
        while (signatures.size > windowSize) signatures.removeFirst()
        val repeats = signatures.count { it == sig }
        val tripped = repeats >= maxRepeats
        if (tripped) latched = true
        Decision(repeats, tripped, sig)
    }

    /** True bila latch trip sejak reset terakhir. */
    val trippedOnce: Boolean get() = synchronized(lock) { latched }

    fun reset() = synchronized(lock) {
        signatures.clear()
        latched = false
    }
}
