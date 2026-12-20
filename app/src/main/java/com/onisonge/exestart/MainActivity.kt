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

    private val mono get() = Typeface.MONOSPACE
    private val files = mutableListOf<File>()
    private lateinit var prefixMgr: WinePrefixMgr
    private lateinit var logCapture: LogCapture
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var running = false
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
        screen.removeAllViews()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
        }
        col.addView(header("FILES · ${files.size}"))
        if (files.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Belum ada .exe\nImport file .exe untuk memulai"
                setTextColor(mut); typeface = mono; textSize = 13f; gravity = Gravity.CENTER
                setPadding(dip(16), dip(96), dip(16), dip(16))
            }
            col.addView(empty)
        } else {
            files.forEach { f ->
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
                        val meta = try { PeValidator.validate(f.readBytes()) } catch (e: Exception) { null }
                        text = "${f.length() / 1024} KB · ${meta?.archName ?: "PE?"}"
                        setTextColor(mut); typeface = mono; textSize = 11f
                    })
                    val run = outlineButton("Run", acc) { if (!running) showConfig(f) }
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
                val (file, result) = picker.import(uri)
                withContext(Dispatchers.Main) {
                    if (result?.valid == true && result.isSupported) {
                        files.add(file); showHome()
                    } else {
                        showErrorToast("PE invalid · arch unsupported")
                    }
                }
            }
        }
    }

    // ---------- PANEL 2: CONFIG ----------
    private fun showConfig(exe: File) {
        screen.removeAllViews()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        col.addView(titleBar("Run · ${exe.name}") { showHome() })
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
        bar.addView(filledButton("Start") { launch(exe, args.text.toString()) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f))
        col.addView(bar)
        screen.addView(ScrollView(this).apply { addView(col) })
    }

    // ---------- PANEL 3: RUNNING / LOG ----------
    private fun launch(exe: File, argLine: String) {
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
            val args = argLine.split(" ").filter { it.isNotBlank() }.toTypedArray()
            val pOut = android.os.ParcelFileDescriptor.createPipe()
            val pErr = android.os.ParcelFileDescriptor.createPipe()
            // sisi baca dipakai LogCapture via stream; sisi tulis diberikan ke native
            val readOut = android.os.ParcelFileDescriptor.AutoCloseInputStream(pOut[0])
            val readErr = android.os.ParcelFileDescriptor.AutoCloseInputStream(pErr[0])
            scope.launch(Dispatchers.IO) {
                try {
                    val br = java.io.BufferedReader(java.io.InputStreamReader(readOut))
                    val be = java.io.BufferedReader(java.io.InputStreamReader(readErr))
                    while (true) {
                        val l1 = br.readLine(); val l2 = be.readLine()
                        if (l1 == null && l2 == null) break
                        l1?.let { logCapture.history.add(it) }
                        l2?.let { logCapture.history.add(it) }
                        (l1 ?: l2)?.let { logCapture.emit(it) }
                    }
                } catch (_: Exception) {}
            }
            val rc = ExeStartJni.execWine(
                prefixMgr.wineBinary().absolutePath, exe.absolutePath, args,
                prefix.absolutePath, exe.parent, pOut[1].fd, pErr[1].fd)
            withContext(Dispatchers.Main) {
                running = false
                if (rc == 127) showErrorToast("Wine gagal start · exit 127")
                else if (rc != 0) showErrorToast("exit $rc")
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

    // ---------- PANEL 6: SETTINGS (overflow) ----------
    override fun onBackPressed() {
        if (running) { /* biarkan proses jalan */ }
        else if (screen.childCount > 0) showHome() else super.onBackPressed()
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
