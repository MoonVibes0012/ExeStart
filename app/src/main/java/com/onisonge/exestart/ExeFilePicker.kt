package com.onisonge.exestart

import android.content.Context
import android.net.Uri
import java.io.File

/** Salin .exe dari SAF picker ke app filesDir, lalu validasi PE extended (Rust).
 *  Untuk file besar, validasi membaca maksimal VALIDATE_READ_CAP (header + import
 *  heuristic ditemukan di bagian awal file; kontrak rev B — lihat EXE_COMPAT_MATRIX).
 */
class ExeFilePicker(private val context: Context) {

    data class ImportResult(
        val file: File,
        val ext: PeValidatorExt.ExtResult?,
        val invalidReason: String?
    )

    fun import(uri: Uri): ImportResult {
        val name = queryName(uri) ?: "import.exe"
        val dst = File(context.filesDir, "imported/$name")
        dst.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { ins ->
            dst.outputStream().use { ins.copyTo(it) }
        } ?: throw IllegalStateException("tidak bisa membuka dokumen")
        return analyze(dst)
    }

    /** Validasi ulang file lokal (dipakai import + Config). */
    fun analyze(dst: File): ImportResult {
        val fullSize = dst.length()
        if (fullSize > SIZE_LIMIT_MB * 1024 * 1024) {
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
        return ImportResult(dst, ext?.copy(size = fullSize.toInt()), reason)
    }

    private fun queryName(uri: Uri): String? =
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }

    companion object {
        const val SIZE_LIMIT_MB = 500
        const val VALIDATE_READ_CAP = 64L * 1024 * 1024
    }
}
