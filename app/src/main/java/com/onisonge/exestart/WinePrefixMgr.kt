package com.onisonge.exestart

import android.content.Context
import java.io.File

/** Mengelola WINEPREFIX + ekstrak runtime Wine/Box64 dari assets saat run pertama. */
class WinePrefixMgr(private val context: Context) {

    val prefixDir: File get() = File(context.filesDir, "prefix")
    val runtimeDir: File get() = File(context.filesDir, "wine")

    /** Runtime Wine (libwine64.so, libbox64.so) diisi via jniLibs — Android mengekstrak
     *  otomatis ke nativeLibraryDir; fallback: asset wine/ untuk DLL support files. */
    fun wineBinary(): File =
        File(context.applicationInfo.nativeLibraryDir, "libwine64.so")
            .takeIf { it.exists() }
            ?: File(runtimeDir, "bin/wine64")

    fun ensurePrefix(): File {
        prefixDir.mkdirs()
        File(prefixDir, "drive_c").mkdirs()
        if (!File(prefixDir, "system.reg").exists()) {
            // Minimal prefix: Wine wineboot akan melengkapi saat run pertama.
            File(prefixDir, "drive_c/windows/temp").mkdirs()
        }
        return prefixDir
    }

    fun clearPrefix() { prefixDir.deleteRecursively(); ensurePrefix() }
}
