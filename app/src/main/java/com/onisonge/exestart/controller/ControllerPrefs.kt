package com.onisonge.exestart.controller

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistensi controller: preferensi global + override layout JSON per preset.
 * Default layout dibaca dari assets/controller_presets.json (ditempel service).
 */
class ControllerPrefs(private val context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences("controller", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_ENABLED, v).apply()

    var preset: String
        get() = sp.getString(KEY_PRESET, PRESET_XBOX) ?: PRESET_XBOX
        set(v) = sp.edit().putString(KEY_PRESET, v).apply()

    /** Opacity 20..100 (default 60). */
    var opacity: Int
        get() = sp.getInt(KEY_OPACITY, 60).coerceIn(20, 100)
        set(v) = sp.edit().putInt(KEY_OPACITY, v.coerceIn(20, 100)).apply()

    /** Size scale 80..150 persen (default 100). */
    var scale: Int
        get() = sp.getInt(KEY_SCALE, 100).coerceIn(80, 150)
        set(v) = sp.edit().putInt(KEY_SCALE, v.coerceIn(80, 150)).apply()

    var haptics: Boolean
        get() = sp.getBoolean(KEY_HAPTICS, true)
        set(v) = sp.edit().putBoolean(KEY_HAPTICS, v).apply()

    var knobX: Float
        get() = sp.getFloat(KEY_KNOB_X, 0.045f)
        set(v) = sp.edit().putFloat(KEY_KNOB_X, v).apply()

    var knobY: Float
        get() = sp.getFloat(KEY_KNOB_Y, 0.085f)
        set(v) = sp.edit().putFloat(KEY_KNOB_Y, v).apply()

    var collapsed: Boolean
        get() = sp.getBoolean(KEY_COLLAPSED, false)
        set(v) = sp.edit().putBoolean(KEY_COLLAPSED, v).apply()

    /** Layout preset aktif: override user > default (dari [defaults]). */
    fun layoutFor(preset: String, defaults: Map<String, ControllerLayout>): ControllerLayout {
        override(preset)?.let { return it }
        return defaults[preset] ?: defaults[PRESET_XBOX] ?: ControllerLayout(1, "Xbox", emptyList())
    }

    /** Override tersimpan untuk preset (atau custom). */
    fun override(preset: String): ControllerLayout? =
        sp.getString(overrideKey(preset), null)?.let { LayoutJson.fromJson(it) }

    fun saveOverride(preset: String, layout: ControllerLayout) =
        sp.edit().putString(overrideKey(preset), LayoutJson.toJson(layout)).apply()

    fun resetOverride(preset: String) = sp.edit().remove(overrideKey(preset)).apply()

    fun exportJson(preset: String, defaults: Map<String, ControllerLayout>): String =
        LayoutJson.toJson(layoutFor(preset, defaults))

    fun importJson(json: String, targetPreset: String): Boolean {
        val layout = LayoutJson.fromJson(json) ?: return false
        saveOverride(targetPreset, layout)
        return true
    }

    private fun overrideKey(preset: String) = "override_$preset"

    companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_PRESET = "preset"
        const val KEY_OPACITY = "opacity"
        const val KEY_SCALE = "scale"
        const val KEY_HAPTICS = "haptics"
        const val KEY_KNOB_X = "knob_x"
        const val KEY_KNOB_Y = "knob_y"
        const val KEY_COLLAPSED = "collapsed"

        const val PRESET_XBOX = "xbox"
        const val PRESET_PS = "ps"
        const val PRESET_SWITCH = "switch"
        const val PRESET_GENERIC = "generic"
        const val PRESET_CUSTOM = "custom"

        val PRESET_ORDER = listOf(PRESET_XBOX, PRESET_PS, PRESET_SWITCH, PRESET_GENERIC, PRESET_CUSTOM)
        val PRESET_LABELS = mapOf(
            PRESET_XBOX to "XBOX", PRESET_PS to "PS", PRESET_SWITCH to "SWITCH",
            PRESET_GENERIC to "GENERIC", PRESET_CUSTOM to "CUSTOM"
        )

        fun readDefaults(context: Context): Map<String, ControllerLayout> = try {
            val json = context.assets.open("controller_presets.json").bufferedReader().use { it.readText() }
            PresetCatalog.parsePresets(json)
        } catch (_: Exception) {
            PresetCatalog.fallbackXboxOnly()
        }
    }
}

