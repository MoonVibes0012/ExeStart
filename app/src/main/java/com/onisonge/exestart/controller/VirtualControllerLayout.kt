package com.onisonge.exestart.controller

/**
 * Model layout virtual controller + serialisasi JSON (parser sendiri, tanpa
 * dependensi org.json agar unit test JVM murni tanpa stub Android).
 *
 * Koordinat kontrol = fraksi dari ukuran view (0..1) — tahan rotasi/resolusi.
 * Ukuran = faktor pengali dari ukuran dasar (dp) per bentuk.
 *
 * Skema JSON:
 * {
 *   "version": 1,
 *   "name": "Xbox",
 *   "controls": [
 *     {"id":"A","type":"button","x":0.90,"y":0.62,"label":"A","code":4096,
 *      "shape":"circle","size":1.0},
 *     {"id":"LSTICK","type":"stick","x":0.14,"y":0.76,"axes":[0,1],"click":64},
 *     {"id":"DPAD_U","type":"dpad","x":0.13,"y":0.50,"code":1,"dir":"up"},
 *     {"id":"KB","type":"action","action":"keyboard"}
 *   ]
 * }
 */
data class ControlSpec(
    val id: String,
    val type: String,               // "button" | "stick" | "dpad" | "action"
    val x: Float,                   // fraksi lebar view (pusat)
    val y: Float,                   // fraksi tinggi view (pusat)
    val label: String = "",
    val code: Int = 0,              // XInput bitmask / axis index / keycode
    val shape: String = "circle",   // "circle" | "rrect" | "arrow" | "stick"
    val sizeFactor: Float = 1.0f,
    val action: String = "",        // untuk type action: "keyboard" | "exit" | "edit"
    val axes: IntArray? = null,     // untuk stick: [axisV, axisH]
    val click: Int = 0,             // untuk stick: kode tombol saat tap (LS/RS)
    val dir: String = "",           // untuk dpad: up/down/left/right (bentuk panah)
    val trigger: Boolean = false    // true = kirim AXIS 0..255, bukan BUTTON 0/1
) {
    override fun equals(other: Any?): Boolean = other is ControlSpec &&
        id == other.id && type == other.type && x == other.x && y == other.y &&
        label == other.label && code == other.code && shape == other.shape &&
        sizeFactor == other.sizeFactor && action == other.action &&
        click == other.click && dir == other.dir && trigger == other.trigger &&
        (axes?.contentEquals(other.axes) ?: (other.axes == null))
    override fun hashCode(): Int = listOf(
        id, type, x, y, label, code, shape, sizeFactor, action, click, dir, trigger,
        axes?.contentHashCode()
    ).hashCode()
}

data class ControllerLayout(
    val version: Int = 1,
    val name: String,
    val controls: List<ControlSpec>
) {
    fun control(id: String): ControlSpec? = controls.firstOrNull { it.id == id }

    fun toJson(): String = LayoutJson.toJson(this)

    /** Resolve ke geometri piksel untuk view berukuran [width]x[height]. */
    fun resolve(width: Float, height: Float, scale: Float): List<ResolvedControl> =
        controls.map { ResolvedControl.of(it, width, height, scale) }

    companion object {
        /** Ukuran dasar (dp) per bentuk — radius ≤4dp, touch target ≥44dp. */
        const val BASE_BUTTON = 52f        // lingkaran A/B/X/Y
        const val BASE_RRECT_W = 64f       // LB/RB/START/SELECT
        const val BASE_RRECT_H = 30f
        const val BASE_STICK = 64f         // lingkaran stick (spec rev B)
        const val BASE_THUMB = 24f         // inner thumb
        const val BASE_DPAD = 44f          // panah d-pad
        const val BASE_ACTION_W = 46f      // KB / EXIT
        const val BASE_ACTION_H = 46f
        const val MIN_TOUCH_DP = 44f
        const val KNOB = 40f
    }
}

