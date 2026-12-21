package com.onisonge.exestart

/** Validator header PE — logika native di exestart_jni.c (MZ → e_lfanew → PE\0\0 → Machine). */
object PeValidator {
    data class Result(val valid: Boolean, val machine: Int, val subsystem: Int, val size: Int) {
        val archName: String? = when (machine) {
            0x8664 -> "x86_64 · PE32+"
            0x014C -> "x86 · PE32"
            0xAA64 -> "ARM64 · PE32+"
            0xA641 -> "ARM64EC · PE32+"
            0x01C4 -> "ARMv7 Thumb-2 · PE32"
            else -> null
        }
        val isSupported: Boolean get() = machine == 0x8664 || machine == 0x014C || machine == 0xAA64 || machine == 0xA641
    }

    external fun validate(data: ByteArray): Result?
}
