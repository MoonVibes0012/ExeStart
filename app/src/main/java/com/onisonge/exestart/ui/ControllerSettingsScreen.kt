package com.onisonge.exestart.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Space
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.onisonge.exestart.MainActivity
import com.onisonge.exestart.controller.ControllerPrefs
import com.onisonge.exestart.controller.VirtualControllerService

/**
 * Section "CONTROLLER" di panel Settings (rev B) — gaya programatik konsisten
 * dengan MainActivity: mono, radius 4dp, border 1dp, tanpa gradient/emoji.
 * 10 entri sesuai spec rev B: enable, layout, editor, opacity, scale, haptic,
 * test mode, reset, import/export, physical gamepad (secondary).
 */
object ControllerSettingsScreen {

    private val bg = Color.parseColor("#0a0c10")
    private val surf = Color.parseColor("#141820")
    private val brd = Color.parseColor("#2a3040")
    private val txt = Color.parseColor("#e6e9ef")
    private val mut = Color.parseColor("#8a93a4")
    private val acc = Color.parseColor("#4ba3a3")
    private val err = Color.parseColor("#d95757")
    private val ok = Color.parseColor("#4ba36c")

    fun dip(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
    private fun dp1(ctx: Context) = ctx.resources.displayMetrics.density.toInt().coerceAtLeast(1)

    fun build(activity: MainActivity, onOpenTest: () -> Unit, onImportRequest: () -> Unit, onOpenCheatMode: () -> Unit = {}): View {
        val ctx = activity
        val prefs = ControllerPrefs(ctx)
        val defaults = ControllerPrefs.readDefaults(ctx)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }

        fun header(s: String) = col.addView(TextView(ctx).apply {
            text = s; setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 11f
            letterSpacing = 0.15f; setPadding(dip(ctx, 16), dip(ctx, 12), dip(ctx, 16), dip(ctx, 4))
        })

        fun rowLabel(s: String, color: Int = txt): TextView = TextView(ctx).apply {
            text = s; setTextColor(color); typeface = Typeface.MONOSPACE; textSize = 13f
            setPadding(dip(ctx, 16), dip(ctx, 6), dip(ctx, 16), dip(ctx, 6))
        }

        fun applyToOverlay() = VirtualControllerService.sendAction(ctx, VirtualControllerService.ACTION_APPLY)

        fun outlineBtn(label: String, color: Int, onClick: () -> Unit): TextView =
            TextView(ctx).apply {
                text = label; setTextColor(color); typeface = Typeface.MONOSPACE; textSize = 13f
                gravity = android.view.Gravity.CENTER; setAllCaps(false)
                setPadding(dip(ctx, 16), dip(ctx, 10), dip(ctx, 16), dip(ctx, 10))
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT); setStroke(dp1(ctx), color); cornerRadius = dip(ctx, 4).toFloat()
                }
                minimumHeight = dip(ctx, 44)
                setOnClickListener { onClick() }
            }

        // ---- 1. ENABLE ----
        header("CONTROLLER")
        val enable = Switch(ctx).apply {
            text = "ENABLE VIRTUAL CONTROLLER"; setTextColor(txt); typeface = Typeface.MONOSPACE; textSize = 13f
            setPadding(dip(ctx, 16), 0, dip(ctx, 16), 0)
            isChecked = prefs.enabled
            setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    val started = VirtualControllerService.start(ctx)
                    if (!started) {
                        isChecked = false
                        prefs.enabled = false
                        // minta izin overlay (Settings → Special access → Display over other apps)
                        try {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:com.onisonge.exestart")))
                            Toast.makeText(ctx, "Izinkan display over other apps, lalu aktifkan lagi", Toast.LENGTH_LONG).show()
                        } catch (_: Exception) {
                            Toast.makeText(ctx, "Permission overlay tidak tersedia", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        prefs.enabled = true
                    }
                } else {
                    prefs.enabled = false
                    VirtualControllerService.stop(ctx)
                }
            }
        }
        col.addView(enable)

        // ---- 2. LAYOUT (segmented) ----
        header("LAYOUT PRESET")
        val segRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dip(ctx, 16), 0, dip(ctx, 16), 0)
        }
        fun segBtn(label: String, presetId: String): TextView = TextView(ctx).apply {
            text = label; typeface = Typeface.MONOSPACE; textSize = 11f
            gravity = android.view.Gravity.CENTER
            setPadding(dip(ctx, 8), dip(ctx, 8), dip(ctx, 8), dip(ctx, 8))
            setOnClickListener {
                prefs.preset = presetId
                VirtualControllerService.sendAction(ctx, VirtualControllerService.ACTION_APPLY)
                (parent as LinearLayout).let { row ->
                    for (i in 0 until row.childCount) {
                        val b = row.getChildAt(i) as TextView
                        val on = b.text == label
                        b.background = GradientDrawable().apply {
                            setColor(if (on) acc else Color.TRANSPARENT)
                            setStroke(dp1(ctx), if (on) acc else brd)
                            cornerRadius = dip(ctx, 4).toFloat()
                        }
                        b.setTextColor(if (on) bg else mut)
                    }
                }
            }
            background = GradientDrawable().apply {
                setColor(if (prefs.preset == presetId) acc else Color.TRANSPARENT)
                setStroke(dp1(ctx), if (prefs.preset == presetId) acc else brd)
                cornerRadius = dip(ctx, 4).toFloat()
            }
            setTextColor(if (prefs.preset == presetId) bg else mut)
        }
        ControllerPrefs.PRESET_ORDER.forEachIndexed { i, presetId ->
            segRow.addView(segBtn(ControllerPrefs.PRESET_LABELS[presetId] ?: presetId, presetId),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) marginStart = dip(ctx, 4)
                })
        }
        col.addView(segRow)

        // ---- 3. LAYOUT EDITOR ----
        header("LAYOUT EDITOR")
        col.addView(TextView(ctx).apply {
            text = "Long-press tombol di overlay → mode edit · drag=geser · pinch=ukuran"
            setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 11f
            setPadding(dip(ctx, 16), 0, dip(ctx, 16), dip(ctx, 6))
        })
        col.addView(outlineBtn("OPEN EDITOR", acc) {
            if (VirtualControllerService.running) {
                VirtualControllerService.sendAction(ctx, VirtualControllerService.ACTION_EDIT)
            } else {
                Toast.makeText(ctx, "Aktifkan virtual controller dulu", Toast.LENGTH_SHORT).show()
            }
        }, RowLp(ctx))

        // ---- 4/5. OPACITY + SIZE ----
        header("APPEARANCE")
        col.addView(sliderRow(ctx, "OPACITY", 20, 100, prefs.opacity, "%") {
            prefs.opacity = it; applyToOverlay()
        })
        col.addView(sliderRow(ctx, "SIZE SCALE", 80, 150, prefs.scale, "%") {
            prefs.scale = it; applyToOverlay()
        })

        // ---- 6. HAPTIC ----
        col.addView(Switch(ctx).apply {
            text = "HAPTIC FEEDBACK"; setTextColor(txt); typeface = Typeface.MONOSPACE; textSize = 13f
            setPadding(dip(ctx, 16), dip(ctx, 4), dip(ctx, 16), dip(ctx, 4))
            isChecked = prefs.haptics
            setOnCheckedChangeListener { _, checked ->
                prefs.haptics = checked
                applyToOverlay()
            }
        })

        // ---- 7. TEST MODE ----
        header("TEST")
        col.addView(outlineBtn("TEST MODE — LIVE STATE", acc) { onOpenTest() }, RowLp(ctx))

        // ---- 7b. CHEAT MODE ----
        header("CHEAT MODE (OFFLINE)")
        col.addView(outlineBtn("OPEN CHEAT MODE / TRAINER", acc) { onOpenCheatMode() }, RowLp(ctx))

        // ---- 8. RESET ----
        col.addView(outlineBtn("RESET LAYOUT TO DEFAULT", err) {
            prefs.resetOverride(prefs.preset)
            applyToOverlay()
            Toast.makeText(ctx, "Layout ${prefs.preset} direset", Toast.LENGTH_SHORT).show()
        }, RowLp(ctx))

        // ---- 9. IMPORT / EXPORT ----
        header("IMPORT / EXPORT LAYOUT (JSON)")
        val ioRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dip(ctx, 16), 0, dip(ctx, 16), 0) }
        ioRow.addView(outlineBtn("EXPORT", mut) {
            val json = prefs.exportJson(prefs.preset, defaults)
            val f = java.io.File(ctx.filesDir, "export/layout_${prefs.preset}.json")
            f.parentFile?.mkdirs(); f.writeText(json)
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("layout", json))
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(
                    ctx, ctx.packageName + ".fileprovider", f))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try { ctx.startActivity(Intent.createChooser(share, "Export layout")) } catch (_: Exception) {
                Toast.makeText(ctx, "JSON dicopy ke clipboard", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        ioRow.addView(Space(ctx), LinearLayout.LayoutParams(dip(ctx, 8), 1))
        ioRow.addView(outlineBtn("IMPORT", mut) { onImportRequest() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(ioRow)

        // ---- 10. PHYSICAL GAMEPAD (secondary) ----
        header("PHYSICAL GAMEPAD (SECONDARY)")
        col.addView(TextView(ctx).apply {
            text = "Terdeteksi: -"; setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 12f
            setPadding(dip(ctx, 16), 0, dip(ctx, 16), 0)
        })
        col.addView(Switch(ctx).apply {
            text = "ALSO ACCEPT PHYSICAL INPUT"; setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 13f
            isEnabled = false; alpha = 0.5f
            setPadding(dip(ctx, 16), dip(ctx, 4), dip(ctx, 16), dip(ctx, 4))
        })
        col.addView(TextView(ctx).apply {
            text = "rev C — butuh Wine XInput bridge"
            setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 11f
            setPadding(dip(ctx, 16), 0, dip(ctx, 16), dip(ctx, 8))
        })

        return col
    }

    private fun RowLp(ctx: Context) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { setMargins(dip(ctx, 16), dip(ctx, 4), dip(ctx, 16), dip(ctx, 4)) }

    /** Baris slider (label + nilai + seekbar). Apply saat lepas jari (anti spam). */
    private fun sliderRow(ctx: Context, label: String, min: Int, max: Int, initial: Int,
                          unit: String, onValue: (Int) -> Unit): View {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dip(ctx, 16), dip(ctx, 4), dip(ctx, 16), dip(ctx, 4)) }
        val lbl = TextView(ctx).apply {
            text = "$label · $initial$unit"; setTextColor(txt); typeface = Typeface.MONOSPACE; textSize = 12f
        }
        val seek = SeekBar(ctx).apply {
            if (android.os.Build.VERSION.SDK_INT >= 26) setMin(min)
            this.max = max
            progress = initial
            progressTintList = android.content.res.ColorStateList.valueOf(acc)
            thumbTintList = android.content.res.ColorStateList.valueOf(acc)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(brd)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val v = value.coerceIn(min, max)
                    lbl.text = "$label · $v$unit"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    val v = (sb?.progress ?: initial).coerceIn(min, max)
                    onValue(v)
                }
            })
        }
        col.addView(lbl); col.addView(seek)
        return col
    }
}
