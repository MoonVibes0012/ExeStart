package com.onisonge.exestart.controller

/**
 * Bridge JNI → native (Rust) untuk event gamepad virtual + gamepad fisik (rev C).
 * Library yang sama dengan ExeStartJni (libexestart_jni.so).
 *
 * Rev B: event masuk antrian di native (gamepad_state.rs) — konsumen = Wine XInput
 * bridge (rev C). Test mode membaca snapshot untuk preview real-time.
 */
object GameControllerBridge {
    var available = false
        private set

    init {
        try {
            System.loadLibrary("exestart_jni")
            available = true
        } catch (_: UnsatisfiedLinkError) {
            available = false // no-wine build tanpa native? — overlay tetap jalan, event dibuang
        }
    }

    /** type 0x01 KEY, 0x02 AXIS, 0x03 BUTTON. Return panjang antrian native. */
    external fun gamepadEvent(type: Int, code: Int, value: Int): Int

    /** Snapshot [LX, LY, RX, RY, LT, RT, buttonsBitmask, queueLen]. */
    external fun gamepadSnapshot(): IntArray

    /** Kosongkan antrian → IntArray triplet [type, code, value, ...]. */
    external fun drainGamepadEvents(): IntArray
}
