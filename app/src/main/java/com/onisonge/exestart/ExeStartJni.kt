package com.onisonge.exestart

/** JNI bridge — implementasi native ada di libexestart_jni.so (native/src/exestart_jni.c). */
object ExeStartJni {
    init { System.loadLibrary("exestart_jni") }

    /** fork + exec wine64, tunggu selesai. Return exit code (127 = exec gagal, 128+sig = signal). */
    external fun execWine(
        winePath: String, exePath: String, args: Array<String>,
        prefix: String, workDir: String?, stdoutFd: Int, stderrFd: Int
    ): Int

    /** Kirim SIGTERM ke pid wine. */
    external fun stopPid(pid: Int): Int
}
