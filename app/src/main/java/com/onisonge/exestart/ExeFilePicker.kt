package com.onisonge.exestart

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * Salin .exe dari SAF picker ke app filesDir, lalu validasi PE extended (Rust).
 * - Sanitasi nama file (hindari path traversal & karakter invalid)
 * - Cek batas ukuran sebelum/saat menyalin (streaming cap, tidak membebani storage)
 * - Hapus file jika hasil validasi PE tidak valid
 * - `loadExisting()` memuat ulang daftar .exe yang sudah di-import saat app dibuka kembali
 */
class ExeFilePicker(private val context: Context) {

    data class ImportResult(
        val file: File,
        val ext: PeValidatorExt.ExtResult?,
        val invalidReason: String?
    )

    private val importDir: File get() = File(context.filesDir, "imported")

    fun import(uri: Uri): ImportResult {
        val rawName = queryName(uri) ?: "import.exe"
        val safeName = sanitizeName(rawName)
        val limitBytes = SIZE_LIMIT_MB.toLong() * 1024L * 1024L

        // Cek ukuran metadata SAF sebelum menyalin (jika tersedia)
        val reportedSize = querySize(uri)
        if (reportedSize != null && reportedSize > limitBytes) {
            return ImportResult(File(importDir, safeName), null, "File > $SIZE_LIMIT_MB MB")
        }

        importDir.mkdirs()
        val dst = uniqueDest(safeName)
        try {
            var copied = 0L
            val buf = ByteArray(64 * 1024)
            context.contentResolver.openInputStream(uri)?.use { ins ->
                dst.outputStream().use { outs ->
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        copied += n
                        if (copied > limitBytes) {
                            throw IllegalStateException("File > $SIZE_LIMIT_MB MB")
                        }
                        outs.write(buf, 0, n)
                    }
                }
            } ?: throw IllegalStateException("tidak bisa membuka dokumen")
        } catch (e: Exception) {
            dst.delete()
            return ImportResult(dst, null, e.message ?: "Import gagal")
        }

        val res = analyze(dst)
        if (res.ext?.valid != true) {
            dst.delete()
        }
        return res
    }

    /** Muat ulang file .exe valid yang sebelumnya sudah di-import. */
    fun loadExisting(): List<ImportResult> {
        val files = importDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase() }
            ?: return emptyList()
        return files.mapNotNull { f ->
            val r = analyze(f)
            if (r.ext?.valid == true) r else null
        }
    }

    /** Validasi ulang file lokal (dipakai import + Config). */
    fun analyze(dst: File): ImportResult {
        val fullSize = dst.length()
        val limitBytes = SIZE_LIMIT_MB.toLong() * 1024L * 1024L
        if (fullSize > limitBytes) {
            return ImportResult(dst, null, "File > $SIZE_LIMIT_MB MB")
        }
        val cap = minOf(fullSize, VALIDATE_READ_CAP).toInt()
        val bytes = dst.inputStream().use { ins ->
            val buf = ByteArray(cap)
            var off = 0
            while (off < cap) {
                val r = ins.read(buf, off, cap - off)
                if (r < 0) break
                off += r
            }
            buf.copyOf(off)
        }
        val ext = try { PeValidatorExt.validateExt(bytes) } catch (_: Throwable) { null }
        val reason = if (ext?.valid != true) PeValidatorExt.describeInvalid(bytes) else null
        val safeSize = fullSize.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return ImportResult(dst, ext?.copy(size = safeSize), reason)
    }

    private fun sanitizeName(raw: String): String {
        val base = File(raw).name.trim()
        val cleaned = base.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim('.')
        return when {
            cleaned.isEmpty() -> "import.exe"
            !cleaned.lowercase().endsWith(".exe") -> "$cleaned.exe"
            else -> cleaned
        }
    }

    private fun uniqueDest(name: String): File {
        val candidate = File(importDir, name)
        if (!candidate.exists()) return candidate
        val stem = name.removeSuffix(".exe").removeSuffix(".EXE")
        var i = 1
        while (true) {
            val next = File(importDir, "${stem}_$i.exe")
            if (!next.exists()) return next
            i++
        }
    }

    private fun queryName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }

    private fun querySize(uri: Uri): Long? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && c.moveToFirst() && !c.isNull(idx)) c.getLong(idx) else null
        }

    companion object {
        const val SIZE_LIMIT_MB = 500
        // BH-106: validasi hanya membaca 2 MiB pertama — header PE kecil dan
        // pemindaian anti-cheat native Kotlin/Rust juga dibatasi SCAN_CAP 2 MiB.
        // Dulu 64 MiB dibaca utuh ke heap saat import dan saat memuat ulang
        // seluruh daftar file; banyak .exe besar sekaligus bisa memicu GC/OOM
        // dan pembacaan IO yang tidak perlu. Ukuran lengkap tetap dari length().
        const val VALIDATE_READ_CAP = 2L * 1024L * 1024L
    }
}
