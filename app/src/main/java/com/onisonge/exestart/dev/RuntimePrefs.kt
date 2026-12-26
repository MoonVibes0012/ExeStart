package com.onisonge.exestart.dev

import android.content.Context

/**
 * Preferensi runtime Wine/Box64.
 *
 * Default tetap membersihkan prefix agar storage tidak membengkak. Opsi
 * `keepPrefix` dipakai untuk game yang menyimpan save/installer di dalam
 * WINEPREFIX; saat aktif, work/cache/log tetap dibersihkan tetapi drive_c
 * tidak dihapus.
 */
class RuntimePrefs(context: Context) {
    private val sp = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var keepPrefix: Boolean
        get() = sp.getBoolean(KEY_KEEP_PREFIX, false)
        set(value) = sp.edit().putBoolean(KEY_KEEP_PREFIX, value).apply()

    companion object {
        const val NAME = "dev_runtime_prefs"
        const val KEY_KEEP_PREFIX = "keep_wine_prefix"
    }
}
