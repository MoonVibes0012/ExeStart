package com.onisonge.exestart.controller

import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Router touch → event gamepad (logika murni, tanpa kelas Android — testable JVM).
 *
 * Peningkatan logika game-feel:
 * - 8-way D-Pad diagonal sliding: menggeser jempol di area D-Pad mulus berpindah
 *   arah kardinal maupun diagonal (UP+RIGHT, DOWN+LEFT, dll) tanpa melepas jari.
 * - Radial (circular) deadzone + rescaling halus pada analog stick sehingga tidak
 *   ada snapping kasar di sumbu X/Y.
 * - Haptic hook opsional ([hapticSink]) saat tombol ditekan/dilepas.
 * - Multi-touch aman & release penuh pada onCancel().
 */
class TouchRouter(
    private var controls: List<ResolvedControl>,
    private val sink: (type: Int, code: Int, value: Int) -> Unit,
    private val actionSink: (action: String, spec: ResolvedControl) -> Unit = { _, _ -> },
    private val hapticSink: (strong: Boolean) -> Unit = {}
) {

    class StickState(val axisV: Int, val axisH: Int, val thumbX: Float, val thumbY: Float)

    private val active = HashMap<Int, Target>()
    private val dpadActiveBits = HashMap<Int, Int>() // pointerId → bitmask D-Pad aktif
    private val stickStates = HashMap<String, StickState>()

    /** Event terakhir per kontrol (untuk debug/test). */
    val lastEvents = ArrayDeque<String>(MAX_LOG)

    private class Target(val rc: ResolvedControl, val startX: Float, val startY: Float) {
        var moved = false
    }

    fun updateControls(newControls: List<ResolvedControl>) {
        controls = newControls
    }

    fun onDown(pointerId: Int, x: Float, y: Float): Boolean {
        val rc = hit(x, y) ?: return false
        active[pointerId] = Target(rc, x, y)
        when (rc.spec.type) {
            "button" -> {
                press(rc, 1)
                hapticSink(false)
            }
            "dpad" -> {
                val bits = computeDpadMask(x, y, rc)
                dpadActiveBits[pointerId] = bits
                emitDpadDelta(0, bits)
                hapticSink(false)
            }
            "action" -> {
                hapticSink(true)
                actionSink(rc.spec.action, rc)
            }
            "stick" -> {
                // down di dalam deadzone → 0; nilai dikirim saat move
            }
        }
        return true
    }

    fun onMove(pointerId: Int, x: Float, y: Float) {
        val t = active[pointerId] ?: return
        if (dist(t.startX, t.startY, x, y) > MOVE_SLOP) t.moved = true

        when (t.rc.spec.type) {
            "stick" -> {
                val (axisV, axisH) = axesOf(t.rc)
                val maxR = t.rc.w / 2f
                var dx = x - t.rc.cx
                var dy = y - t.rc.cy
                val len = sqrt(dx * dx + dy * dy)
                if (len > maxR && len > 0f) {
                    dx = dx / len * maxR
                    dy = dy / len * maxR
                }
                val normMag = if (maxR > 0f) (len / maxR).coerceIn(0f, 1f) else 0f
                val (v, h) = if (normMag < RADIAL_DEADZONE || len <= 0f) {
                    0 to 0
                } else {
                    // Rescale radial [DEADZONE..1] → [0..1] agar respons halus
                    val rescaled = ((normMag - RADIAL_DEADZONE) / (1f - RADIAL_DEADZONE)).coerceIn(0f, 1f)
                    val angle = atan2(dy, dx)
                    val outH = (cos(angle) * rescaled * AXIS_MAX).roundToInt().coerceIn(-AXIS_MAX, AXIS_MAX)
                    val outV = (sin(angle) * rescaled * AXIS_MAX).roundToInt().coerceIn(-AXIS_MAX, AXIS_MAX)
                    outV to outH
                }
                stickStates[t.rc.spec.id] = StickState(v, h, dx, dy)
                emit(VirtualControllerMapping.TYPE_AXIS, axisV, v)
                emit(VirtualControllerMapping.TYPE_AXIS, axisH, h)
            }
            "dpad" -> {
                val prevBits = dpadActiveBits[pointerId] ?: 0
                val nextBits = computeDpadMask(x, y, t.rc)
                if (nextBits != prevBits) {
                    dpadActiveBits[pointerId] = nextBits
                    emitDpadDelta(prevBits, nextBits)
                    if (nextBits != 0) hapticSink(false)
                }
            }
        }
    }

    fun onUp(pointerId: Int, x: Float, y: Float) {
        val t = active.remove(pointerId) ?: return
        when (t.rc.spec.type) {
            "button" -> release(t.rc)
            "dpad" -> {
                val prevBits = dpadActiveBits.remove(pointerId) ?: 0
                emitDpadDelta(prevBits, 0)
            }
            "stick" -> {
                if (!t.moved && dist(t.startX, t.startY, x, y) < TAP_SLOP) {
                    if (t.rc.spec.click != 0) {
                        hapticSink(true)
                        emit(VirtualControllerMapping.TYPE_BUTTON, t.rc.spec.click, 1)
                        emit(VirtualControllerMapping.TYPE_BUTTON, t.rc.spec.click, 0)
                    }
                }
                val (axisV, axisH) = axesOf(t.rc)
                emit(VirtualControllerMapping.TYPE_AXIS, axisV, 0)
                emit(VirtualControllerMapping.TYPE_AXIS, axisH, 0)
                stickStates.remove(t.rc.spec.id)
            }
            "action" -> {}
        }
    }

    fun onCancel() {
        val ids = active.keys.toList()
        for (pid in ids) onUp(pid, 0f, 0f)
        for ((_, bits) in dpadActiveBits) emitDpadDelta(bits, 0)
        dpadActiveBits.clear()
        for (id in stickStates.keys.toList()) {
            controls.firstOrNull { it.spec.id == id }?.let {
                val (v, h) = axesOf(it)
                emit(VirtualControllerMapping.TYPE_AXIS, v, 0)
                emit(VirtualControllerMapping.TYPE_AXIS, h, 0)
            }
        }
        stickStates.clear()
    }

    fun stickState(id: String): StickState? = stickStates[id]

    /** Kontrol yang sedang ditekan (termasuk diagonal D-Pad untuk highlight multi-arah). */
    fun pressedIds(): Set<String> {
        val out = HashSet<String>()
        var combinedDpad = 0
        for (bits in dpadActiveBits.values) combinedDpad = combinedDpad or bits
        for (t in active.values) {
            if (t.rc.spec.type != "dpad") out.add(t.rc.spec.id)
        }
        if (combinedDpad != 0) {
            for (rc in controls) {
                if (rc.spec.type == "dpad" && (rc.spec.code and combinedDpad) != 0) {
                    out.add(rc.spec.id)
                }
            }
        }
        return out
    }

    /** Hitung bitmask D-Pad 8-arah dari pusat seluruh grup D-Pad. */
    private fun computeDpadMask(x: Float, y: Float, fallback: ResolvedControl): Int {
        val dpadGroup = controls.filter { it.spec.type == "dpad" }
        if (dpadGroup.size < 4) return fallback.spec.code
        val cx = dpadGroup.map { it.cx }.average().toFloat()
        val cy = dpadGroup.map { it.cy }.average().toFloat()
        val radius = dpadGroup.maxOf { dist(cx, cy, it.cx, it.cy) }.coerceAtLeast(1f)
        val dx = x - cx
        val dy = y - cy
        val d = sqrt(dx * dx + dy * dy)
        if (d < radius * DPAD_CENTER_DEADZONE) return 0

        // Bagi lingkaran 360° menjadi 8 sektor (45° per sektor) untuk diagonal mulus
        val deg = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 360.0) % 360.0)
        return when {
            deg >= 337.5 || deg < 22.5 -> VirtualControllerMapping.BTN_DPAD_RIGHT
            deg < 67.5 -> VirtualControllerMapping.BTN_DPAD_RIGHT or VirtualControllerMapping.BTN_DPAD_DOWN
            deg < 112.5 -> VirtualControllerMapping.BTN_DPAD_DOWN
            deg < 157.5 -> VirtualControllerMapping.BTN_DPAD_LEFT or VirtualControllerMapping.BTN_DPAD_DOWN
            deg < 202.5 -> VirtualControllerMapping.BTN_DPAD_LEFT
            deg < 247.5 -> VirtualControllerMapping.BTN_DPAD_LEFT or VirtualControllerMapping.BTN_DPAD_UP
            deg < 292.5 -> VirtualControllerMapping.BTN_DPAD_UP
            else -> VirtualControllerMapping.BTN_DPAD_RIGHT or VirtualControllerMapping.BTN_DPAD_UP
        }
    }

    private fun emitDpadDelta(prevBits: Int, nextBits: Int) {
        val allDirs = intArrayOf(
            VirtualControllerMapping.BTN_DPAD_UP,
            VirtualControllerMapping.BTN_DPAD_DOWN,
            VirtualControllerMapping.BTN_DPAD_LEFT,
            VirtualControllerMapping.BTN_DPAD_RIGHT
        )
        for (bit in allDirs) {
            val wasOn = (prevBits and bit) != 0
            val isOn = (nextBits and bit) != 0
            if (wasOn != isOn) {
                emit(VirtualControllerMapping.TYPE_BUTTON, bit, if (isOn) 1 else 0)
            }
        }
    }

    private fun hit(x: Float, y: Float): ResolvedControl? =
        controls.lastOrNull { it.contains(x, y) }

    private fun press(rc: ResolvedControl, value: Int) {
        val spec = rc.spec
        if (spec.trigger) {
            emit(VirtualControllerMapping.TYPE_AXIS, spec.code, TRIGGER_ON)
        } else if (spec.code != 0) {
            emit(VirtualControllerMapping.TYPE_BUTTON, spec.code, value)
        }
    }

    private fun release(rc: ResolvedControl) {
        val spec = rc.spec
        if (spec.trigger) {
            emit(VirtualControllerMapping.TYPE_AXIS, spec.code, 0)
        } else if (spec.code != 0) {
            emit(VirtualControllerMapping.TYPE_BUTTON, spec.code, 0)
        }
    }

    private fun axesOf(rc: ResolvedControl): Pair<Int, Int> {
        val ax = rc.spec.axes ?: intArrayOf(VirtualControllerMapping.AXIS_LY, VirtualControllerMapping.AXIS_LX)
        return (ax.getOrNull(0) ?: 0) to (ax.getOrNull(1) ?: 1)
    }

    private fun emit(type: Int, code: Int, value: Int) {
        sink(type, code, value)
        if (lastEvents.size >= MAX_LOG) lastEvents.removeFirst()
        lastEvents.addLast(VirtualControllerMapping.describe(type, code, value))
    }

    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        return sqrt(dx * dx + dy * dy)
    }

    companion object {
        const val RADIAL_DEADZONE = 0.10f      // 10% circular deadzone
        const val DPAD_CENTER_DEADZONE = 0.22f // area tengah D-Pad netral
        const val AXIS_MAX = 32767
        const val TRIGGER_ON = 255
        const val MOVE_SLOP = 8f
        const val TAP_SLOP = 12f
        const val MAX_LOG = 12
    }
}