/** Kontrol yang sudah di-resolve ke piksel view. */
data class ResolvedControl(
    val spec: ControlSpec,
    val cx: Float, val cy: Float,
    val w: Float, val h: Float,          // box gambar (piksel)
    val hitW: Float, val hitH: Float,    // area sentuh (min 44dp)
    val shape: String
) {
    val isEditable: Boolean get() = spec.type != "action" || spec.action == "keyboard"

    fun contains(x: Float, y: Float): Boolean =
        x >= cx - hitW / 2 && x <= cx + hitW / 2 && y >= cy - hitH / 2 && y <= cy + hitH / 2

    companion object {
        fun of(spec: ControlSpec, vw: Float, vh: Float, scale: Float): ResolvedControl {
            val d = minOf(vw / 400f, vh / 320f) // skala proporsional agar tidak overlap di tinggi kecil
            val effectiveShape = if (spec.type == "stick") "stick" else spec.shape
            fun base(): Pair<Float, Float> = when (effectiveShape) {
                "rrect" -> 58f to 28f
                "stick" -> ControllerLayout.BASE_STICK to ControllerLayout.BASE_STICK
                "arrow" -> 42f to 42f
                else -> 48f to 48f
            }
            var (bw, bh) = base()
            if (spec.type == "action") {
                if (spec.shape == "rrect") {
                    bw = 56f; bh = 28f
                } else {
                    bw = ControllerLayout.BASE_ACTION_W; bh = ControllerLayout.BASE_ACTION_H
                }
            }
            val f = spec.sizeFactor * scale
            val w = bw * f * d
            val h = bh * f * d
            val minTouch = ControllerLayout.MIN_TOUCH_DP * d
            return ResolvedControl(
                spec = spec,
                cx = spec.x * vw, cy = spec.y * vh,
                w = w, h = h,
                hitW = maxOf(w, minTouch), hitH = maxOf(h, minTouch),
                shape = effectiveShape
            )
        }
    }
}

/**
 * JSON serializer/parser minimal (hanya subset yang dipakai skema layout).
 * Mendukung object/array/string/number/bool/null + escape standar.
 */
object LayoutJson {

    fun toJson(l: ControllerLayout): String {
        val sb = StringBuilder()
        sb.append("{\"version\":").append(l.version)
        sb.append(",\"name\":").append(str(l.name))
        sb.append(",\"controls\":[")
        l.controls.forEachIndexed { i, c ->
            if (i > 0) sb.append(",")
            sb.append("{\"id\":").append(str(c.id))
            sb.append(",\"type\":").append(str(c.type))
            sb.append(",\"x\":").append(num(c.x))
            sb.append(",\"y\":").append(num(c.y))
            if (c.label.isNotEmpty()) sb.append(",\"label\":").append(str(c.label))
            if (c.code != 0) sb.append(",\"code\":").append(c.code)
            if (c.shape != "circle" || c.type == "stick") sb.append(",\"shape\":").append(str(c.shape))
            if (c.sizeFactor != 1.0f) sb.append(",\"size\":").append(num(c.sizeFactor))
            if (c.action.isNotEmpty()) sb.append(",\"action\":").append(str(c.action))
            c.axes?.let { sb.append(",\"axes\":[").append(it.joinToString(",")).append("]") }
            if (c.click != 0) sb.append(",\"click\":").append(c.click)
            if (c.dir.isNotEmpty()) sb.append(",\"dir\":").append(str(c.dir))
            if (c.trigger) sb.append(",\"trigger\":true")
            sb.append("}")
        }
        sb.append("]}")
        return sb.toString()
    }

    fun fromJson(text: String): ControllerLayout? {
        return try {
            val root = MiniJsonParser(text).parseObject() ?: return null
            fromMap(root)
        } catch (_: Exception) {
            null
        }
    }

