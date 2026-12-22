package com.onisonge.exestart

/**
 * Validator PE extended (rev B) — implementasi native pindah ke Rust
 * (native/rust/src/pe_validator.rs → jni_export.rs). Signature lama
 * PeValidator.validate tetap utuh (backward compat); ini fitur tambahan.
 *
 * Kontrak arsitektur: 0x8664 (x86_64) · 0x014C (x86) · 0xAA64 (ARM64).
 */
object PeValidatorExt {

    init { PeValidatorExtLoader }


    data class ExtResult(
        val valid: Boolean,
        val machine: Int,
        val subsystem: Int,
        val size: Int,
        val is64bit: Boolean,
        val isDLL: Boolean,
        val hasCLR: Boolean,
        val hasAntiCheat: Boolean,
        val isConsole: Boolean,
        val isGUI: Boolean
    ) {
        val archName: String? = when (machine) {
            0x8664 -> "x86_64 · PE32+"
            0x014C -> "x86 · PE32"
            0xAA64 -> "ARM64 · PE32+"
            0xA641 -> "ARM64EC · PE32+"
            0x01C4 -> "ARMv7 Thumb-2 · PE32"
            else -> null
        }

        val isSupported: Boolean get() = machine == 0x8664 || machine == 0x014C || machine == 0xAA64 || machine == 0xA641

        /**
         * Warning saat tap Run (Config) — severity: error = blok,
         * warn = jalankan tapi jelaskan batasan.
         */
        fun warnings(sizeLimitMb: Int = 500): List<Warning> {
            val out = ArrayList<Warning>()
            if (!valid) {
                out.add(Warning(error = true, message = "Bukan file .exe yang valid"))
                return out
            }
            if (size.toLong() > sizeLimitMb.toLong() * 1024L * 1024L) {
                out.add(Warning(error = true, message = "File > $sizeLimitMb MB — terlalu besar"))
            }
            if (archName == null) {
                out.add(Warning(error = true, message = "Arsitektur PE tidak dikenal (0x${machine.toString(16)})"))
            }
            if (isDLL) {
                out.add(Warning(error = true, message = "File DLL — bukan program yang bisa dijalankan langsung"))
            }
            if (hasCLR) {
                out.add(Warning(error = true, message = "Butuh .NET runtime — out of scope"))
            }
            if (hasAntiCheat) {
                out.add(Warning(error = true, message = "Anti-cheat terdeteksi — tidak akan jalan"))
            }
            if (machine == 0x014C) {
                out.add(Warning(error = false, message = "32-bit .exe — butuh Box86/BOX32 atau WoW64"))
            }
            if (machine == 0xAA64 || machine == 0xA641) {
                out.add(Warning(error = false, message = "Native ARM64/ARM64EC PE — bisa jalan di Hangover Wine tanpa JIT x86"))
            }
            if (machine == 0x01C4) {
                out.add(Warning(error = true, message = "ARMv7 Thumb-2 PE — ABI armeabi-v7a belum dibundel"))
            }
            if (isGUI) {
                out.add(Warning(error = false, message = "GUI Win32 — tampilan menyusul di rev C"))
            }
            if (isConsole && machine == 0x8664) {
                out.add(Warning(error = false, message = "OK · console PE32+ · target utama rev A"))
            }
            return out
        }
    }

    data class Warning(val error: Boolean, val message: String)

    /**
     * Entry point publik — coba native (Rust) dulu; jika JNI tidak tersedia
     * (lib gagal dimuat / exception / arsitektur lain), fallback ke parser
     * murni Kotlin (logika identik dengan native/rust/src/pe_validator.rs).
     * Fix BH: import hello.exe sebelumnya gagal "Header PE rusak" karena
     * lib native belum dimuat → UnsatisfiedLinkError tertelan → null.
     */
    fun validateExt(data: ByteArray): ExtResult? {
        val native = try { validateExtNative(data) } catch (_: Throwable) { null }
        if (native != null) return native
        return kotlinParse(data)
    }

    private external fun validateExtNative(data: ByteArray): ExtResult?

    // ---------------- fallback parser murni Kotlin (mirror Rust) ----------------

    private const val SCAN_CAP = 2 * 1024 * 1024

    private val ANTI_CHEAT_NEEDLES = arrayOf(
        "easyanticheat", "battleye", "npggnt", "nprotect.dll", "gameguard", "xigncode",
        "faceit.dll", "eseaclient", "vmprotect", "themida"
    )

    private fun le16(b: ByteArray, off: Int): Int = (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)
    private fun le32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun detectAntiCheat(data: ByteArray): Boolean {
        val cap = minOf(data.size, SCAN_CAP)
        val lower = String(data, 0, cap, Charsets.ISO_8859_1).lowercase()
        return ANTI_CHEAT_NEEDLES.any { lower.contains(it) }
    }

    /** Parse penuh tanpa JNI — kontrak sama dengan pe_validator::parse (Rust). */
    fun kotlinParse(data: ByteArray): ExtResult? {
        if (data.size < 64) return null
        if (data[0] != 'M'.code.toByte() || data[1] != 'Z'.code.toByte()) return null
        val lf = le32(data, 0x3C)
        if (lf <= 0 || lf + 24 > data.size) return null
        if (data[lf] != 'P'.code.toByte() || data[lf + 1] != 'E'.code.toByte() ||
            data[lf + 2] != 0.toByte() || data[lf + 3] != 0.toByte()
        ) return null
        val machine = le16(data, lf + 4)
        // Characteristics COFF = pe+4+18 = lf+22 (lf+20 = SizeOfOptionalHeader, salah)
        val characteristics = if (lf + 24 <= data.size) le16(data, lf + 22) else 0
        val opt = lf + 24
        val magic = le16(data, opt)
        val subsystem = if (opt + 70 <= data.size) le16(data, opt + 68) else 0
        val is64bit = magic == 0x20B
        val rvaCountOff = if (is64bit) 108 else 92
        val ddBase = if (is64bit) 112 else 96
        val numRva = if (opt + rvaCountOff + 4 <= data.size) le32(data, opt + rvaCountOff) else 0
        val hasClr = numRva > 14 && opt + ddBase + 14 * 8 + 4 <= data.size &&
            le32(data, opt + ddBase + 14 * 8) != 0
        return ExtResult(
            valid = true,
            machine = machine,
            subsystem = subsystem,
            size = data.size,
            is64bit = is64bit,
            isDLL = characteristics and 0x2000 != 0,
            hasCLR = hasClr,
            hasAntiCheat = detectAntiCheat(data),
            isConsole = subsystem == 3,
            isGUI = subsystem == 2
        )
    }

    /** Ciri khas file rusak untuk pesan konkret (mirror logika native, untuk pesan). */
    fun describeInvalid(data: ByteArray): String = when {
        data.isEmpty() -> "File 0 byte — bukan .exe"
        data.size < 64 -> "File terlalu kecil — bukan .exe"
        data[0] != 'M'.code.toByte() || data[1] != 'Z'.code.toByte() -> "Bukan file .exe yang valid (magic MZ tidak ada)"
        else -> "Header PE rusak"
    }
}

private object PeValidatorExtLoader {
    init {
        try { System.loadLibrary("exestart_jni") } catch (_: Throwable) {}
    }
}
