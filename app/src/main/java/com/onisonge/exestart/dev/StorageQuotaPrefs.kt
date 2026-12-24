package com.onisonge.exestart.dev

import android.content.Context

/**
 * BH-108 (dev): persistensi batas storage DEV di SharedPreferences terpisah
 * (`dev_storage_quota`) agar tidak tercampur dengan prefs controller.
 * Satu field int: 0 = OFF, 1..4 = GiB.
 */
class StorageQuotaPrefs(context: Context) {

    private val sp = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var quotaGb: Int
        get() = StorageQuotaPolicy.normalize(sp.getInt(KEY_GB, StorageQuotaPolicy.OFF))
        set(value) = sp.edit().putInt(KEY_GB, StorageQuotaPolicy.normalize(value)).apply()

    val enabled: Boolean get() = StorageQuotaPolicy.enabled(quotaGb)

    val quotaBytes: Long get() = StorageQuotaPolicy.quotaBytes(quotaGb)

    companion object {
        const val NAME = "dev_storage_quota"
        const val KEY_GB = "quota_gib"
    }
}
