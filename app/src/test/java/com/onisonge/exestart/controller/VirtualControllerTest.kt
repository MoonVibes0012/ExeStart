package com.onisonge.exestart.controller

import org.junit.Assert.*
import org.junit.Test

/**
 * VirtualControllerTest — core touch logic (pengganti mock MotionEvent):
 * event down/move/up "virtual" pada tombol/stick → assert event yang di-forward
 * ke sink (= jalur yang di-view diteruskan ke JNI GameControllerBridge).
 */
class VirtualControllerTest {

    private fun m() = VirtualControllerMapping

    private fun layout(): ControllerLayout = PresetCatalog.defaultXboxLayout()

    private fun resolved(w: Float = 800f, h: Float = 400f, scale: Float = 1f) =
        layout().resolve(w, h, scale)

    private class Collector {
        val events = ArrayList<Triple<Int, Int, Int>>()
        val actions = ArrayList<String>()
        val sink: (Int, Int, Int) -> Unit = { t, c, v -> events.add(Triple(t, c, v)) }
        val actionSink: (String, ResolvedControl) -> Unit = { a, _ -> actions.add(a) }
        fun pairs() = events.map { it.first to it.second }
        fun valuesOf(type: Int, code: Int) = events.filter { it.first == type && it.second == code }.map { it.third }
    }

    // ---------- tombol A ----------

    @Test fun `tap A sends button press then release`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val a = resolved().first { it.spec.id == "A" }
        assertTrue(r.onDown(0, a.cx, a.cy))
        r.onUp(0, a.cx, a.cy)
        assertEquals(listOf(
            Triple(m().TYPE_BUTTON, m().BTN_A, 1),
            Triple(m().TYPE_BUTTON, m().BTN_A, 0)), c.events)
    }

    @Test fun `touch outside controls is not handled`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        assertFalse(r.onDown(0, 400f, 200f)) // tengah layar kosong
        r.onUp(0, 400f, 200f)
        assertTrue(c.events.isEmpty())
    }

    @Test fun `trigger LT sends axis 255 then 0`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val lt = resolved().first { it.spec.id == "LT" }
        assertTrue(r.onDown(0, lt.cx, lt.cy))
        r.onUp(0, lt.cx, lt.cy)
        assertEquals(listOf(255, 0), c.valuesOf(m().TYPE_AXIS, m().AXIS_LT))
        assertFalse(c.pairs().contains(Pair(m().TYPE_BUTTON, 4)))
    }

    @Test fun `dpad up sends dpad_up code`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val up = resolved().first { it.spec.id == "DPAD_U" }
        assertTrue(r.onDown(0, up.cx, up.cy))
        r.onUp(0, up.cx, up.cy)
        assertEquals(listOf(1, 0), c.valuesOf(m().TYPE_BUTTON, m().BTN_DPAD_UP))
    }

    // ---------- stick ----------

    @Test fun `stick drag full right sends lx to max`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val ls = resolved().first { it.spec.id == "LSTICK" }
        r.onDown(0, ls.cx, ls.cy)
        val maxR = ls.w / 2f
        r.onMove(0, ls.cx + maxR, ls.cy)
        r.onUp(0, ls.cx + maxR, ls.cy)
        val lx = c.valuesOf(m().TYPE_AXIS, m().AXIS_LX)
        assertTrue("lx max: $lx", lx.contains(TouchRouter.AXIS_MAX))
        assertEquals("stick kembali 0 saat lepas", 0, lx.last())
    }

    @Test fun `stick deadzone snaps to zero`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val ls = resolved().first { it.spec.id == "LSTICK" }
        r.onDown(0, ls.cx, ls.cy)
        r.onMove(0, ls.cx + 2f, ls.cy) // 2px dari pusat → deadzone
        r.onUp(0, ls.cx + 2f, ls.cy)
        val lx = c.valuesOf(m().TYPE_AXIS, m().AXIS_LX)
        assertTrue(lx.contains(0))
    }

    @Test fun `stick tap without move sends LS click`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val ls = resolved().first { it.spec.id == "LSTICK" }
        r.onDown(0, ls.cx, ls.cy)
        r.onUp(0, ls.cx, ls.cy)
        assertEquals(listOf(1, 0), c.valuesOf(m().TYPE_BUTTON, m().BTN_LS))
    }

    // ---------- multi-touch ----------

    @Test fun `two pointers button plus stick simultaneously`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val a = resolved().first { it.spec.id == "A" }
        val ls = resolved().first { it.spec.id == "LSTICK" }
        assertTrue(r.onDown(0, a.cx, a.cy))     // pointer 0: A
        assertTrue(r.onDown(1, ls.cx, ls.cy))   // pointer 1: stick
        val maxR = ls.w / 2f
        r.onMove(1, ls.cx, ls.cy - maxR)        // stick ke atas penuh
        r.onUp(0, a.cx, a.cy)                   // lepas A
        r.onUp(1, ls.cx, ls.cy - maxR)          // lepas stick
        assertEquals(listOf(1, 0), c.valuesOf(m().TYPE_BUTTON, m().BTN_A))
        val ly = c.valuesOf(m().TYPE_AXIS, m().AXIS_LY)
        assertTrue("ly up: $ly", ly.contains(-TouchRouter.AXIS_MAX))
        assertEquals(0, ly.last())
    }

    @Test fun `button does not slide to neighbor on move`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val a = resolved().first { it.spec.id == "A" }
        val b = resolved().first { it.spec.id == "B" }
        r.onDown(0, a.cx, a.cy)
        r.onMove(0, b.cx, b.cy) // slide ke B — TIDAK boleh menekan B
        r.onUp(0, b.cx, b.cy)
        assertFalse(c.pairs().contains(Pair(m().TYPE_BUTTON, m().BTN_B)))
        assertEquals(listOf(1, 0), c.valuesOf(m().TYPE_BUTTON, m().BTN_A))
    }

    // ---------- aksi UI ----------

    @Test fun `action controls route to action sink not game sink`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val kb = resolved().first { it.spec.id == "KB" }
        val ex = resolved().first { it.spec.id == "EXIT" }
        r.onDown(0, kb.cx, kb.cy); r.onUp(0, kb.cx, kb.cy)
        r.onDown(1, ex.cx, ex.cy); r.onUp(1, ex.cx, ex.cy)
        assertEquals(listOf("keyboard", "exit"), c.actions)
        assertTrue(c.events.isEmpty())
    }

    // ---------- cancel & pressed state ----------

    @Test fun `cancel releases everything and zeroes sticks`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val a = resolved().first { it.spec.id == "A" }
        r.onDown(0, a.cx, a.cy)
        r.onCancel()
        assertEquals(listOf(1, 0), c.valuesOf(m().TYPE_BUTTON, m().BTN_A))
        assertTrue(r.pressedIds().isEmpty())
    }

    @Test fun `pressed ids reflect active touches`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val a = resolved().first { it.spec.id == "A" }
        r.onDown(0, a.cx, a.cy)
        assertTrue(r.pressedIds().contains("A"))
        r.onUp(0, a.cx, a.cy)
        assertFalse(r.pressedIds().contains("A"))
    }

    // ---------- last events log ----------

    @Test fun `last events log populated with descriptions`() {
        val c = Collector()
        val r = TouchRouter(resolved(), c.sink, c.actionSink)
        val a = resolved().first { it.spec.id == "A" }
        r.onDown(0, a.cx, a.cy)
        r.onUp(0, a.cx, a.cy)
        assertTrue(r.lastEvents.contains("BUTTON A=1"))
        assertTrue(r.lastEvents.contains("BUTTON A=0"))
    }
}
