package com.onisonge.exestart.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.onisonge.exestart.MainActivity
import com.onisonge.exestart.cheat.GameTrainerBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * UI Cheat Mode / Memory Trainer (offline single-player).
 * Terhubung langsung ke GameTrainerBridge -> Rust mem_trainer.rs.
 * Gaya konsisten dengan ExeStart: dark-only, monospace, radius 4dp, aksen teal tunggal.
 */
object CheatModeScreen {

    private val bg = Color.parseColor("#0a0c10")
    private val surf = Color.parseColor("#141820")
    private val brd = Color.parseColor("#2a3040")
    private val txt = Color.parseColor("#e6e9ef")
    private val mut = Color.parseColor("#8a93a4")
    private val acc = Color.parseColor("#4ba3a3")
    private val err = Color.parseColor("#d95757")
    private val ok = Color.parseColor("#4ba36c")

    private val mono get() = Typeface.MONOSPACE

    private fun dip(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
    private fun dp1(ctx: Context) = ctx.resources.displayMetrics.density.toInt().coerceAtLeast(1)

    private val narrowModes = listOf(
        GameTrainerBridge.NARROW_EXACT to "EXACT",
        GameTrainerBridge.NARROW_CHANGED to "CHG",
        GameTrainerBridge.NARROW_UNCHANGED to "UNCHG",
        GameTrainerBridge.NARROW_INCREASED to "INC",
        GameTrainerBridge.NARROW_DECREASED to "DEC"
    )

    fun build(activity: MainActivity): View {
        val ctx = activity
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val handler = Handler(Looper.getMainLooper())
        val freezeEntries = mutableListOf<GameTrainerBridge.CheatEntry>()
        var selectedNarrowMode = GameTrainerBridge.NARROW_EXACT
        var attachedPid: Int? = null
        var autoFreeze = false

        val freezeRunnable = object : Runnable {
            override fun run() {
                if (autoFreeze && GameTrainerBridge.available && attachedPid != null) {
                    scope.launch(Dispatchers.IO) {
                        try { GameTrainerBridge.trainerFreezeTick() } catch (_: Exception) {}
                    }
                    handler.postDelayed(this, 250L)
                }
            }
        }

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(0, 0, 0, dip(ctx, 24))
        }

        fun header(s: String) = col.addView(TextView(ctx).apply {
            text = s; setTextColor(mut); typeface = mono; textSize = 11f
            letterSpacing = 0.15f
            setPadding(dip(ctx, 16), dip(ctx, 12), dip(ctx, 16), dip(ctx, 4))
        })

        fun input(hintText: String, numeric: Boolean = false): EditText = EditText(ctx).apply {
            setTextColor(txt); typeface = mono; textSize = 12f
            hint = hintText
            setHintTextColor(Color.parseColor("#5c6575"))
            setSingleLine(true)
            inputType = if (numeric) {
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
            background = GradientDrawable().apply {
                setColor(surf); setStroke(dp1(ctx), brd); cornerRadius = dip(ctx, 4).toFloat()
            }
            setPadding(dip(ctx, 12), dip(ctx, 10), dip(ctx, 12), dip(ctx, 10))
        }

        fun outlineBtn(label: String, color: Int, onClick: () -> Unit): TextView = TextView(ctx).apply {
            text = label; setTextColor(color); typeface = mono; textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dip(ctx, 12), dip(ctx, 9), dip(ctx, 12), dip(ctx, 9))
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT); setStroke(dp1(ctx), color); cornerRadius = dip(ctx, 4).toFloat()
            }
            minimumHeight = dip(ctx, 40)
            setOnClickListener { onClick() }
        }

        fun filledBtn(label: String, onClick: () -> Unit): TextView = TextView(ctx).apply {
            text = label; setTextColor(bg); typeface = mono; textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dip(ctx, 12), dip(ctx, 9), dip(ctx, 12), dip(ctx, 9))
            background = GradientDrawable().apply {
                setColor(acc); cornerRadius = dip(ctx, 4).toFloat()
            }
            minimumHeight = dip(ctx, 40)
            setOnClickListener { onClick() }
        }

        fun rowLp(top: Int = 4, bottom: Int = 4) = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dip(ctx, 16), dip(ctx, top), dip(ctx, 16), dip(ctx, bottom)) }

        fun parseAddr(raw: String): Long? {
            val s = raw.trim()
            if (s.isEmpty()) return null
            return try {
                if (s.startsWith("0x", ignoreCase = true)) {
                    java.lang.Long.parseUnsignedLong(s.substring(2), 16)
                } else {
                    s.toLong()
                }
            } catch (_: Exception) {
                null
            }
        }

        // ---- 1. STATUS ----
        header("ENGINE STATUS")
        val statusText = TextView(ctx).apply {
            text = if (GameTrainerBridge.available) {
                "native bridge: OK (mem_trainer Rust aktif)\nscope: proses child offline milik ExeStart"
            } else {
                "native bridge: TIDAK ADA\nrebuild APK lewat GitHub Actions untuk mengaktifkan"
            }
            setTextColor(if (GameTrainerBridge.available) ok else err)
            typeface = mono; textSize = 11f
            setPadding(dip(ctx, 16), dip(ctx, 2), dip(ctx, 16), dip(ctx, 6))
        }
        col.addView(statusText)

        // ---- 2. ATTACH PID ----
        header("PROCESS (PID)")
        val attachStatus = TextView(ctx).apply {
            text = "Status: belum attach"
            setTextColor(mut); typeface = mono; textSize = 11f
            setPadding(dip(ctx, 16), dip(ctx, 2), dip(ctx, 16), dip(ctx, 4))
        }
        val pidInput = input("PID proses Wine/game (mis. 12345)", numeric = true)
        val attachRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        attachRow.addView(pidInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        attachRow.addView(Space(ctx), LinearLayout.LayoutParams(dip(ctx, 8), 1))
        attachRow.addView(filledBtn("ATTACH") {
            if (!GameTrainerBridge.available) {
                Toast.makeText(ctx, "Native bridge tidak tersedia", Toast.LENGTH_SHORT).show()
                return@filledBtn
            }
            val pid = pidInput.text.toString().trim().toIntOrNull()
            if (pid == null || pid <= 0) {
                Toast.makeText(ctx, "Masukkan PID yang valid", Toast.LENGTH_SHORT).show()
                return@filledBtn
            }
            attachStatus.text = "Status: attaching PID $pid..."
            scope.launch(Dispatchers.IO) {
                val okAttach = try { GameTrainerBridge.trainerAttach(pid) } catch (_: Exception) { false }
                withContext(Dispatchers.Main) {
                    if (okAttach) {
                        attachedPid = pid
                        attachStatus.text = "Status: ATTACHED ke PID $pid"
                        attachStatus.setTextColor(ok)
                    } else {
                        attachedPid = null
                        attachStatus.text = "Status: gagal attach PID $pid (cek izin / proses masih hidup)"
                        attachStatus.setTextColor(err)
                    }
                }
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        col.addView(attachRow, rowLp())
        col.addView(attachStatus)

        // ---- 3. SCANNER (i32) ----
        header("MEMORY SCANNER (INT32)")
        val scanValInput = input("Nilai i32 (mis. 100)", numeric = true)
        col.addView(scanValInput, rowLp())

        val narrowRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val narrowButtons = ArrayList<TextView>()
        narrowModes.forEachIndexed { idx, (mode, label) ->
            val b = TextView(ctx).apply {
                text = label; typeface = mono; textSize = 11f
                gravity = Gravity.CENTER
                setPadding(dip(ctx, 6), dip(ctx, 8), dip(ctx, 6), dip(ctx, 8))
                setOnClickListener {
                    selectedNarrowMode = mode
                    narrowButtons.forEachIndexed { bi, bv ->
                        val active = narrowModes[bi].first == selectedNarrowMode
                        bv.background = GradientDrawable().apply {
                            setColor(if (active) acc else Color.TRANSPARENT)
                            setStroke(dp1(ctx), if (active) acc else brd)
                            cornerRadius = dip(ctx, 4).toFloat()
                        }
                        bv.setTextColor(if (active) bg else mut)
                    }
                }
                val active = mode == selectedNarrowMode
                background = GradientDrawable().apply {
                    setColor(if (active) acc else Color.TRANSPARENT)
                    setStroke(dp1(ctx), if (active) acc else brd)
                    cornerRadius = dip(ctx, 4).toFloat()
                }
                setTextColor(if (active) bg else mut)
            }
            narrowButtons.add(b)
            narrowRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) marginStart = dip(ctx, 4)
            })
        }
        col.addView(narrowRow, rowLp(top = 6, bottom = 6))

        val scanResultInfo = TextView(ctx).apply {
            text = "Hasil scan: 0 alamat"
            setTextColor(mut); typeface = mono; textSize = 11f
            setPadding(dip(ctx, 16), dip(ctx, 4), dip(ctx, 16), dip(ctx, 4))
        }
        val matchesBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#060809"))
                setStroke(dp1(ctx), brd)
                cornerRadius = dip(ctx, 4).toFloat()
            }
            setPadding(dip(ctx, 8), dip(ctx, 6), dip(ctx, 8), dip(ctx, 6))
        }

        val addrInput = input("Alamat target (0x... atau desimal)")
        val writeValInput = input("Nilai baru i32", numeric = true)
        val labelInput = input("Label (mis. HP / Coin)")

        fun refreshMatches(totalCount: Int) {
            scanResultInfo.text = "Hasil scan: $totalCount alamat (tap untuk pilih)"
            matchesBox.removeAllViews()
            if (!GameTrainerBridge.available || totalCount <= 0) {
                matchesBox.addView(TextView(ctx).apply {
                    text = "Belum ada alamat cocok"
                    setTextColor(mut); typeface = mono; textSize = 11f
                    setPadding(dip(ctx, 6), dip(ctx, 4), dip(ctx, 6), dip(ctx, 4))
                })
                return
            }
            scope.launch(Dispatchers.IO) {
                val addrs = try { GameTrainerBridge.trainerMatches(40) } catch (_: Exception) { LongArray(0) }
                withContext(Dispatchers.Main) {
                    matchesBox.removeAllViews()
                    if (addrs.isEmpty()) {
                        matchesBox.addView(TextView(ctx).apply {
                            text = "Daftar alamat kosong"
                            setTextColor(mut); typeface = mono; textSize = 11f
                        })
                        return@withContext
                    }
                    for (a in addrs) {
                        val hex = "0x" + java.lang.Long.toUnsignedString(a, 16)
                        matchesBox.addView(TextView(ctx).apply {
                            text = "$hex  → tap untuk edit"
                            setTextColor(acc); typeface = mono; textSize = 11f
                            setPadding(dip(ctx, 6), dip(ctx, 6), dip(ctx, 6), dip(ctx, 6))
                            setOnClickListener {
                                addrInput.setText(hex)
                                Toast.makeText(ctx, "Dipilih: $hex", Toast.LENGTH_SHORT).show()
                            }
                        })
                    }
                }
            }
        }

        val scanBtnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        scanBtnRow.addView(filledBtn("SCAN EXACT") {
            if (!GameTrainerBridge.available || attachedPid == null) {
                Toast.makeText(ctx, "Attach PID dulu", Toast.LENGTH_SHORT).show()
                return@filledBtn
            }
            val v = scanValInput.text.toString().trim().toIntOrNull()
            if (v == null) {
                Toast.makeText(ctx, "Masukkan nilai integer", Toast.LENGTH_SHORT).show()
                return@filledBtn
            }
            scanResultInfo.text = "Scanning..."
            scope.launch(Dispatchers.IO) {
                val cnt = try { GameTrainerBridge.trainerScanExactI32(v) } catch (_: Exception) { -1 }
                withContext(Dispatchers.Main) {
                    if (cnt >= 0) refreshMatches(cnt)
                    else scanResultInfo.text = "Scan gagal (error native)"
                }
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        scanBtnRow.addView(Space(ctx), LinearLayout.LayoutParams(dip(ctx, 8), 1))
        scanBtnRow.addView(outlineBtn("NARROW", acc) {
            if (!GameTrainerBridge.available || attachedPid == null) {
                Toast.makeText(ctx, "Attach PID dulu", Toast.LENGTH_SHORT).show()
                return@outlineBtn
            }
            val v = scanValInput.text.toString().trim().toIntOrNull() ?: 0
            if (selectedNarrowMode == GameTrainerBridge.NARROW_EXACT && scanValInput.text.toString().trim().isEmpty()) {
                Toast.makeText(ctx, "Isi nilai untuk mode EXACT", Toast.LENGTH_SHORT).show()
                return@outlineBtn
            }
            scanResultInfo.text = "Narrowing..."
            scope.launch(Dispatchers.IO) {
                val cnt = try { GameTrainerBridge.trainerNarrowI32(selectedNarrowMode, v) } catch (_: Exception) { -1 }
                withContext(Dispatchers.Main) {
                    if (cnt >= 0) refreshMatches(cnt)
                    else scanResultInfo.text = "Narrow gagal (error native)"
                }
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        scanBtnRow.addView(Space(ctx), LinearLayout.LayoutParams(dip(ctx, 8), 1))
        scanBtnRow.addView(outlineBtn("CLEAR", err) {
            if (GameTrainerBridge.available) {
                scope.launch(Dispatchers.IO) {
                    try { GameTrainerBridge.trainerClear() } catch (_: Exception) {}
                }
            }
            refreshMatches(0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        col.addView(scanBtnRow, rowLp())
        col.addView(scanResultInfo)
        col.addView(matchesBox, rowLp(top = 4, bottom = 8))

        // ---- 4. WRITE & FREEZE ----
        header("WRITE & FREEZE ADDRESS")
        col.addView(labelInput, rowLp())
        col.addView(addrInput, rowLp())
        col.addView(writeValInput, rowLp())

        val freezeListBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#060809"))
                setStroke(dp1(ctx), brd)
                cornerRadius = dip(ctx, 4).toFloat()
            }
            setPadding(dip(ctx, 8), dip(ctx, 6), dip(ctx, 8), dip(ctx, 6))
        }

        fun renderFreezeList() {
            freezeListBox.removeAllViews()
            if (freezeEntries.isEmpty()) {
                freezeListBox.addView(TextView(ctx).apply {
                    text = "Belum ada entry freeze"
                    setTextColor(mut); typeface = mono; textSize = 11f
                    setPadding(dip(ctx, 6), dip(ctx, 4), dip(ctx, 6), dip(ctx, 4))
                })
                return
            }
            freezeEntries.forEachIndexed { idx, entry ->
                val hex = "0x" + java.lang.Long.toUnsignedString(entry.addr, 16)
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dip(ctx, 4), dip(ctx, 4), dip(ctx, 4), dip(ctx, 4))
                }
                row.addView(TextView(ctx).apply {
                    text = "${entry.label}\n$hex = ${entry.value}"
                    setTextColor(if (entry.frozen) acc else mut)
                    typeface = mono; textSize = 11f
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(outlineBtn(if (entry.frozen) "ON" else "OFF", if (entry.frozen) ok else mut) {
                    val next = !entry.frozen
                    freezeEntries[idx] = entry.copy(frozen = next)
                    if (GameTrainerBridge.available) {
                        scope.launch(Dispatchers.IO) {
                            try { GameTrainerBridge.trainerFreezeSet(entry.addr, entry.value, next) } catch (_: Exception) {}
                        }
                    }
                    renderFreezeList()
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                freezeListBox.addView(row)
            }
        }

        val editBtnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        editBtnRow.addView(filledBtn("WRITE ONCE") {
            val addr = parseAddr(addrInput.text.toString())
            val valI = writeValInput.text.toString().trim().toIntOrNull()
            if (addr == null || valI == null) {
                Toast.makeText(ctx, "Isi alamat dan nilai i32 valid", Toast.LENGTH_SHORT).show()
                return@filledBtn
            }
            if (!GameTrainerBridge.available || attachedPid == null) {
                Toast.makeText(ctx, "Attach PID dulu", Toast.LENGTH_SHORT).show()
                return@filledBtn
            }
            scope.launch(Dispatchers.IO) {
                val okWrite = try { GameTrainerBridge.trainerWriteI32(addr, valI) } catch (_: Exception) { false }
                withContext(Dispatchers.Main) {
                    Toast.makeText(ctx, if (okWrite) "Berhasil write $valI" else "Write gagal", Toast.LENGTH_SHORT).show()
                }
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        editBtnRow.addView(Space(ctx), LinearLayout.LayoutParams(dip(ctx, 8), 1))
        editBtnRow.addView(outlineBtn("ADD FREEZE", acc) {
            val addr = parseAddr(addrInput.text.toString())
            val valI = writeValInput.text.toString().trim().toIntOrNull()
            if (addr == null || valI == null) {
                Toast.makeText(ctx, "Isi alamat dan nilai i32 valid", Toast.LENGTH_SHORT).show()
                return@outlineBtn
            }
            val lbl = labelInput.text.toString().trim().ifEmpty { "Entry #${freezeEntries.size + 1}" }
            freezeEntries.add(GameTrainerBridge.CheatEntry(lbl, addr, valI, frozen = true))
            if (GameTrainerBridge.available) {
                scope.launch(Dispatchers.IO) {
                    try { GameTrainerBridge.trainerFreezeSet(addr, valI, true) } catch (_: Exception) {}
                }
            }
            renderFreezeList()
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        col.addView(editBtnRow, rowLp())

        col.addView(Switch(ctx).apply {
            text = "AUTO-TICK FREEZE (250ms)"
            setTextColor(txt); typeface = mono; textSize = 12f
            thumbTintList = ColorStateList.valueOf(acc)
            setPadding(dip(ctx, 16), dip(ctx, 6), dip(ctx, 16), dip(ctx, 4))
            setOnCheckedChangeListener { _, checked ->
                autoFreeze = checked
                handler.removeCallbacks(freezeRunnable)
                if (checked) handler.post(freezeRunnable)
            }
        })
        col.addView(freezeListBox, rowLp())

        // ---- 5. SAVE CHEAT TABLE ----
        header("CHEAT TABLE (JSON LOKAL)")
        val exeNameInput = input("Nama game/exe (mis. game.exe)")
        col.addView(exeNameInput, rowLp())
        col.addView(outlineBtn("SAVE TABLE JSON", ok) {
            val name = exeNameInput.text.toString().trim().ifEmpty { "session.exe" }
            val table = GameTrainerBridge.CheatTable(name, freezeEntries.toList())
            try {
                val f = GameTrainerBridge.saveTable(ctx, table)
                Toast.makeText(ctx, "Disimpan: ${f.name} (${freezeEntries.size} entry)", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                Toast.makeText(ctx, "Gagal menyimpan cheat table", Toast.LENGTH_SHORT).show()
            }
        }, rowLp())

        refreshMatches(0)
        renderFreezeList()

        return object : ScrollView(ctx) {
            override fun onDetachedFromWindow() {
                autoFreeze = false
                handler.removeCallbacks(freezeRunnable)
                scope.cancel()
                super.onDetachedFromWindow()
            }
        }.apply {
            setBackgroundColor(bg)
            addView(col)
        }
    }
}
