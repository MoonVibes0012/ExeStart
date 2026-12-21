package com.onisonge.exestart

/**
 * Validator PE extended (rev B) — implementasi native pindah ke Rust
 * (native/rust/src/pe_validator.rs → jni_export.rs). Signature lama
 * PeValidator.validate tetap utuh (backward compat); ini fitur tambahan.
 *
 * Kontrak arsitektur: 0x8664 (x86_64) · 0x014C (x86) · 0xAA64 (ARM64).
 */
object PeValidatorExt {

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

    external fun validateExt(data: ByteArray): ExtResult?

    /** Ciri khas file rusak untuk pesan konkret (mirror logika native, untuk pesan). */
    fun describeInvalid(data: ByteArray): String = when {
        data.isEmpty() -> "File 0 byte — bukan .exe"
        data.size < 64 -> "File terlalu kecil — bukan .exe"
        data[0] != 'M'.code.toByte() || data[1] != 'Z'.code.toByte() -> "Bukan file .exe yang valid (magic MZ tidak ada)"
        else -> "Header PE rusak"
    }
}
