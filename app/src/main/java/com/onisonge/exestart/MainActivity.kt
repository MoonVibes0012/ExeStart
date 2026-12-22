package com.onisonge.exestart

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlinx.coroutines.*
import java.io.File

/**
 * ExeStart rev A — UI programatik (Views) sesuai docs/UI_TOKENS.md:
 * dark-only, mono, radius 4px, aksen teal tunggal, tanpa gradient/shadow.
 * Panel: Home · Config · Running/Log · Error modal · Toast · Settings.
 */
class MainActivity : Activity() {

    private val bg = Color.parseColor("#0a0c10")
    private val surf = Color.parseColor("#141820")
    private val brd = Color.parseColor("#2a3040")
    private val txt = Color.parseColor("#e6e9ef")
    private val mut = Color.parseColor("#8a93a4")
    private val acc = Color.parseColor("#4ba3a3")
    private val err = Color.parseColor("#d95757")
    private val okColor = Color.parseColor("#4ba36c")

    private val mono get() = Typeface.MONOSPACE
    private val files = mutableListOf<File>()
    private val pickers = mutableListOf<ExeFilePicker.ImportResult>()
    private lateinit var prefixMgr: WinePrefixMgr
    private lateinit var logCapture: LogCapture
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var running = false
    private var currentScreen = "home"
    private lateinit var root: LinearLayout
    private lateinit var screen: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefixMgr = WinePrefixMgr(this)
        logCapture = LogCapture()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
        }
        screen = FrameLayout(this)
        root.addView(titleBar("ExeStart", home = true))
        root.addView(screen, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        scope.launch(Dispatchers.IO) {
            val existing = ExeFilePicker(applicationContext).loadExisting()
            if (existing.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    pickers.clear()
                    pickers.addAll(existing)
                    if (currentScreen == "home") showHome()
                }
            }
        }
        showHome()
    }

    private fun titleBar(title: String, home: Boolean = false, action: (() -> Unit)? = null): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dip(16), dip(12), dip(16), dip(12))
            setBackgroundColor(bg)
        }
        if (!home) {
            val back = TextView(this).apply {
                text = "←"; setTextColor(txt); typeface = mono; textSize = 16f
                setPadding(0, 0, dip(12), 0)
                setOnClickListener { action?.invoke() }
            }
            bar.addView(back)
        }
        bar.addView(TextView(this).apply {
            text = title; setTextColor(txt); typeface = mono; textSize = 15f
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (home) {
            bar.addView(TextView(this).apply {
                text = "SETTINGS"; setTextColor(acc); typeface = mono; textSize = 11f
                letterSpacing = 0.1f
                setPadding(dip(8), dip(4), dip(8), dip(4))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.TRANSPARENT); setStroke(dip1, acc); cornerRadius = dip(4).toFloat()
                }
                setOnClickListener { showSettings() }
            })
        }
        return bar
    }

    private fun header(s: String): View = TextView(this).apply {
        text = s; setTextColor(mut); typeface = mono; textSize = 11f
        letterSpacing = 0.15f; setPadding(dip(16), dip(12), dip(16), dip(4))
    }

    private fun outlineButton(label: String, color: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label; setTextColor(color); typeface = mono; textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dip(16), dip(10), dip(16), dip(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.TRANSPARENT); setStroke(dip1, color); cornerRadius = dip(4).toFloat()
            }
            minimumHeight = dip(44)
            setOnClickListener { onClick() }
        }

    private val dip1 get() = (resources.displayMetrics.density).toInt().coerceAtLeast(1)
    fun dip(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun filledButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label; setTextColor(bg); typeface = mono; textSize = 13f
            gravity = Gravity.CENTER; setPadding(dip(16), dip(10), dip(16), dip(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(acc); cornerRadius = dip(4).toFloat()
            }
            minimumHeight = dip(44)
            setOnClickListener { onClick() }
        }

    // ---------- PANEL 1: HOME ----------
    private fun showHome() {
        currentScreen = "home"
        screen.removeAllViews()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
        }
        col.addView(header("FILES · ${pickers.size}"))
        if (pickers.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Belum ada .exe\nImport file .exe untuk memulai"
                setTextColor(mut); typeface = mono; textSize = 13f; gravity = Gravity.CENTER
                setPadding(dip(16), dip(96), dip(16), dip(16))
            }
            col.addView(empty)
        } else {
            pickers.forEach { imp ->
                val f = imp.file
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setBackgroundColor(surf)
                    setPadding(dip(16), dip(12), dip(16), dip(12))
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(surf); setStroke(dip1, brd); cornerRadius = dip(4).toFloat()
                    }
                    val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT)
                    lp.setMargins(dip(16), dip(8), dip(16), dip(8))
                    addView(TextView(this@MainActivity).apply {
                        text = f.name; setTextColor(txt); typeface = mono; textSize = 13f
                        setTypeface(mono, Typeface.BOLD)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = "${f.length() / 1024} KB · ${imp.ext?.archName ?: "PE?"}"
                        setTextColor(mut); typeface = mono; textSize = 11f
                    })
                    val run = outlineButton("Run", acc) { if (!running) showConfig(imp) }
                    run.gravity = Gravity.END
                    addView(run, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END })
                }
                col.addView(card, card.layoutParams ?: LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }
        val spacer = Space(this)
        col.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
        col.addView(filledButton("+ Import .exe") { pickExe() })
        val wrap = FrameLayout(this)
        val sv = ScrollView(this); sv.addView(col)
        wrap.addView(sv)
        screen.addView(wrap)
    }

    private fun pickExe() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE); type = "*/*"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 42)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            scope.launch(Dispatchers.IO) {
                val picker = ExeFilePicker(applicationContext)
                val result = try { picker.import(uri) } catch (e: Exception) { null }
                withContext(Dispatchers.Main) {
                    when {
                        result == null -> showErrorToast("Import gagal — tidak bisa membuka file")
                        result.invalidReason != null -> showErrorToast(result.invalidReason!!)
                        result.ext?.valid == true -> {
                            pickers.add(result)
                            showHome()
                        }
                        else -> showErrorToast("Bukan file .exe yang valid")
                    }
                }
            }
        }
        // 43 = import layout controller JSON (Settings → Controller → Import)
        if (requestCode == 43 && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                val json = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                val prefs = com.onisonge.exestart.controller.ControllerPrefs(applicationContext)
                val okImport = json != null && prefs.importJson(json, prefs.preset)
                if (okImport) {
                    com.onisonge.exestart.controller.VirtualControllerService
                        .sendAction(applicationContext,
                            com.onisonge.exestart.controller.VirtualControllerService.ACTION_APPLY)
                    showErrorToast("Layout diimport → ${prefs.preset}")
                } else showErrorToast("JSON layout tidak valid")
            } catch (_: Exception) {
                showErrorToast("Import layout gagal")
            }
            showSettings()
        }
    }

    // ---------- PANEL 2: CONFIG ----------
    private fun showConfig(imp: ExeFilePicker.ImportResult) {
        currentScreen = "config"
        screen.removeAllViews()
        val exe = imp.file
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        col.addView(titleBar("Run · ${exe.name}") { showHome() })

        // Warning PE extended (validate ulang via picker.analyze — hasil disimpan)
        val warnings = imp.ext?.warnings() ?: listOf(
            PeValidatorExt.Warning(true, imp.invalidReason ?: "Bukan file .exe yang valid"))
        val hardBlock = warnings.any { it.error }
        if (warnings.isNotEmpty()) {
            col.addView(header("PE CHECK"))
            for (w in warnings) {
                col.addView(TextView(this).apply {
                    text = if (w.error) "STOP · ${w.message}" else "WARN · ${w.message}"
                    setTextColor(if (w.error) err else if (w.message.startsWith("OK")) okColor else mut)
                    typeface = mono; textSize = 12f
                    setPadding(dip(16), dip(2), dip(16), dip(2))
                })
            }
        }

        col.addView(header("ARGUMENTS"))
        val args = EditText(this).apply {
            setTextColor(txt); typeface = mono; textSize = 12f; hint = "--file \"test.txt\""
            setHintTextColor(Color.parseColor("#5c6575"))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(surf); setStroke(dip1, brd); cornerRadius = dip(4).toFloat()
            }
            setPadding(dip(12), dip(10), dip(12), dip(10))
        }
        col.addView(args, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(dip(16), 0, dip(16), 0) })
        col.addView(header("PREFIX"))
        col.addView(TextView(this).apply {
            text = "default · ~/.exestart/wineprefix"; setTextColor(acc); typeface = mono; textSize = 12f
            setPadding(dip(16), dip(4), dip(16), dip(4))
        })
        col.addView(header("DISPLAY"))
        col.addView(TextView(this).apply {
            text = "Match screen · GPU: Software (swiftshader)"; setTextColor(mut)
            typeface = mono; textSize = 12f; setPadding(dip(16), dip(4), dip(16), dip(4))
        })
        val spacer = Space(this)
        col.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dip(16), dip(8), dip(16), dip(16)) }
        bar.addView(outlineButton("Cancel", mut) { showHome() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.3f))
        bar.addView(Space(this), LinearLayout.LayoutParams(dip(8), 1))
        val startBtn = filledButton("Start") { if (!hardBlock) launch(exe, args.text.toString()) }
        if (hardBlock) {
            startBtn.isEnabled = false
            startBtn.alpha = 0.4f
        }
        bar.addView(startBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f))
        col.addView(bar)
        screen.addView(ScrollView(this).apply { addView(col) })
        enterImmersive()
    }

    // ---------- PANEL 3: RUNNING / LOG ----------
    private fun launch(exe: File, argLine: String) {
        currentScreen = "running"
        val prefix = prefixMgr.ensurePrefix()
        running = true
        screen.removeAllViews()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        col.addView(titleBar("Running · ${exe.name}") { if (!running) showHome() })
        val stopBtn = outlineButton("Stop", err) {
            running = false
            showErrorToast("Stop dikirim · proses dihentikan")
        }
        (stopBtn.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.gravity = Gravity.END
        }
        col.addView(stopBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END; setMargins(dip(16), 0, dip(16), 0) })
        val logView = TextView(this).apply {
            setTextColor(mut); typeface = mono; textSize = 11f
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#060809")); setStroke(dip1, brd); cornerRadius = dip(4).toFloat()
            }
            setPadding(dip(12), dip(12), dip(12), dip(12))
        }
        col.addView(ScrollView(this).apply {
            addView(logView); setBackgroundColor(bg)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            setMargins(dip(16), dip(8), dip(16), dip(8))
        })
        screen.addView(col)
        scope.launch(Dispatchers.IO) {
            val args = splitArgs(argLine)
            val pOut = android.os.ParcelFileDescriptor.createPipe()
            val pErr = android.os.ParcelFileDescriptor.createPipe()
            val readOut = android.os.ParcelFileDescriptor.AutoCloseInputStream(pOut[0])
            val readErr = android.os.ParcelFileDescriptor.AutoCloseInputStream(pErr[0])
            val uiLog = ArrayDeque<String>()
            fun pushLog(line: String) {
                logCapture.emit(line)
                synchronized(uiLog) {
                    uiLog.addLast(line)
                    while (uiLog.size > 200) uiLog.removeFirst()
                }
                val snap = synchronized(uiLog) { uiLog.joinToString("\n") }
                runOnUiThread { logView.text = snap }
            }
            scope.launch(Dispatchers.IO) {
                try {
                    java.io.BufferedReader(java.io.InputStreamReader(readOut)).useLines { seq ->
                        seq.forEach { pushLog(it) }
                    }
                } catch (_: Exception) {}
            }
            scope.launch(Dispatchers.IO) {
                try {
                    java.io.BufferedReader(java.io.InputStreamReader(readErr)).useLines { seq ->
                        seq.forEach { pushLog(it) }
                    }
                } catch (_: Exception) {}
            }
            val rc = try {
                ExeStartJni.execWine(
                    prefixMgr.wineBinary().absolutePath, exe.absolutePath, args,
                    prefix.absolutePath, exe.parent, pOut[1].fd, pErr[1].fd)
            } finally {
                try { pOut[1].close() } catch (_: Exception) {}
                try { pErr[1].close() } catch (_: Exception) {}
            }
            withContext(Dispatchers.Main) {
                running = false
                if (rc == 127) showErrorToast("Wine gagal start · exit 127")
                else if (rc != 0) showErrorToast("exit $rc")
                pushLog("[ExeStart] selesai (exit $rc) — ketuk ← untuk kembali")
            }
        }
    }

    // ---------- PANEL 4/5: TOAST + MODAL ----------
    private fun showErrorToast(msg: String) {
        val t = Toast(this)
        val v = TextView(this).apply {
            text = msg; setTextColor(txt); typeface = mono; textSize = 12f
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(surf); setStroke(dip1, err); cornerRadius = dip(4).toFloat()
            }
            setPadding(dip(16), dip(12), dip(16), dip(12))
        }
        t.view = v; t.duration = Toast.LENGTH_LONG
        t.setGravity(Gravity.BOTTOM or Gravity.CENTER, 0, dip(48))
        t.show()
    }

    private fun showErrorModal(title: String, body: String) {
        val dlg = android.app.Dialog(this)
        dlg.setContentView(TextView(this).apply {
            text = "$title\n\n$body"; setTextColor(txt); typeface = mono; textSize = 12f
            setPadding(dip(20), dip(20), dip(20), dip(20))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(surf); setStroke(dip1, brd); cornerRadius = dip(4).toFloat()
            }
            setOnClickListener { dlg.dismiss() }
        })
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.show()
    }

    // ---------- PANEL 6: SETTINGS + CONTROLLER ----------
    private fun showSettings() {
        currentScreen = "settings"
        screen.removeAllViews()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        col.addView(titleBar("Settings") { showHome() })

        col.addView(header("RUNTIME"))
        val jni = com.onisonge.exestart.controller.GameControllerBridge.available
        val wineBin = prefixMgr.wineBinary()
        col.addView(kv("native bridge", if (jni) "libexestart_jni (Rust) OK" else "TIDAK ADA"))
        col.addView(kv("wine runtime", if (wineBin.exists()) "OK · ${wineBin.name}" else "belum ada (no-wine rev B)"))
        col.addView(kv("prefix", prefixMgr.prefixDir.absolutePath))

        col.addView(com.onisonge.exestart.ui.ControllerSettingsScreen.build(
            this,
            onOpenTest = { showControllerTest() },
            onImportRequest = { pickLayoutJson() },
            onOpenCheatMode = { showCheatMode() }
        ))

        col.addView(header("ABOUT"))
        col.addView(TextView(this).apply {
            text = "ExeStart 0.2.0-revB · minSdk 26 (Android 8)\n" +
                "Box64 v0.3.8 (pin 81c56d7) · Wine deferred\n" +
                "docs/WINE_ANDROID8_MIGRATION.md · docs/VIRTUAL_CONTROLLER.md"
            setTextColor(mut); typeface = mono; textSize = 11f
            setPadding(dip(16), 0, dip(16), dip(24))
        })
        screen.addView(ScrollView(this).apply { addView(col); setBackgroundColor(bg) })
        exitImmersive()
    }

    private fun kv(k: String, v: String): View = TextView(this).apply {
        text = "$k: $v"; setTextColor(mut); typeface = mono; textSize = 12f
        setPadding(dip(16), dip(2), dip(16), dip(2))
    }

    private fun showControllerTest() {
        currentScreen = "test"
        screen.removeAllViews()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        col.addView(titleBar("Controller Test") { showSettings() })
        col.addView(com.onisonge.exestart.ui.ControllerTestScreen.build(this))
        screen.addView(col)
    }

    private fun showCheatMode() {
        currentScreen = "cheat"
        screen.removeAllViews()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        col.addView(titleBar("Cheat Mode") { showSettings() })
        col.addView(com.onisonge.exestart.ui.CheatModeScreen.build(this))
        screen.addView(col)
    }

    override fun onBackPressed() {
        when (currentScreen) {
            "running" -> { /* biarkan proses jalan */ }
            "test", "cheat" -> showSettings()
            "config", "settings" -> showHome()
            else -> super.onBackPressed()
        }
    }

    private fun pickLayoutJson() {
        val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE); type = "*/*"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 43)
    }

    private fun enterImmersive() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    private fun exitImmersive() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    private fun splitArgs(raw: String): Array<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                quote != null && ch == quote -> quote = null
                quote == null && (ch == '"' || ch == '\'') -> quote = ch
                quote == null && ch.isWhitespace() -> {
                    if (cur.isNotEmpty()) { out.add(cur.toString()); cur.setLength(0) }
                }
                else -> cur.append(ch)
            }
            i++
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out.toTypedArray()
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
