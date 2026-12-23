package com.onisonge.exestart

/** JNI bridge — implementasi native ada di libexestart_jni.so (native/rust/src/jni_export.rs). */
object ExeStartJni {
    val available: Boolean = try {
        System.loadLibrary("exestart_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    /** fork + exec wine/wine64 dalam process group sendiri, tunggu selesai.
     *  Return exit code (127 = exec gagal / binary tidak ada, 128+sig = signal). */
    external fun execWine(
        winePath: String, exePath: String, args: Array<String>,
        prefix: String, workDir: String?, stdoutFd: Int, stderrFd: Int
    ): Int

    /** Ukuran file rekursif (byte) dari Rust; batas kedalaman mengikuti pemakai. -1 bila native gagal. */
    external fun directorySizeBytes(path: String, maxDepth: Int): Long

    /** PID proses Wine aktif saat ini (0 jika tidak ada). */
    external fun activePid(): Int

    /** Kirim SIGTERM ke process group Wine aktif, tunggu singkat, lalu SIGKILL bila masih hidup. */
    external fun stopActive(): Int

    /** Kirim SIGTERM ke pid/process group wine tertentu (backward compat). */
    external fun stopPid(pid: Int): Int
}
