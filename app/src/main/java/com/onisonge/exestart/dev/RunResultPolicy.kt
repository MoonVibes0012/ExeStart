package com.onisonge.exestart.dev

/**
 * BH-121: kebijakan fallback Wine -> Box64.
 *
 * Exit code nonzero dari aplikasi (mis. installer atau game yang keluar dengan
 * kode error) tidak boleh dianggap sebagai kegagalan loader. Fallback hanya
 * untuk kegagalan start/exec yang jelas, sehingga exe tidak dijalankan ulang
 * setelah Wine berhasil memuatnya.
 */
object RunResultPolicy {
    const val MACHINE_X86_32 = 0x014C
    const val MACHINE_X86_64 = 0x8664

    fun isLoaderStartFailure(exitCode: Int): Boolean =
        exitCode == 126 || exitCode == 127

    fun shouldFallbackToBox64(
        exitCode: Int,
        machine: Int,
        box64Available: Boolean,
    ): Boolean =
        box64Available &&
            (machine == MACHINE_X86_32 || machine == MACHINE_X86_64) &&
            isLoaderStartFailure(exitCode)
}
