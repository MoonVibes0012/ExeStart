package com.onisonge.exestart.controller

import org.junit.Assert.*
import org.junit.Test

/**
 * Serialisasi layout: JSON → ControllerLayout → JSON round-trip + edge cases
 * (JSON rusak, field tak dikenal, koordinat di luar rentang, preset file).
 */
class LayoutSerializationTest {

    @Test fun `round trip preserves all fields`() {
        val m = VirtualControllerMapping
        val layout = ControllerLayout(
            version = 1, name = "Test",
            controls = listOf(
                ControlSpec("LSTICK", "stick", 0.14f, 0.78f, axes = intArrayOf(m.AXIS_LY, m.AXIS_LX), click = m.BTN_LS),
                ControlSpec("A", "button", 0.9f, 0.6f, label = "A", code = m.BTN_A),
                ControlSpec("LT", "button", 0.3f, 0.1f, label = "LT", code = m.AXIS_LT, shape = "rrect", trigger = true),
                ControlSpec("DPAD_U", "dpad", 0.1f, 0.5f, code = m.BTN_DPAD_UP, shape = "arrow", dir = "up"),
                ControlSpec("KB", "action", 0.05f, 0.3f, action = "keyboard")
            )
        )
        val json = LayoutJson.toJson(layout)
        val back = LayoutJson.fromJson(json)!!
        assertEquals(layout.name, back.name)
        assertEquals(layout.version, back.version)
        assertEquals(layout.controls, back.controls)
    }

    @Test fun `corrupt json returns null`() {
        assertNull(LayoutJson.fromJson("{not json"))
        assertNull(LayoutJson.fromJson(""))
        assertNull(LayoutJson.fromJson("[]"))
        assertNull(LayoutJson.fromJson("{\"name\":123}"))
        assertNull(LayoutJson.fromJson("{\"name\":\"x\"}")) // tanpa controls
    }

    @Test fun `unknown fields tolerated missing fields default`() {
        val layout = LayoutJson.fromJson(
            "{\"version\":1,\"name\":\"X\",\"unknown\":42," +
                "\"controls\":[{\"id\":\"A\",\"type\":\"button\",\"x\":0.5,\"y\":0.5,\"future\":true}]}"
        )!!
        assertEquals(1, layout.controls.size)
        val a = layout.controls[0]
        assertEquals("", a.label); assertEquals(0, a.code)
        assertEquals("circle", a.shape); assertEquals(1.0f, a.sizeFactor)
        assertFalse(a.trigger)
    }

    @Test fun `coordinates clamped to view bounds`() {
        val layout = LayoutJson.fromJson(
            "{\"name\":\"X\",\"controls\":[{\"id\":\"A\",\"type\":\"button\",\"x\":5.0,\"y\":-3.0}]}"
        )!!
        assertEquals(0.98f, layout.controls[0].x)
        assertEquals(0.02f, layout.controls[0].y)
    }

    @Test fun `resolve produces touch targets at least 44dp`() {
        val layout = PresetCatalog.defaultXboxLayout()
        val resolved = layout.resolve(800f, 400f, 1.0f)
        assertTrue(resolved.isNotEmpty())
        for (rc in resolved) {
            // hit area ≥ 44dp (density netral: 400 unit lebar → 1 unit ≈ 1 "dp-ish")
            assertTrue("${rc.spec.id} hit ${rc.hitW}x${rc.hitH}",
                rc.hitW >= ControllerLayout.MIN_TOUCH_DP - 0.5f &&
                rc.hitH >= ControllerLayout.MIN_TOUCH_DP - 0.5f)
        }
    }

    @Test fun `resolve positions within view and scale multiplies size`() {
        val layout = PresetCatalog.defaultXboxLayout()
        val r1 = layout.resolve(800f, 400f, 1.0f).first { it.spec.id == "A" }
        val r2 = layout.resolve(800f, 400f, 1.5f).first { it.spec.id == "A" }
        assertTrue(r2.w > r1.w)
        assertTrue(r1.cx in 0f..800f && r1.cy in 0f..400f)
    }

    @Test fun `preset assets file parses if present`() {
        // CWD unit test = direktori modul (app/) — file asset proyek dibaca langsung.
        val f = java.io.File("src/main/assets/controller_presets.json")
        org.junit.Assume.assumeTrue("assets presets tidak ditemukan", f.exists())
        val presets = PresetCatalog.parsePresets(f.readText())
        assertEquals(setOf("xbox", "ps", "switch", "generic"), presets.keys)
        for ((name, layout) in presets) {
            assertTrue("$name kosong", layout.controls.isNotEmpty())
            assertNotNull("$name tanpa LSTICK", layout.control("LSTICK"))
            // kontrak: tombol selatan (XInput A) ada di setiap preset
            assertTrue("$name tanpa tombol A-slot",
                layout.controls.any { it.code == VirtualControllerMapping.BTN_A })
        }
    }

    @Test fun `catalog fallback works without assets`() {
        val fb = PresetCatalog.fallbackXboxOnly()
        assertTrue(fb.containsKey("xbox"))
        assertTrue(fb["xbox"]!!.controls.isNotEmpty())
    }

    // BH-90: parser angka ketat — token rusak tidak boleh diterima sebagai float kacau.
    @Test fun `strict number parser rejects malformed numeric tokens`() {
        assertNull(LayoutJson.fromJson(
            "{\"name\":\"X\",\"controls\":[{\"id\":\"A\",\"type\":\"button\",\"x\":1-2,\"y\":0.5}]}"))
        assertNull(LayoutJson.fromJson(
            "{\"name\":\"X\",\"controls\":[{\"id\":\"A\",\"type\":\"button\",\"x\":1.,\"y\":0.5}]}"))
        assertNull(LayoutJson.fromJson(
            "{\"name\":\"X\",\"controls\":[{\"id\":\"A\",\"type\":\"button\",\"x\":1e+,\"y\":0.5}]}"))
        assertNull(LayoutJson.fromJson(
            "{\"name\":\"X\",\"controls\":[{\"id\":\"A\",\"type\":\"button\",\"x\":,\"y\":0.5}]}"))
        assertNull(LayoutJson.fromJson(
            "{\"name\":\"X\",\"controls\":[{\"id\":\"A\",\"type\":\"button\",\"x\":-,\"y\":0.5}]}"))
        // Nilai valid (bulat, negatif, desimal, eksponen) tetap diterima.
        val ok = LayoutJson.fromJson(
            "{\"name\":\"X\",\"controls\":[{\"id\":\"A\",\"type\":\"button\"," +
                "\"x\":0.25,\"y\":-0.5,\"size\":1.25e0}]}")!!
        assertEquals(0.25f, ok.controls[0].x, 0.0001f)
        // y negatif lolos parser lalu dikunci ke batas bawah koord 0.02 oleh fromMap.
        assertEquals(0.02f, ok.controls[0].y, 0.0001f)
        assertEquals(1.25f, ok.controls[0].sizeFactor, 0.0001f)
    }

    // BH-91: hashCode harus mencakup seluruh field equals (termasuk axes IntArray).
    @Test fun `controlSpec equals and hashCode cover axes array`() {
        val a = ControlSpec("L", "stick", 0.1f, 0.1f, axes = intArrayOf(0, 1))
        val b = ControlSpec("L", "stick", 0.1f, 0.1f, axes = intArrayOf(0, 1))
        val c = ControlSpec("L", "stick", 0.1f, 0.1f, axes = intArrayOf(1, 0))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
        val set = HashSet<ControlSpec>().apply { add(a); add(b) }
        assertEquals(1, set.size)
    }
}
