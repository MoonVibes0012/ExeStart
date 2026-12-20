package com.onisonge.exestart.controller

/**
 * Router touch → event gamepad (logika murni, tanpa kelas Android — testable JVM).
 *
 * View overlay memanggil onDown/onMove/onUp/onCancel dengan pointerId + koordinat;
 * router menerjemahkan ke event gamepad via [sink] (type, code, value) dan aksi UI
 * (keyboard/exit) via [actionSink]. Satu pointer menahan tepat satu kontrol.
 */
class TouchRouter(
    private var controls: List<ResolvedControl>,
    private val sink: (type: Int, code: Int, value: Int) -> Unit,
    private val actionSink: (action: String, spec: ResolvedControl) -> Unit = { _, _ -> }
) {

    /** Pemakai overlay (test screen) bisa membaca state axis untuk tampilan live. */
    class StickState(val axisV: Int, val axisH: Int, val thumbX: Float, val thumbY: Float)

    private val active = HashMap<Int, Target>()
    private val stickStates = HashMap<String, StickState>()

    /** Event terakhir per kontrol (untuk debug/test): id → "TYPE code=value". */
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
            "button" -> press(rc, 1)
            "dpad" -> press(rc, 1)
            "action" -> actionSink(rc.spec.action, rc)
            "stick" -> {} // nilai axis dikirim saat move; down dalam deadzone = 0
        }
        return true
    }

    fun onMove(pointerId: Int, x: Float, y: Float) {
        val t = active[pointerId] ?: return
        if (dist(t.startX, t.startY, x, y) > MOVE_SLOP) t.moved = true
        if (t.rc.spec.type == "stick") {
            val (axisV, axisH) = axesOf(t.rc)
            val maxR = t.rc.w / 2f
            var dx = x - t.rc.cx
            var dy = y - t.rc.cy
            val len = kotlin.math.sqrt(dx * dx + dy * dy)
            if (len > maxR && len > 0f) {
                dx = dx / len * maxR; dy = dy / len * maxR
            }
            val norm = if (maxR > 0f) 1f / maxR else 0f
            var v = (dy * norm * AXIS_MAX).toInt()
            var h = (dx * norm * AXIS_MAX).toInt()
            v = applyDeadzone(v); h = applyDeadzone(h)
            stickStates[t.rc.spec.id] = StickState(v, h, dx, dy)
            emit(VirtualControllerMapping.TYPE_AXIS, axisV, v)
            emit(VirtualControllerMapping.TYPE_AXIS, axisH, h)
        }
        // button/dpad: tanpa sliding antar kontrol — tetap di target awal (anti drift)
    }

    fun onUp(pointerId: Int, x: Float, y: Float) {
        val t = active.remove(pointerId) ?: return
        when (t.rc.spec.type) {
            "button", "dpad" -> release(t.rc)
            "stick" -> {
                if (!t.moved && dist(t.startX, t.startY, x, y) < TAP_SLOP) {
                    // tap stick = tombol klik (LS/RS) singkat
                    if (t.rc.spec.click != 0) {
                        emit(VirtualControllerMapping.TYPE_BUTTON, t.rc.spec.click, 1)
                        emit(VirtualControllerMapping.TYPE_BUTTON, t.rc.spec.click, 0)
                    }
                }
                val (axisV, axisH) = axesOf(t.rc)
                emit(VirtualControllerMapping.TYPE_AXIS, axisV, 0)
                emit(VirtualControllerMapping.TYPE_AXIS, axisH, 0)
                stickStates.remove(t.rc.spec.id)
            }
            "action" -> {} // aksi sudah dikirim di onDown
        }
    }

    fun onCancel() {
        val ids = active.keys.toList()
        for (pid in ids) onUp(pid, 0f, 0f)
        // pastikan semua stick kembali 0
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

    /** Kontrol yang sedang ditekan (untuk render pressed state). */
    fun pressedIds(): Set<String> = active.values.map { it.rc.spec.id }.toSet()

    private fun hit(x: Float, y: Float): ResolvedControl? =
        controls.lastOrNull { it.contains(x, y) } // kontrol terakhir dalam list menang

    private fun press(rc: ResolvedControl, value: Int) {
        val spec = rc.spec
        if (spec.trigger) {
            emit(VirtualControllerMapping.TYPE_AXIS, spec.code, TRIGGER_ON)
        } else if (spec.type == "dpad" || spec.code != 0) {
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

    private fun applyDeadzone(v: Int): Int =
        if (kotlin.math.abs(v) < DEADZONE) 0 else v

    private fun emit(type: Int, code: Int, value: Int) {
        sink(type, code, value)
        if (lastEvents.size >= MAX_LOG) lastEvents.removeFirst()
        lastEvents.addLast(VirtualControllerMapping.describe(type, code, value))
    }

    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1; val dy = y2 - y1
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    companion object {
        const val DEADZONE = 2600          // ~8% dari 32767
        const val AXIS_MAX = 32767
        const val TRIGGER_ON = 255
        const val MOVE_SLOP = 8f           // px (density netral di test)
        const val TAP_SLOP = 12f
        const val MAX_LOG = 12
    }
}
