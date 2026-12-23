package com.onisonge.exestart

import android.content.Context
import java.io.File

/** Mengelola WINEPREFIX + pencarian binary Wine/Box64 untuk Android 8+. */
class WinePrefixMgr(private val context: Context) {

    val prefixDir: File get() = File(context.filesDir, "prefix")
    val runtimeDir: File get() = File(context.filesDir, "wine")

    /**
     * Runtime Wine diisi dari jniLibs (nativeLibraryDir) atau `filesDir/wine`.
     * Mendukung binary WoW64 modern (`wine64` / `libwine64.so`) dan skema lama
     * (`wine` / `libwine.so`).
     */
    fun wineBinary(): File {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val stagedBin = File(runtimeDir, "bin/wine64")
        if (stagedBin.exists()) {
            try { stagedBin.setExecutable(true, true) } catch (_: Exception) {}
            return stagedBin
        }
        val candidates = listOf(
            File(nativeDir, "libwine64.so"),
            File(nativeDir, "libwine.so"),
            File(runtimeDir, "bin/wine64"),
            File(runtimeDir, "bin/wine"),
            File(runtimeDir, "loader/wine")
        )
        val found = candidates.firstOrNull { it.exists() }
        if (found != null) {
            if (!found.canExecute()) {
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
     * BH-32/BH-33: salin isi `assets/wine/` ke `filesDir/wine`, lalu rapikan ke
     * beberapa tata letak yang dicari loader Wine:
     *  - `bin/wine64` + `bin/wineserver`
     *  - `loader/wine`
     *  - `dlls/ntdll/ntdll.so`
     *  - `lib/wine/aarch64-unix|windows/`
     *  - salinan `ntdll.so` Unix di folder binary saat `dlopen` memakai path relatif.
     * APK `assets/` dan `jniLibs/` tidak dapat langsung dipakai sebagai prefix Wine.
     */
    @Synchronized
    fun ensureRuntime(): File {
        runtimeDir.mkdirs()
        val marker = File(runtimeDir, ".synced")
        val expectedVersion = appVersionCode()
        if (!marker.exists() || marker.readText().trim() != expectedVersion) {
            copyAssetsDir("wine", runtimeDir)
            marker.writeText(expectedVersion)
        }
        stageBinaryAndLibraries()
        return runtimeDir
    }

    private fun appVersionCode(): String {
        return try {
            context.packageManager
                .getPackageInfo(context.packageName, 0)
                .versionCode
                .toString()
        } catch (_: Exception) {
            "unknown"
        }
    }

    private fun stageBinaryAndLibraries() {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val binDir = File(runtimeDir, "bin")
        val loaderDir = File(runtimeDir, "loader")
        listOf(
            binDir, loaderDir,
            File(runtimeDir, "dlls/ntdll"),
            File(runtimeDir, "lib/wine/aarch64-unix"),
            File(runtimeDir, "lib/wine/aarch64-windows"),
            File(runtimeDir, "arm64"),
            File(runtimeDir, "lib/arm64")
        ).forEach { it.mkdirs() }

        val stagedWine = File(binDir, "wine64")
        val stagedServer = File(binDir, "wineserver")
        copyIfMissing(File(nativeDir, "libwine64.so"), stagedWine, overwrite = true)
        copyIfMissing(File(nativeDir, "libwine64.so"), File(loaderDir, "wine"), overwrite = true)
        copyIfMissing(File(nativeDir, "libwineserver.so"), stagedServer, overwrite = true)
        listOf(stagedWine, stagedServer, File(loaderDir, "wine"))
            .filter { it.exists() }
            .forEach { try { it.setExecutable(true, true) } catch (_: Exception) {} }

        val unixSource = File(runtimeDir, "aarch64-unix")
        if (unixSource.isDirectory) {
            val unixTargets = listOf(
                runtimeDir, binDir, loaderDir,
                File(runtimeDir, "dlls/ntdll"),
                File(runtimeDir, "lib/wine/aarch64-unix"),
                File(runtimeDir, "arm64"),
                File(runtimeDir, "lib/arm64")
            )
            unixSource.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".so") }
                ?.forEach { so ->
                    unixTargets.forEach { dest -> copyIfMissing(so, File(dest, so.name)) }
                }
        }

        val windowsSource = File(runtimeDir, "aarch64-windows")
        val windowsTarget = File(runtimeDir, "lib/wine/aarch64-windows")
        if (windowsSource.isDirectory) {
            windowsSource.walkTopDown().filter { it.isFile }.forEach { f ->
                val relPath = f.relativeTo(windowsSource).path
                val dst = File(windowsTarget, relPath)
                dst.parentFile?.mkdirs()
                copyIfMissing(f, dst)
            }
        }
    }

    private fun copyIfMissing(src: File, dst: File, overwrite: Boolean = false) {
        if (!src.isFile) return
        if (dst.exists() && !overwrite) return
        dst.parentFile?.mkdirs()
        try {
            src.copyTo(dst, overwrite = overwrite)
        } catch (_: Exception) {}
    }

    private fun copyAssetsDir(assetPath: String, destDir: File) {
        val children = try { context.assets.list(assetPath) ?: emptyArray() } catch (_: Exception) { emptyArray() }
        if (children.isEmpty()) {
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
