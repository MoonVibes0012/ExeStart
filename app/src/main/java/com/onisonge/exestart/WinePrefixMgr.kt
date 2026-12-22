package com.onisonge.exestart

import android.content.Context
import java.io.File

/** Mengelola WINEPREFIX + pencarian binary Wine/Box64 untuk Android 8+. */
class WinePrefixMgr(private val context: Context) {

    val prefixDir: File get() = File(context.filesDir, "prefix")
    val runtimeDir: File get() = File(context.filesDir, "wine")

    /**
     * Runtime Wine diisi via jniLibs (nativeLibraryDir) atau fallback filesDir/wine/.
     * Mendukung nama binary modern WoW64 (`wine` / `libwine.so`) maupun `wine64` / `libwine64.so`.
     */
    fun wineBinary(): File {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val candidates = listOf(
            File(nativeDir, "libwine64.so"),
            File(nativeDir, "libwine.so"),
            File(runtimeDir, "libwine64.so"),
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

    /**
     * BH-32: salin aset `assets/wine/` (DLL `.so`, PE `.dll/.exe`, TIER.txt) ke
     * `filesDir/wine/` sekali saja. APK `assets/` dan `jniLibs/` tidak bisa dipakai
     * langsung sebagai prefix Wine oleh loader; WINEDLLPATH di Rust mengarah ke sini.
     * Dipanggil dari coroutine IO sebelum execWine.
     */
    @Synchronized
    fun ensureRuntime(): File {
        runtimeDir.mkdirs()
        val marker = File(runtimeDir, ".synced")
        if (!marker.exists()) {
            copyAssetsDir("wine", runtimeDir)
            runtimeDir.walkTopDown()
                .filter { it.isFile && (it.name == "libwineserver.so" || it.name == "libwine64.so" || it.name == "libwine.so") }
                .forEach { try { it.setExecutable(true, true) } catch (_: Exception) {} }
            marker.writeText("synced\n")
        }
        return runtimeDir
    }

    private fun copyAssetsDir(assetPath: String, destDir: File) {
        val children = try { context.assets.list(assetPath) ?: emptyArray() } catch (_: Exception) { emptyArray() }
        if (children.isEmpty()) {
            // Path ini berkas tunggal (AssetManager.list mengembalikan array kosong).
            try {
                context.assets.open(assetPath).use { input ->
                    destDir.parentFile?.mkdirs()
                    destDir.outputStream().use { output -> input.copyTo(output) }
                }
            } catch (_: Exception) {}
            return
        }
        children.forEach { child ->
            val childAsset = if (assetPath.isEmpty()) child else "$assetPath/$child"
            val outFile = File(destDir, child)
            val grand = try { context.assets.list(childAsset) ?: emptyArray() } catch (_: Exception) { emptyArray() }
            if (grand.isNotEmpty()) {
                outFile.mkdirs()
                copyAssetsDir(childAsset, outFile)
            } else {
                outFile.parentFile?.mkdirs()
                try {
                    context.assets.open(childAsset).use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun clearPrefix() {
        prefixDir.deleteRecursively()
        ensurePrefix()
    }
}
