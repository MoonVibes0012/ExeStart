package com.onisonge.exestart.dev

/**
 * BH-117 (dev): deteksi runtime/bahasa pembawa game EXE.
 *
 * Game PE sering membawa runtime lain (CLR .NET, JVM Java, Python, VB6,
 * Delphi/Pascal, MSVC C/C++). Pemindai ini hanya membuka signature byte
 * ASCII ringan dari header/early section file; bukan eksekusi. Output
 * dipakai sebagai peringatan kompatibilitas sebelum fork.
 */
enum class RuntimeFamily(
    val label: String,
    val supported: Boolean,
    val advice: String,
) {
    NATIVE_C("Native C/C++ (Box64/Wine)", true,
        "Jalur utama ExeStart; coba Run tanpa runtime tambahan."),
    MSVC("MSVC C/C++ runtime (vcruntime/msvcrt)", true,
        "Runtime Visual C++ biasanya disediakan Wine/Box64; bila msvcp hilang, exe butuh vc_redist."),
    VB6("Visual Basic 6", true,
        "PE 32-bit klasik; umumnya jalan di Wine/Box64."),
    DELPHI("Delphi / Pascal (Borland)", true,
        "PE native; cocok jalur Box64/Wine, sering dependensi RTL bawaan exe."),
    DOT_NET(".NET / CLR", false,
        "Butuh Mono/.NET runtime di dalam Wine; belum didukung native ExeStart."),
    JAVA("Java / JVM", false,
        "Butuh java.exe/JVM di dalam Wine; tidak dibundel."),
    PYTHON("Python (embedded/pyinstaller)", false,
        "Butuh python.dll atau interpreter; belum didukung native ExeStart."),
    UNKNOWN("Tidak terdeteksi", true, "Tanpa signature khusus; jalur native dieksekusi seperti biasa.");
}

data class RuntimeHit(val family: RuntimeFamily, val evidence: String)

object RuntimeClassifier {

    private data class Pattern(val family: RuntimeFamily, val needles: List<String>)

    private val patterns = listOf(
        Pattern(RuntimeFamily.DOT_NET, listOf("mscoree.dll", "_CorDMain", "mscorlib.dll", "clr.dll")),
        Pattern(RuntimeFamily.JAVA, listOf("jvm.dll", "java.exe", "Ljava/", "jvm.cfg")),
        Pattern(RuntimeFamily.PYTHON, listOf("python3.dll", "python311.dll", "python310.dll", "Py_Main", "pyinstaller")),
        Pattern(RuntimeFamily.VB6, listOf("msvbvm60.dll", "msvbvm50.dll", "VB6!")),
        Pattern(RuntimeFamily.DELPHI, listOf("borland", "delphi", "TPF0", "System.Classes")),
        Pattern(RuntimeFamily.MSVC, listOf("vcruntime140.dll", "vcruntime140_1.dll", "msvcp140.dll", "msvcrt.dll")),
    )

    /**
     * BH-120 (dev): baris panduan untuk runtime yang belum didukung native.
     * Dipakai preflight log dan nanti bisa ditampilkan sebagai kartu DevOverview.
     */
    fun unsupportedAdvice(hits: List<RuntimeHit>): List<String> =
        hits.filter { !it.family.supported }
            .map { "${it.family.label}: ${it.family.advice}" }

    /** Pindai maksimal [maxBytes] pertama; cukup untuk import table + string awal. */
    fun scan(data: ByteArray, maxBytes: Int = 65_536): List<RuntimeHit> {
        val region = data.take(maxBytes).toByteArray()
        val text = String(region, Charsets.ISO_8859_1)
        val lower = text.lowercase()
        val hits = LinkedHashSet<RuntimeHit>()
        patterns.forEach { p ->
            p.needles.firstOrNull { lower.contains(it.lowercase()) }?.let { needle ->
                hits.add(RuntimeHit(p.family, needle))
            }
        }
        // Fallback PE native jika tidak ada runtime spesifik dan magic MZ ada.
        val isPe = data.size > 1 && data[0] == 0x4D.toByte() && data[1] == 0x5A.toByte()
        if (hits.isEmpty() && isPe) hits.add(RuntimeHit(RuntimeFamily.NATIVE_C, "MZ header"))
        if (hits.isEmpty() && !isPe) hits.add(RuntimeHit(RuntimeFamily.UNKNOWN, "bukan MZ"))
        return hits.toList()
    }
}
