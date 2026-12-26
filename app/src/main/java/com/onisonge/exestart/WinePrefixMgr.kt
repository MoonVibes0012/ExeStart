package com.onisonge.exestart

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException

/** Mengelola WINEPREFIX + pencarian binary Wine/Box64 untuk Android 8+. */
class WinePrefixMgr(private val context: Context) {

    val prefixDir: File get() = File(context.filesDir, "prefix")
    val runtimeDir: File get() = File(context.filesDir, "wine")

    /** BH-41: laporan singkat hasil staging untuk dicetak ke log running. */
    @Volatile var stageReport: List<String> = emptyList()
        private set

    /**
     * Runtime Wine diisi dari jniLibs (nativeLibraryDir) atau `filesDir/wine`.
     * Mendukung binary WoW64 modern (`wine64` / `libwine64.so`) dan skema lama
     * (`wine` / `libwine.so`).
     * BH-41: hanya kandidat ELF AArch64 valid yang dipilih; file PE/MZ/simetrik
     * rusak dilewati agar execve tidak gagal ENOEXEC/EACCES tanpa jejak.
     */
    fun wineBinary(): File {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val stagedBin = File(runtimeDir, "bin/wine64")
        // BH-51: utamakan ELF valid di nativeLibraryDir — direktori ini dieksekusi
        // SELinux/noexec-friendly; salinan di filesDir bisa terkena mount noexec.
        val candidates = listOf(
            File(nativeDir, "libwine64.so"),
            File(nativeDir, "libwine.so"),
            stagedBin,
            File(runtimeDir, "bin/wine"),
            File(runtimeDir, "loader/wine"),
            File(runtimeDir, "wine"),
            File(runtimeDir, "aarch64-unix/wine"),
            File(runtimeDir, "lib/wine/aarch64-unix/wine")
        )
        candidates.firstOrNull { isValidElfAarch64(it) }?.let {
            try { it.setExecutable(true, true) } catch (_: Exception) {}
            return it
        }
        // Fallback: file ada tapi bukan ELF valid — biarkan diagnose JNI yang
        // menjelaskan penyebab (jangan pilih diam-diam binary rusak).
        val fallback = candidates.firstOrNull { it.exists() } ?: stagedBin
        if (!fallback.canExecute()) {
            try { fallback.setExecutable(true, true) } catch (_: Exception) {}
        }
        return fallback
    }

    /** BH-41: Box64 juga divalidasi ELF AArch64; staged `bin/box64` diprioritaskan.
     *  BH-69: tanpa kandidat valid → null (bukan file rusak yang akan diexecve 127). */
    fun box64Binary(): File? {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val staged = File(runtimeDir, "bin/box64")
        // BH-51: nativeLibraryDir lebih aman dari noexec filesDir; native lebih dulu.
        val candidates = listOf(
            File(nativeDir, "libbox64.so"),
            File(nativeDir, "libbox64-32.so"),
            staged,
            File(runtimeDir, "bin/box64-32")
        )
        candidates.firstOrNull { isValidElfAarch64(it) }?.let {
            try { it.setExecutable(true, true) } catch (_: Exception) {}
            return it
        }
        return null
    }

    /** BH-69: preflight membatalkan fork hanya saat tidak ada satupun runtime ELF valid. */
    fun hasValidRuntime(): Boolean =
        isValidElfAarch64(wineBinary()) || box64Binary() != null