/** Parser & fallback untuk file presets multi-preset. */
object PresetCatalog {

    fun parsePresets(json: String): Map<String, ControllerLayout> {
        val root = MiniJsonParser(json).parseObject() ?: return PresetCatalog.fallbackXboxOnly()
        val presets = root["presets"] as? Map<*, *> ?: return PresetCatalog.fallbackXboxOnly()
        val out = HashMap<String, ControllerLayout>()
        for ((k, v) in presets) {
            val name = k as? String ?: continue
            val map = v as? Map<*, *> ?: continue
            val layout = LayoutJson.fromMap(map)
            if (layout != null) out[name] = layout
        }
        if (out.isEmpty()) return fallbackXboxOnly()
        return out
    }

    fun fallbackXboxOnly(): Map<String, ControllerLayout> = mapOf(
        ControllerPrefs.PRESET_XBOX to defaultXboxLayout()
    )

    /** Default Xbox-style — dipakai bila assets tidak terbaca. */
    fun defaultXboxLayout(): ControllerLayout {
        val m = VirtualControllerMapping
        fun btn(id: String, label: String, code: Int, x: Float, y: Float,
                shape: String = "circle", trigger: Boolean = false) =
            ControlSpec(id = id, type = "button", x = x, y = y, label = label, code = code,
                shape = shape, trigger = trigger)
        return ControllerLayout(
            version = 1, name = "Xbox",
            controls = listOf(
                ControlSpec("LSTICK", "stick", 0.14f, 0.78f, axes = intArrayOf(m.AXIS_LY, m.AXIS_LX), click = m.BTN_LS),
                ControlSpec("RSTICK", "stick", 0.72f, 0.78f, axes = intArrayOf(m.AXIS_RY, m.AXIS_RX), click = m.BTN_RS),
                btn("A", "A", m.BTN_A, 0.905f, 0.64f),
                btn("B", "B", m.BTN_B, 0.835f, 0.55f),
                btn("X", "X", m.BTN_X, 0.835f, 0.73f),
                btn("Y", "Y", m.BTN_Y, 0.905f, 0.46f),
                ControlSpec("DPAD_U", "dpad", 0.13f, 0.47f, code = m.BTN_DPAD_UP, shape = "arrow", dir = "up"),
                ControlSpec("DPAD_D", "dpad", 0.13f, 0.61f, code = m.BTN_DPAD_DOWN, shape = "arrow", dir = "down"),
                ControlSpec("DPAD_L", "dpad", 0.055f, 0.54f, code = m.BTN_DPAD_LEFT, shape = "arrow", dir = "left"),
                ControlSpec("DPAD_R", "dpad", 0.205f, 0.54f, code = m.BTN_DPAD_RIGHT, shape = "arrow", dir = "right"),
                btn("LB", "LB", m.BTN_LB, 0.17f, 0.13f, shape = "rrect"),
                btn("RB", "RB", m.BTN_RB, 0.72f, 0.13f, shape = "rrect"),
                btn("LT", "LT", m.AXIS_LT, 0.27f, 0.13f, shape = "rrect", trigger = true),
                btn("RT", "RT", m.AXIS_RT, 0.62f, 0.13f, shape = "rrect", trigger = true),
                btn("SELECT", "SELECT", m.BTN_BACK, 0.41f, 0.13f, shape = "rrect"),
                btn("START", "START", m.BTN_START, 0.52f, 0.13f, shape = "rrect"),
                btn("GUIDE", "GUI", m.BTN_GUIDE, 0.465f, 0.24f, shape = "circle"),
                ControlSpec("KB", "action", 0.055f, 0.30f, action = "keyboard"),
                ControlSpec("EXIT", "action", 0.955f, 0.06f, action = "exit")
            )
        )
    }
}
