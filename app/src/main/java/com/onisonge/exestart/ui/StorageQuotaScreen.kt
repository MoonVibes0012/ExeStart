package com.onisonge.exestart.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.Space
import android.widget.Switch
import android.widget.TextView
import com.onisonge.exestart.MainActivity
import com.onisonge.exestart.dev.StorageQuotaPolicy
import com.onisonge.exestart.dev.StorageQuotaPrefs
import java.io.File

/**
 * BH-108 (dev): section "DEVELOPER · STORAGE QUOTA" di panel Settings.
 *
 * Fungsi: batas total storage app (filesDir + cacheDir) 1/2/3/4 GiB atau OFF,
 * bisa dimatikan total, untuk uji lonjakan storage saat exe dijalankan. Section
 * ini ditumpuk di dalam ScrollView Settings (panel bisa digulir); penambahan
 * fitur dev berikutnya cukup menambah baris pada `card` di builder ini.
 *
 * Pengukuran memakai JNI `directorySizeBytes` (sama dengan disk guard BH-105);
 * fallback walk Kotlin bila native bridge belum tersedia.
 */
object StorageQuotaScreen {

    private const val MB = 1_048_576L

    private val surf = Color.parseColor("#141820")
    private val surfDeep = Color.parseColor("#060809")
    private val brd = Color.parseColor("#2a3040")
    private val txt = Color.parseColor("#e6e9ef")
    private val mut = Color.parseColor("#8a93a4")
    private val acc = Color.parseColor("#4ba3a3")

    private fun dip(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density).toInt()

    fun build(activity: MainActivity): View {
        val ctx: Context = activity
        val prefs = StorageQuotaPrefs(ctx)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(surf); setStroke(1, brd); cornerRadius = dip(ctx, 4).toFloat()
            }
            setPadding(dip(ctx, 14), dip(ctx, 10), dip(ctx, 14), dip(ctx, 12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dip(ctx, 16), dip(ctx, 8), dip(ctx, 16), dip(ctx, 4)) }
        }

        fun headerLabel(s: String) = TextView(ctx).apply {
            text = s; setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 11f
            letterSpacing = 0.15f
            setPadding(dip(ctx, 0), dip(ctx, 2), dip(ctx, 0), dip(ctx, 6))
        }

        card.addView(headerLabel("DEVELOPER · STORAGE QUOTA (DEV)"))

        // Switch utama: OFF = guard batas dimatikan (perilaku lama).
        val switch = Switch(ctx).apply {
            text = "Batasi total storage app"
            setTextColor(txt); typeface = Typeface.MONOSPACE; textSize = 13f
            setPadding(0, dip(ctx, 2), 0, dip(ctx, 2))
        }
        card.addView(switch)

        // Chip pilihan: OFF + 1..4 GB.
        val chips = LinkedHashMap<Int, TextView>()
        val chipRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dip(ctx, 6), 0, dip(ctx, 2))
        }
        StorageQuotaPolicy.CHOICES.forEachIndexed { i, g ->
            val chip = TextView(ctx).apply {
                text = StorageQuotaPolicy.label(g)
                typeface = Typeface.MONOSPACE; textSize = 11f
                gravity = android.view.Gravity.CENTER
                minimumHeight = dip(ctx, 34)
                setPadding(dip(ctx, 8), dip(ctx, 6), dip(ctx, 8), dip(ctx, 6))
            }
            chips[g] = chip
            chipRow.addView(chip, LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { if (i > 0) marginStart = dip(ctx, 6) })
        }
        card.addView(chipRow)

        val status = TextView(ctx).apply {
            setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 11f
            setPadding(0, dip(ctx, 6), 0, dip(ctx, 2))
        }
        card.addView(status)

        val note = TextView(ctx).apply {
            text = "Guard: saat filesDir + cacheDir mencapai batas, proses exe otomatis dihentikan " +
                "(breakdown dicetak ke log Running). Bagian dev ini bisa digulir bersama Settings; " +
                "fitur dev tambahan akan ditumpuk di bawahnya."
            setTextColor(Color.parseColor("#5c6575")); typeface = Typeface.MONOSPACE; textSize = 10f
            setLineSpacing(dip(ctx, 2).toFloat(), 1f)
            setPadding(0, dip(ctx, 4), 0, dip(ctx, 6))
        }
        card.addView(note)

        fun chipBackground(filled: Boolean): GradientDrawable = GradientDrawable().apply {
            cornerRadius = dip(ctx, 4).toFloat()
            if (filled) { setColor(surfDeep); setStroke(1, acc) }
            else { setColor(Color.TRANSPARENT); setStroke(1, brd) }
        }

        fun usageBytes(): Long {
            fun dirBytes(f: File): Long {
                val native = runCatching {
                    com.onisonge.exestart.ExeStartJni.directorySizeBytes(f.absolutePath, 12)
                }.getOrDefault(-1L)
                if (native >= 0L) return native
                return runCatching {
                    f.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
                }.getOrDefault(0L)
            }
            return dirBytes(activity.filesDir) + dirBytes(activity.cacheDir)
        }

        var applying = true
        fun render() {
            val on = prefs.enabled
            applying = true
            switch.isChecked = on
            applying = false
            chips.forEach { (g, v) ->
                val selected = prefs.quotaGb == g
                v.background = chipBackground(selected)
                v.alpha = if (!on && g != StorageQuotaPolicy.OFF) 0.45f else 1f
                v.setTextColor(when {
                    selected -> acc
                    !on && g != StorageQuotaPolicy.OFF -> mut
                    else -> txt
                })
                v.isClickable = on || g == StorageQuotaPolicy.OFF
            }
            val used = usageBytes()
            status.text = if (on) {
                "terpakai ${used / MB} MB · batas ${prefs.quotaGb} GB " +
                    "(${prefs.quotaBytes / MB} MB) · guard aktif"
            } else {
                "terpakai ${used / MB} MB · OFF (tanpa batas dev)"
            }
        }

        switch.setOnCheckedChangeListener { _, checked ->
            if (applying) return@setOnCheckedChangeListener
            prefs.quotaGb = if (checked) (prefs.quotaGb.takeIf { it in 1..4 } ?: 1)
            else StorageQuotaPolicy.OFF
            render()
        }
        chips.forEach { (g, v) ->
            v.setOnClickListener {
                prefs.quotaGb = g
                render()
            }
        }

        val refresh = TextView(ctx).apply {
            text = "HITUNG ULANG PEMAKAIAN"
            setTextColor(acc); typeface = Typeface.MONOSPACE; textSize = 11f
            gravity = android.view.Gravity.CENTER
            minimumHeight = dip(ctx, 36)
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT); setStroke(1, acc); cornerRadius = dip(ctx, 4).toFloat()
            }
            setOnClickListener { render() }
        }
        card.addView(Space(ctx), LinearLayout.LayoutParams(1, dip(ctx, 4)))
        card.addView(refresh)

        render()
        return card
    }
}
