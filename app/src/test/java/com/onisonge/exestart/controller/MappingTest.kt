package com.onisonge.exestart.controller

import org.junit.Assert.*
import org.junit.Test

/**
 * Mapping test — kontrak kode XInput/axis/key yang dikirim ke native (→ Wine rev C).
 * Xbox A → 0x1000 dst. WAJIB stabil (backward compat dengan jni_export.rs).
 */
class MappingTest {

    private val m = VirtualControllerMapping

    @Test fun `xbox face buttons match xinput bitmask`() {
        assertEquals(0x1000, m.BTN_A)
        assertEquals(0x2000, m.BTN_B)
        assertEquals(0x4000, m.BTN_X)
        assertEquals(0x8000, m.BTN_Y)
        assertEquals("A", m.buttonName(m.BTN_A))
        assertEquals("B", m.buttonName(m.BTN_B))
        assertEquals("X", m.buttonName(m.BTN_X))
        assertEquals("Y", m.buttonName(m.BTN_Y))
    }

    @Test fun `dpad start select shoulders thumbs guide`() {
        assertEquals(0x0001, m.BTN_DPAD_UP)
        assertEquals(0x0002, m.BTN_DPAD_DOWN)
        assertEquals(0x0004, m.BTN_DPAD_LEFT)
        assertEquals(0x0008, m.BTN_DPAD_RIGHT)
        assertEquals(0x0010, m.BTN_START)
        assertEquals(0x0020, m.BTN_BACK)
        assertEquals(0x0040, m.BTN_LS)
        assertEquals(0x0080, m.BTN_RS)
        assertEquals(0x0100, m.BTN_LB)
        assertEquals(0x0200, m.BTN_RB)
        assertEquals(0x0400, m.BTN_GUIDE)
    }

    @Test fun `axis indices stable`() {
        assertEquals(0, m.AXIS_LX); assertEquals(1, m.AXIS_LY)
        assertEquals(2, m.AXIS_RX); assertEquals(3, m.AXIS_RY)
        assertEquals(4, m.AXIS_LT); assertEquals(5, m.AXIS_RT)
    }

    @Test fun `event types`() {
        assertEquals(0x01, m.TYPE_KEY)
        assertEquals(0x02, m.TYPE_AXIS)
        assertEquals(0x03, m.TYPE_BUTTON)
    }

    @Test fun `describe formats`() {
        assertEquals("BUTTON A=1", m.describe(m.TYPE_BUTTON, m.BTN_A, 1))
        assertEquals("AXIS LX=-32767", m.describe(m.TYPE_AXIS, m.AXIS_LX, -32767))
        assertEquals("AXIS LT=255", m.describe(m.TYPE_AXIS, m.AXIS_LT, 255))
        assertEquals("KEY W=1", m.describe(m.TYPE_KEY, m.KC_W, 1))
    }

    @Test fun `unknown codes format hex`() {
        assertEquals("0x0007", m.buttonName(0x0007))
        assertEquals("AX9", m.axisName(9))
    }

    @Test fun `keycodes for keyboard fallback`() {
        assertEquals("W", m.keyName(m.KC_W))
        assertEquals("SPACE", m.keyName(m.KC_SPACE))
        assertEquals("ESC", m.keyName(m.KC_ESC))
    }
}