    /** ELF64 little-endian AArch64 magic + e_machine (offset 18). Bukan ELF → false. */
    private fun isValidElfAarch64(f: File): Boolean {
        if (!f.isFile || f.length() < 20) return false
        return try {
            f.inputStream().use { s ->
                val b = ByteArray(20)
                if (s.read(b) != 20) return false
                b[0] == 0x7f.toByte() && b[1] == 0x45.toByte() && b[2] == 0x4c.toByte() && b[3] == 0x46.toByte() &&
                    b[4] == 0x02.toByte() && b[5] == 0x01.toByte() && // ELF64 · little-endian
                    b[18] == 0xb7.toByte() && b[19] == 0x00.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun ensurePrefix(): File {
        prefixDir.mkdirs()
        File(prefixDir, "drive_c").mkdirs()
        File(prefixDir, "drive_c/windows/temp").mkdirs()
        // BH-55: Box64 memakai HOME/TMPDIR prefix; folder ini harus ada sejak awal.
        File(prefixDir, "tmp").mkdirs()
        // BH-62: lokasi XDG/cache dipaksa ke prefix privat agar tidak keluar app.
        File(prefixDir, "cache").mkdirs()
        File(prefixDir, "xdg-data").mkdirs()
        return prefixDir
    }

    /**
     * BH-59: working directory privat untuk Wine/Box64. Tanpa ini proses mewarisi
     * folder file sumber (sering Downloads) dan bisa menulis trace/dump/cache ke
     * penyimpanan bersama; semua artefak run dikunci di filesDir aplikasi.
     */
    fun privateWorkDir(exe: File): File {
        val root = File(context.filesDir, "work")
        root.mkdirs()
        // BH-60: tidak menyimpan artefak run exe lain dari sesi sebelumnya.
        root.listFiles()?.forEach { it.deleteRecursively() }
        val safe = exe.name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        val dir = File(root, safe.ifBlank { "run" })
        dir.mkdirs()
        // BH-66: Box64 memakai HOME=workdir saat prefix kosong; TMPDIR/cache/xdg
        // harus ada sejak awal atau emulator gagal menulis file temp saat start.
        listOf("tmp", "cache", "xdg-data").forEach { File(dir, it).mkdirs() }
        return dir
    }

    /**
     * BH-59/BH-62: prefix Wine/Box64 dibuat ulang bersih setiap run. Aset besar
     * hanya ada di `filesDir/wine`; prefix, cache, work, dan trace tidak boleh
     * menumpuk dari run sebelumnya.
     */
    fun cleanVolatileRuntime(keepPrefix: Boolean = false) {
        pruneTransientArtifacts()
        if (!keepPrefix) {
            prefixDir.deleteRecursively()
        }
        val cleanRoots = if (keepPrefix) {
            listOf(
                File(prefixDir, "tmp"),
                File(prefixDir, "cache"),
                File(prefixDir, "xdg-data"),
                File(context.filesDir, "work"),
                context.cacheDir,
            )
        } else {
            listOf(
                prefixDir,
                File(prefixDir, "drive_c/windows/temp"),
                File(prefixDir, "tmp"),
                File(prefixDir, "cache"),
                File(prefixDir, "xdg-data"),
                File(context.filesDir, "work"),
                context.cacheDir,
            )
        }
        cleanRoots.forEach { root ->
            root.listFiles()?.forEach { it.deleteRecursively() }
            root.mkdirs()
        }
        if (!keepPrefix) {
            ensurePrefix()
        }
        listOf(
            "box64.trace", "box64.log", "wine.log", "wineserver.log",
            "core", "core.%d", "dump.txt", ".box64",
        ).forEach { name ->
            File(context.filesDir, name).delete()
            File(context.cacheDir, name).delete()
            File(runtimeDir, name).delete()
            File(prefixDir, name).delete()
        }
    }

    /**
     * BH-100: buang artefak volatile besar yang terbentuk saat run gagal/crash:
     * core dump (`core`, `core.<pid>`), log Wine/Box64, trace, dump `.dmp`, dan
     * jejak `.box64`. Disebut sebelum staging ulang (ensureRuntime) dan saat
     * Stop (cleanVolatileRuntime) agar akumulasi antar-run tidak memenuhi disk.
     */
    fun pruneTransientArtifacts() {
        val roots = listOf(runtimeDir, prefixDir, context.filesDir, context.cacheDir)
        val fixed = listOf(
            "core", "core.%d", "dump.txt", "wine.log", "box64.log",
            "box64.trace", "wineserver.log", ".box64"
        )
        roots.forEach { root ->
            if (!root.isDirectory) return@forEach
            fixed.forEach { name -> runCatching { File(root, name).delete() } }
            root.listFiles()?.forEach { f ->
                val drop = f.isFile && (
                    f.name.startsWith("core.") ||
                        f.name.endsWith(".log") ||
                        f.name.endsWith(".trace") ||
                        f.name.endsWith(".dmp") ||
                        f.name == ".box64"
                    )
                if (drop) runCatching { f.delete() }
            }
        }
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
        // BH-100: buang core/log/trace sisa run lama sebelum menyalin aset baru;
        // core dump dan log emulator bisa jadi puluhan–ratusan MB tiap crash.
        pruneTransientArtifacts()
        val marker = File(runtimeDir, ".synced")
        val expectedVersion = appVersionCode()
        if (!marker.exists() || marker.readText().trim() != expectedVersion) {
            // BH-68/BH-101: saat marker basi (versi APK berubah), buang seluruh
            // pohon staging runtime sebelum salin ulang; BH-68 sebelumnya hanya
            // membersihkan dua subfolder, DLL/alias layout lama dari build Wine
            // terdahulu bisa tertinggal dan membengkakkan filesDir. Bin/loader
            // dibangun ulang dari nativeLibraryDir oleh stageBinaryAndLibraries.
            runtimeDir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
            val assetsCopied = copyAssetsDir("wine", runtimeDir)
            if (!assetsCopied) {
                throw IOException("Gagal menyalin asset Wine; marker sync tidak ditulis")
            }
        }
        stageBinaryAndLibraries()
        // BH-121: jangan tandai runtime tersinkron sebelum binary ELF valid dan
        // staging selesai. Marker lama yang tertulis setelah copy sebagian bisa
        // membuat run berikutnya melewati pemulihan asset yang hilang.
        if (!hasValidRuntime()) {
            throw IOException("Runtime Wine/Box64 tidak valid setelah staging")
        }
        marker.writeText(expectedVersion)
        return runtimeDir
    }

    private fun appVersionCode(): String {
        return try {
            // BH-96: PackageInfo#versionCode deprecated sejak API 33; pakai
            // PackageInfoCompat (long versionCode) agar tidak ada warning compile
            // dan remain benar untuk versi > Int.MAX di rilis masa depan.
            val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
            PackageInfoCompat.getLongVersionCode(pkg).toString()
        } catch (_: Exception) {
            "unknown"
        }
    }

    private fun stageBinaryAndLibraries() {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val binDir = File(runtimeDir, "bin")
        val loaderDir = File(runtimeDir, "loader")
        val serverDir = File(runtimeDir, "server")
        val appFilesDir = context.filesDir
        listOf(
            binDir, loaderDir, serverDir,
            File(runtimeDir, "dlls/ntdll"),
            File(runtimeDir, "lib/wine"),
            File(runtimeDir, "lib/wine/aarch64-unix"),
            File(runtimeDir, "lib/wine/aarch64-windows"),
            File(runtimeDir, "aarch64-unix"),
            File(runtimeDir, "arm64"),
            File(runtimeDir, "lib/arm64"),
            File(appFilesDir, "loader"),
            File(appFilesDir, "server")
        ).forEach { it.mkdirs() }

        // BH-35: ntdll memilih wineloader relatif terhadap lokasinya.
        // Siapkan beberapa alias nama (wine/wine64) dan pola build-tree/install-tree
        // agar execv tidak jatuh ke path CI lama yang tidak ada di perangkat.
        val wineSource = listOf(
            File(nativeDir, "libwine64.so"),
            File(nativeDir, "libwine.so"),
            File(loaderDir, "wine"),
            File(binDir, "wine64")
        ).firstOrNull { it.isFile }
        val wineTargets = listOf(
            File(binDir, "wine64"),
            File(binDir, "wine"),
            File(loaderDir, "wine"),
            File(runtimeDir, "wine"),
            File(runtimeDir, "lib/wine/wine"),
            File(runtimeDir, "dlls/ntdll/wine"),
            File(runtimeDir, "aarch64-unix/wine"),
            File(runtimeDir, "lib/wine/aarch64-unix/wine"),
            File(appFilesDir, "loader/wine")
        )
        if (wineSource != null) {
            wineTargets.forEach { copyIfChanged(wineSource, it, executable = true) }
        }

        val serverSource = listOf(
            File(nativeDir, "libwineserver.so"),
            File(serverDir, "wineserver"),
            File(binDir, "wineserver")
        ).firstOrNull { it.isFile }
        val serverTargets = listOf(
            File(binDir, "wineserver"),
            File(serverDir, "wineserver"),
            File(loaderDir, "wineserver"),
            File(runtimeDir, "wineserver"),
            File(runtimeDir, "aarch64-unix/wineserver"),
            File(appFilesDir, "server/wineserver")
        )
        if (serverSource != null) {
            serverTargets.forEach { copyIfChanged(serverSource, it, executable = true) }
        }
        (wineTargets + serverTargets)
            .filter { it.exists() }
            .forEach { try { it.setExecutable(true, true) } catch (_: Exception) {} }

        val unixSource = File(runtimeDir, "aarch64-unix")
        if (unixSource.isDirectory) {
            val unixTargets = listOf(
                runtimeDir, binDir, loaderDir,
                File(runtimeDir, "dlls/ntdll"),
                File(runtimeDir, "lib/wine/aarch64-unix")
            )
            unixSource.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".so") }
                ?.forEach { so ->
                    unixTargets.forEach { dest -> copyIfChanged(so, File(dest, so.name)) }
                }
        }

        val windowsSource = File(runtimeDir, "aarch64-windows")
        val windowsTarget = File(runtimeDir, "lib/wine/aarch64-windows")
        if (windowsSource.isDirectory) {
            windowsSource.walkTopDown().filter { it.isFile }.forEach { f ->
                val relPath = f.relativeTo(windowsSource).path
                val dst = File(windowsTarget, relPath)
                dst.parentFile?.mkdirs()
                copyIfChanged(f, dst)
            }
        }

        // BH-41: alias wineserver bernama libwineserver.so (preferensi env
        // WINESERVER di Rust: <bin>/libwineserver.so).
        val wsNative = File(nativeDir, "libwineserver.so")
        if (wsNative.isFile) {
            copyIfChanged(wsNative, File(binDir, "libwineserver.so"), executable = true)
        }
        // BH-42: stage Box64 untuk fallback langsung PE x86/x86_64 saat Wine
        // tidak bisa mengeksekusi arsitektur tersebut.
        val boxSource = listOf(
            File(nativeDir, "libbox64.so"),
            File(nativeDir, "libbox64-32.so")
        ).firstOrNull { it.isFile }
        val boxTargets = listOf(File(binDir, "box64"), File(runtimeDir, "box64"))
        if (boxSource != null) {
            boxTargets.forEach { copyIfChanged(boxSource, it, executable = true) }
        }
        (boxTargets + listOf(File(binDir, "libwineserver.so")))
            .filter { it.exists() }
            .forEach { try { it.setExecutable(true, true) } catch (_: Exception) {} }

        // BH-41: verifikasi magic ELF setiap executable; binary rusak/simetrik
        // kosong tidak lolos diam — laporan dicetak ke log running.
        val report = mutableListOf<String>()
        val verify = (wineTargets + serverTargets + boxTargets + listOf(File(binDir, "libwineserver.so")))
            .distinct()
        verify.forEach { f ->
            if (f.exists()) {
                report.add(
                    if (isValidElfAarch64(f)) "stage OK   ${f.name} (${f.length()} B, elf-arm64)"
                    else "stage WARN ${f.name} (${f.length()} B, bukan ELF AArch64)"
                )
            }
        }
        stageReport = report
    }

    /**
     * BH-68 (optimasi Cycle 3): salin hanya bila berubah. Binary besar (box64
     * ±20 MB) tidak disalin ulang ke banyak alias pada setiap Start — cukup
     * bandingkan ukuran; untuk executable wajib magic ELF AArch64 valid di dst.
     */
    private fun copyIfChanged(src: File, dst: File, executable: Boolean = false) {
        if (!src.isFile) return
        if (dst.exists() && dst.length() == src.length()) {
            if (!executable || isValidElfAarch64(dst)) {
                if (executable) try { dst.setExecutable(true, true) } catch (_: Exception) {}
                return
            }
        }
        dst.parentFile?.mkdirs()
        try {
            src.copyTo(dst, overwrite = true)
            if (executable) dst.setExecutable(true, true)
        } catch (_: Exception) {}
    }

    private fun copyAssetsDir(assetPath: String, destDir: File): Boolean {
        var ok = true
        val children = try { context.assets.list(assetPath) ?: emptyArray() } catch (_: Exception) { emptyArray() }
        if (children.isEmpty()) {
            return try {
                context.assets.open(assetPath).use { input ->
                    destDir.parentFile?.mkdirs()
                    destDir.outputStream().use { output -> input.copyTo(output) }
                }
                true
            } catch (_: Exception) {
                false
            }
        }
        children.forEach { child ->
            val childAsset = if (assetPath.isEmpty()) child else "$assetPath/$child"
            val outFile = File(destDir, child)
            val grand = try { context.assets.list(childAsset) ?: emptyArray() } catch (_: Exception) { emptyArray() }
            if (grand.isNotEmpty()) {
                outFile.mkdirs()
                if (!copyAssetsDir(childAsset, outFile)) ok = false
            } else {
                outFile.parentFile?.mkdirs()
                try {
                    context.assets.open(childAsset).use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                } catch (_: Exception) {
                    ok = false
                }
            }
        }
        return ok
    }

    fun clearPrefix() {
        prefixDir.deleteRecursively()
        ensurePrefix()
    }
}
