package com.onisonge.exestart

import android.content.Context
import android.net.Uri
import java.io.File

/** Salin .exe dari SAF picker ke cache app, lalu validasi PE. */
class ExeFilePicker(private val context: Context) {

    fun import(uri: Uri): Pair<File, PeValidator.Result?> {
        val name = queryName(uri) ?: "import.exe"
        val dst = File(context.filesDir, "imported/$name")
        dst.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { ins ->
            dst.outputStream().use { ins.copyTo(it) }
        } ?: throw IllegalStateException("tidak bisa membuka dokumen")
        val bytes = dst.readBytes()
        val result = try { PeValidator.validate(bytes) } catch (e: Throwable) { null }
        return dst to result
    }

    private fun queryName(uri: Uri): String? =
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
}
