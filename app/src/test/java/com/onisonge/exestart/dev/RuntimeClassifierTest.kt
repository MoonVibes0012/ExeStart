package com.onisonge.exestart.dev

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** BH-117: pemindai runtime/bahasa pada byte PE. */
class RuntimeClassifierTest {

    private fun bytes(vararg chunks: String): ByteArray {
        val out = ArrayList<Byte>()
        chunks.forEach { c -> c.toByteArray(Charsets.ISO_8859_1).forEach { out.add(it) } }
        return out.toByteArray()
    }

    @Test fun `MZ tanpa signature runtime jatuh ke Native C`() {
        val hits = RuntimeClassifier.scan(bytes("MZ", "this program does not import runtime dlls"))
        assertEquals(RuntimeFamily.NATIVE_C, hits.first().family)
    }

    @Test fun `deteksi dotnet lewat mscoree atau mscorlib`() {
        val hits = RuntimeClassifier.scan(bytes("MZ", "import mscoree.dll; _CorDMain entry"))
        assertTrue(hits.any { it.family == RuntimeFamily.DOT_NET })
        assertTrue(RuntimeFamily.DOT_NET.supported.not())
    }

    @Test fun `deteksi java lewat jvm atau class marker`() {
        val hits = RuntimeClassifier.scan(bytes("MZ", "launcher uses jvm.dll and Ljava/lang/Object"))
        assertTrue(hits.any { it.family == RuntimeFamily.JAVA })
    }

    @Test fun `deteksi python embedded`() {
        val hits = RuntimeClassifier.scan(bytes("MZ", "pyinstaller archive with python311.dll Py_Main"))
        assertTrue(hits.any { it.family == RuntimeFamily.PYTHON })
    }

    @Test fun `deteksi VB6 dan Delphi`() {
        assertTrue(RuntimeClassifier.scan(bytes("MZ", "msvbvm60.dll")).any { it.family == RuntimeFamily.VB6 })
        assertTrue(RuntimeClassifier.scan(bytes("MZ", "Delphi TPF0 System.Classes")).any { it.family == RuntimeFamily.DELPHI })
    }

    @Test fun `MSVC runtime ditandai didukung`() {
        val hits = RuntimeClassifier.scan(bytes("MZ", "vcruntime140.dll msvcp140.dll"))
        val msvc = hits.first { it.family == RuntimeFamily.MSVC }
        assertTrue(msvc.family.supported)
    }

    @Test fun `non-PE dilaporkan UNKNOWN tanpa klaim native`() {
        val hits = RuntimeClassifier.scan(bytes("not a pe file at all"))
        assertEquals(RuntimeFamily.UNKNOWN, hits.single().family)
    }

    @Test fun `pemindaian dibatasi batas byte aman`() {
        val big = ByteArray(200_000) { 0x41 } + "python3.dll".toByteArray()
        val hits = RuntimeClassifier.scan(big, maxBytes = 65_536)
        assertFalse(hits.any { it.family == RuntimeFamily.PYTHON })
    }

    @Test fun `BH-120 semua runtime tak didukung punya advice non-kosong`() {
        RuntimeFamily.entries.filter { !it.supported }.forEach { family ->
            assertTrue("advice kosong untuk ${family.label}", family.advice.isNotBlank())
        }
    }

    @Test fun `BH-120 unsupportedAdvice hanya untuk runtime tak didukung`() {
        val hits = RuntimeClassifier.scan(
            bytes("MZ", "mscoree.dll jvm.dll python311.dll vcruntime140.dll")
        )
        val advice = RuntimeClassifier.unsupportedAdvice(hits)
        assertEquals(3, advice.size)
        assertTrue(advice.all { it.contains(":") })
        assertTrue(advice.none { it.startsWith(RuntimeFamily.MSVC.label) })
    }
}
