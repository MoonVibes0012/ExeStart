package com.onisonge.exestart

import android.content.Context
import java.io.File

/** Mengelola WINEPREFIX + pencarian binary Wine/Box64 untuk Android 8+. */
class WinePrefixMgr(private val context: Context) {

    val prefixDir: File get() = File(context.filesDir, "prefix")
    val runtimeDir: File get() = File(context.filesDir, "wine")

    /**
     * Runtime Wine diisi via jniLibs (nativeLibraryDir) atau fallback filesDir/wine/bin/.
     * Mendukung nama binary modern WoW64 (`wine` / `libwine.so`) maupun `wine64` / `libwine64.so`.
     */
    fun wineBinary(): File {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val candidates = listOf(
            File(nativeDir, "libwine64.so"),
            File(nativeDir, "libwine.so"),
            File(runtimeDir, "bin/wine64"),
            File(runtimeDir, "bin/wine")
        )
        val found = candidates.firstOrNull { it.exists() }
        if (found != null) {
            if (found.absolutePath.startsWith(runtimeDir.absolutePath) && !found.canExecute()) {
                try { found.setExecutable(true, true) } catch (_: Exception) {}
            }
            return found
        }
        return File(runtimeDir, "bin/wine64")
    }

    fun box64Binary(): File? {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        return listOf(
            File(nativeDir, "libbox64.so"),
            File(nativeDir, "libbox64-32.so"),
            File(runtimeDir, "bin/box64")
        ).firstOrNull { it.exists() }
    }

    fun ensurePrefix(): File {
        prefixDir.mkdirs()
        File(prefixDir, "drive_c").mkdirs()
        File(prefixDir, "drive_c/windows/temp").mkdirs()
        return prefixDir
    }

    fun clearPrefix() {
        prefixDir.deleteRecursively()
        ensurePrefix()
    }
}
