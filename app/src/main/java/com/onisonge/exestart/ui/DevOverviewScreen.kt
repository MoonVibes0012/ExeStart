package com.onisonge.exestart.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.onisonge.exestart.MainActivity
import com.onisonge.exestart.dev.HardwareProfile
import com.onisonge.exestart.dev.LinuxCompatTuner
import com.onisonge.exestart.dev.RuntimeFamily
import com.onisonge.exestart.dev.RuntimePrefs

/**
 * BH-114..BH-117: ringkasan DEVELOPER kedua di Settings (di bawah quota storage):
 * profil hardware otomatis, tuner kompat Linux, anti-loop lapis-1, dan daftar
 * runtime pihak ketiga. Read-only; perubahan tier mengikuti perangkat secara
 * otomatis sehingga tidak ada knob optimasi manual yang perlu diatur.
 */
object DevOverviewScreen {

    private val surf = Color.parseColor("#141820")
    private val brd = Color.parseColor("#2a3040")
    private val txt = Color.parseColor("#e6e9ef")
    private val mut = Color.parseColor("#8a93a4")
    private val acc = Color.parseColor("#4ba3a3")
    private val warn = Color.parseColor("#d9a357")
    private val ok = Color.parseColor("#7fc48a")

    private fun dip(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun build(activity: MainActivity): View {
        val ctx: Context = activity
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

        fun label(s: String) = TextView(ctx).apply {
            text = s; setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 11f
            letterSpacing = 0.15f
            setPadding(0, dip(ctx, 2), 0, dip(ctx, 6))
        }

        fun row(k: String, v: String, vColor: Int = txt) = TextView(ctx).apply {
            text = "$k $v"; setTextColor(vColor); typeface = Typeface.MONOSPACE; textSize = 11f
            setPadding(0, dip(ctx, 2), 0, dip(ctx, 2))
        }

        card.addView(label("DEVELOPER · PROFILE, COMPAT & GUARDS"))

        val hw = HardwareProfile.collect(activity)
        val hwLine = row("hardware", hw.summaryLine(), acc)
        card.addView(hwLine)

        val compat = LinuxCompatTuner.environment(
            hw.tier,
            activity.filesDir.absolutePath + "/prefix",
            activity.filesDir.absolutePath + "/work",
            activity.filesDir.absolutePath + "/tmp"
        )
        card.addView(row("linux compat", "tier=${compat["EXESTART_TIER"]} · dynarec=${compat["BOX64_DYNAREC"]} · box64_log=${compat["BOX64_LOG"]} · wine=${compat["WINEDEBUG"]}"))
        card.addView(row("compat file", "filesDir/dev-compat.env (kontrak env native)"))

        val prefixPrefs = RuntimePrefs(activity)
        val keepPrefixSwitch = Switch(ctx).apply {
            text = "Simpan WINEPREFIX/save game antar-run"
            setTextColor(txt)
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setPadding(0, dip(ctx, 6), 0, dip(ctx, 2))
            isChecked = prefixPrefs.keepPrefix
            setOnCheckedChangeListener { _, checked ->
                prefixPrefs.keepPrefix = checked
            }
        }
        card.addView(keepPrefixSwitch)
        card.addView(
            row(
                "prefix",
                if (prefixPrefs.keepPrefix) {
                    "dipertahankan; work/cache/log tetap dibersihkan"
                } else {
                    "dibersihkan setelah run; save game di drive_c hilang"
                },
                if (prefixPrefs.keepPrefix) ok else warn,
            ),
        )

        card.addView(row("anti-loop", "lapis 1 · trip bila baris sama ≥8× dalam 40 baris", warn))

        card.addView(label("RUNTIME YANG DIBAWA EXE"))
        RuntimeFamily.values().forEach { f ->
            card.addView(row(if (f.supported) "ok  " else "off ", "${f.label}", if (f.supported) ok else warn))
        }

        val note = TextView(ctx).apply {
            text = "Profil dibaca ulang tiap Settings dibuka dan tiap Run; app menyesuaikan ke hardware (bukan sebaliknya) untuk memangkas waktu optimasi."
            setTextColor(Color.parseColor("#5c6575")); typeface = Typeface.MONOSPACE; textSize = 10f
            setPadding(0, dip(ctx, 6), 0, dip(ctx, 6))
        }
        card.addView(note)

        val refresh = TextView(ctx).apply {
            text = "BACA ULANG PROFIL"
            setTextColor(acc); typeface = Typeface.MONOSPACE; textSize = 11f
            gravity = Gravity.CENTER
            minimumHeight = dip(ctx, 36)
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT); setStroke(1, acc); cornerRadius = dip(ctx, 4).toFloat()
            }
            setOnClickListener {
                val h2 = HardwareProfile.collect(activity)
                hwLine.text = "hardware ${h2.summaryLine()}"
            }
        }
        card.addView(refresh)
        return card
    }
}