    /** Bangun layout dari Map hasil parser (dipakai fromJson + parsePresets). */
    fun fromMap(root: Map<*, *>): ControllerLayout? {
        val name = (root["name"] as? String) ?: return null
        val version = (root["version"] as? Number)?.toInt() ?: 1
        val arr = (root["controls"] as? List<*>) ?: return null
        val controls = arr.mapNotNull { e ->
            val o = e as? Map<*, *> ?: return@mapNotNull null
            val id = o["id"] as? String ?: return@mapNotNull null
            val type = o["type"] as? String ?: return@mapNotNull null
            val x = (o["x"] as? Number)?.toFloat() ?: 0.5f
            val y = (o["y"] as? Number)?.toFloat() ?: 0.5f
            ControlSpec(
                id = id, type = type, x = x.coerceIn(0.02f, 0.98f), y = y.coerceIn(0.02f, 0.98f),
                label = (o["label"] as? String) ?: "",
                code = (o["code"] as? Number)?.toInt() ?: 0,
                shape = (o["shape"] as? String) ?: if (type == "stick") "stick" else "circle",
                sizeFactor = ((o["size"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 2.5f),
                action = (o["action"] as? String) ?: "",
                axes = (o["axes"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }?.toIntArray(),
                click = (o["click"] as? Number)?.toInt() ?: 0,
                dir = (o["dir"] as? String) ?: "",
                trigger = (o["trigger"] as? Boolean) ?: false
            )
        }
        return ControllerLayout(version, name, controls)
    }

    private fun str(s: String): String {
        val sb = StringBuilder("\"")
        for (ch in s) when (ch) {
            '"' -> sb.append("\\\""); '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n"); '\t' -> sb.append("\\t"); '\r' -> sb.append("\\r")
            else -> if (ch.code < 0x20) sb.append("\\u").append(String.format("%04x", ch.code))
            else sb.append(ch)
        }
        return sb.append("\"").toString()
    }

    private fun num(v: Float): String {
        val r = Math.round(v * 10000f).toFloat() / 10000f
        return if (r == kotlin.math.floor(r) && kotlin.math.abs(r) < 1e9f)
            r.toLong().toString() else r.toString()
    }
}

/** Parser JSON minimal — object: Map, array: List, string/number/bool/null. */
class MiniJsonParser(private val text: String) {
    private var pos = 0
    private var lastWasNull = false

    fun parseObject(): Map<String, Any?>? {
        skipWs()
        if (peek() != '{') return null
        pos++
        val map = HashMap<String, Any?>()
        skipWs()
        if (peek() == '}') { pos++; return map }
        while (true) {
            skipWs()
            val key = parseString() ?: return null
            skipWs()
            if (peek() != ':') return null
            pos++
            val v = parseValue()
            if (v == null && !lastWasNull) return null
            map[key] = v
            skipWs()
            when (peek()) {
                ',' -> pos++
                '}' -> { pos++; return map }
                else -> return null
            }
        }
    }

    private fun parseValue(): Any? {
        lastWasNull = false
        skipWs()
        return when (peek()) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> if (text.startsWith("true", pos)) { pos += 4; true } else null
            'f' -> if (text.startsWith("false", pos)) { pos += 5; false } else null
            'n' -> if (text.startsWith("null", pos)) { pos += 4; lastWasNull = true; null } else null
            else -> parseNumber()
        }
    }

    private fun parseArray(): List<Any?>? {
        skipWs()
        if (peek() != '[') return null
        pos++
        val list = ArrayList<Any?>()
        skipWs()
        if (peek() == ']') { pos++; return list }
        while (true) {
            val v = parseValue()
            if (v == null && !lastWasNull) return null
            list.add(v)
            skipWs()
            when (peek()) {
                ',' -> pos++
                ']' -> { pos++; return list }
                else -> return null
            }
        }
    }

    private fun parseString(): String? {
        skipWs()
        if (peek() != '"') return null
        pos++
        val sb = StringBuilder()
        while (pos < text.length) {
            val ch = text[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= text.length) return null
                    when (text[pos++]) {
                        '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        'u' -> {
                            if (pos + 4 > text.length) return null
                            val hex = text.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> return null
                    }
                }
                else -> sb.append(ch)
            }
        }
        return null
    }

    private fun parseNumber(): Any? {
        skipWs()
        val start = pos
        // BH-90: angka ketat: optional leading '-', digit, optional '.digit',
        // optional exponent [eE][+-]?digit. Token seperti "1-2" / "1." / "1e+"
        // ditolak (null), bukan diterima sebagai float kacau.
        if (peek() == '-') pos++
        var intDigits = 0
        while (pos < text.length && text[pos].isDigit()) { pos++; intDigits++ }
        var isFloat = false
        if (pos < text.length && text[pos] == '.') {
            isFloat = true
            pos++
            var fracDigits = 0
            while (pos < text.length && text[pos].isDigit()) { pos++; fracDigits++ }
            if (fracDigits == 0) return null
        }
        if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
            var expDigits = 0
            while (pos < text.length && text[pos].isDigit()) { pos++; expDigits++ }
            if (expDigits == 0) return null
        }
        if (intDigits == 0) return null
        val s = text.substring(start, pos)
        return if (isFloat) s.toFloatOrNull() else s.toLongOrNull()
    }

    private fun skipWs() { while (pos < text.length && text[pos].isWhitespace()) pos++ }
    private fun peek(): Char = if (pos < text.length) text[pos] else '\u0000'
}
