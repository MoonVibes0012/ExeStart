package com.onisonge.exestart.controller

/**
 * Mapping tombol virtual → kode yang dikirim ke native (Rust) → Wine (rev C).
 *
 * Konvensi event (kontrak JNI `gamepadEvent(type, code, value)`):
 *   type 0x01 = KEY (code = Android keycode, value 0/1)
 *   type 0x02 = AXIS (code = indeks axis, value -32768..32767; trigger 0..255)
 *   type 0x03 = BUTTON (code = bitmask XInput, value 0/1)
 *
 * Kode tombol mengikuti XINPUT_GAMEPAD_* (xinput.h):
 *   DPAD_UP 0x0001, DOWN 0x0002, LEFT 0x0004, RIGHT 0x0008,
 *   START 0x0010, BACK 0x0020, LS 0x0040, RS 0x0080,
 *   LB 0x0100, RB 0x0200, GUIDE 0x0400,
 *   A 0x1000, B 0x2000, X 0x4000, Y 0x8000.
 */
object VirtualControllerMapping {

    // ---- tipe event ----
    const val TYPE_KEY = 0x01
    const val TYPE_AXIS = 0x02
    const val TYPE_BUTTON = 0x03

    // ---- indeks axis (konvensi ExeStart; dipetakan ke XInput/DInput di rev C) ----
    const val AXIS_LX = 0
    const val AXIS_LY = 1
    const val AXIS_RX = 2
    const val AXIS_RY = 3
    const val AXIS_LT = 4
    const val AXIS_RT = 5

    // ---- kode tombol (XInput bitmask) ----
    const val BTN_DPAD_UP = 0x0001
    const val BTN_DPAD_DOWN = 0x0002
    const val BTN_DPAD_LEFT = 0x0004
    const val BTN_DPAD_RIGHT = 0x0008
    const val BTN_START = 0x0010
    const val BTN_BACK = 0x0020
    const val BTN_LS = 0x0040
    const val BTN_RS = 0x0080
    const val BTN_LB = 0x0100
    const val BTN_RB = 0x0200
    const val BTN_GUIDE = 0x0400
    const val BTN_A = 0x1000
    const val BTN_B = 0x2000
    const val BTN_X = 0x4000
    const val BTN_Y = 0x8000

    /** Nama tampilan untuk kode tombol (test screen + debug). */
    fun buttonName(code: Int): String = when (code) {
        BTN_DPAD_UP -> "DPAD_UP"; BTN_DPAD_DOWN -> "DPAD_DOWN"
        BTN_DPAD_LEFT -> "DPAD_LEFT"; BTN_DPAD_RIGHT -> "DPAD_RIGHT"
        BTN_START -> "START"; BTN_BACK -> "SELECT"
        BTN_LS -> "LS"; BTN_RS -> "RS"
        BTN_LB -> "LB"; BTN_RB -> "RB"; BTN_GUIDE -> "GUIDE"
        BTN_A -> "A"; BTN_B -> "B"; BTN_X -> "X"; BTN_Y -> "Y"
        else -> String.format("0x%04X", code)
    }

    fun axisName(code: Int): String = when (code) {
        AXIS_LX -> "LX"; AXIS_LY -> "LY"; AXIS_RX -> "RX"
        AXIS_RY -> "RY"; AXIS_LT -> "LT"; AXIS_RT -> "RT"
        else -> "AX$code"
    }

    fun eventName(type: Int): String = when (type) {
        TYPE_KEY -> "KEY"; TYPE_AXIS -> "AXIS"; TYPE_BUTTON -> "BUTTON"
        else -> "T$type"
    }

    /** Format event untuk log test: "BUTTON A=1". */
    fun describe(type: Int, code: Int, value: Int): String =
        when (type) {
            TYPE_KEY -> "KEY ${keyName(code)}=$value"
            TYPE_AXIS -> "AXIS ${axisName(code)}=$value"
            else -> "BUTTON ${buttonName(code)}=$value"
        }

    // ---- keyboard fallback (game non-gamepad): Android keycode ----
    const val KC_W = 51; const val KC_A = 29; const val KC_S = 47; const val KC_D = 32
    const val KC_UP = 19; const val KC_DOWN = 20; const val KC_LEFT = 21; const val KC_RIGHT = 22
    const val KC_SPACE = 62; const val KC_SHIFT_L = 59; const val KC_CTRL_L = 129
    const val KC_ENTER = 66; const val KC_ESC = 111; const val KC_TAB = 61; const val KC_E = 33

    private val keyNames = mapOf(
        KC_W to "W", KC_A to "A", KC_S to "S", KC_D to "D", KC_E to "E",
        KC_UP to "UP", KC_DOWN to "DOWN", KC_LEFT to "LEFT", KC_RIGHT to "RIGHT",
        KC_SPACE to "SPACE", KC_SHIFT_L to "SHIFT", KC_CTRL_L to "CTRL",
        KC_ENTER to "ENTER", KC_ESC to "ESC", KC_TAB to "TAB"
    )

    fun keyName(keycode: Int): String = keyNames[keycode] ?: "KC$keycode"
}
