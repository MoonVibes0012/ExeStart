package com.onisonge.exestart

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlinx.coroutines.*
import com.onisonge.exestart.dev.StorageQuotaPolicy
import com.onisonge.exestart.dev.StorageQuotaPrefs
import com.onisonge.exestart.dev.HardwareProfile
import com.onisonge.exestart.dev.LinuxCompatTuner
import com.onisonge.exestart.dev.LoopGuard
import com.onisonge.exestart.dev.RunResultPolicy
import com.onisonge.exestart.dev.RuntimeClassifier
import java.io.File

/**
 * ExeStart — UI programatik (Views) sesuai wireframe & docs/UI_TOKENS.md:
 * dark-only (#0a0c10 / #141820 / #2a3040), mono, radius 4dp, aksen teal tunggal (#4ba3a3),
 * tanpa gradient/shadow. Panel: P1 Home · P2 Config · P3 Running/Log · P4 Empty/Toast ·
 * P5 Error Modal · P6 Settings (tetap memakai UI existing).
 */
class MainActivity : Activity() {

    private val bg = Color.parseColor("#0a0c10")
    private val surf = Color.parseColor("#141820")
    private val surfDeep = Color.parseColor("#060809")
    private val brd = Color.parseColor("#2a3040")
    private val txt = Color.parseColor("#e6e9ef")
    private val mut = Color.parseColor("#8a93a4")
    private val acc = Color.parseColor("#4ba3a3")
    private val err = Color.parseColor("#d95757")
    private val okColor = Color.parseColor("#4ba36c")

    private val mono get() = Typeface.MONOSPACE
    private val dip1 get() = resources.displayMetrics.density.toInt().coerceAtLeast(1)
    fun dip(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private val pickers = mutableListOf<ExeFilePicker.ImportResult>()
    private lateinit var prefixMgr: WinePrefixMgr
    private lateinit var logCapture: LogCapture
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var running = false
    private var currentScreen = "home"
    // BH-116: latch anti-loop lapis 1; di-reset tiap Run baru.
    @Volatile private var antiLoopTripped = false
    private var runJob: Job? = null
    private var outJob: Job? = null
    private var errJob: Job? = null
    private var timerJob: Job? = null
    private val activePipes = mutableListOf<android.os.ParcelFileDescriptor>()
    private lateinit var screen: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefixMgr = WinePrefixMgr(this)
        logCapture = LogCapture()
        screen = FrameLayout(this).apply { setBackgroundColor(bg) }
        setContentView(screen)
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

    // ---------- HELPERS ----------

    private fun boxBg(fill: Int, stroke: Int = Color.TRANSPARENT, strokePx: Int = dip1, radiusDp: Int = 4): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            if (stroke != Color.TRANSPARENT) setStroke(strokePx, stroke)
            cornerRadius = dip(radiusDp).toFloat()
        }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(brd)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dip1)
    }

    private fun titleBar(
        title: String,
        home: Boolean = false,
        rightView: View? = null,
        onBack: (() -> Unit)? = null
    ): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dip(16), dip(10), dip(16), dip(10))
            setBackgroundColor(bg)
            minimumHeight = dip(48)
        }
        if (home) {
            bar.addView(TextView(this).apply {
                text = "≡"
                setTextColor(txt); typeface = mono; textSize = 18f
                setPadding(0, 0, dip(12), 0)
            })
        } else {
            val back = TextView(this).apply {
                text = "›"
                setTextColor(txt); typeface = mono; textSize = 20f
                gravity = Gravity.CENTER
                minimumWidth = dip(32); minimumHeight = dip(36)
                rotation = 180f // panah kiri tipis selaras wireframe
                setPadding(dip(4), 0, dip(8), 0)
                setOnClickListener { onBack?.invoke() }
            }
            bar.addView(back)
        }
        bar.addView(TextView(this).apply {
            text = title
            setTextColor(txt); typeface = mono; textSize = 15f
            setTypeface(mono, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (home) {
            bar.addView(TextView(this).apply {
                text = "SETTINGS"
                setTextColor(acc); typeface = mono; textSize = 11f
                letterSpacing = 0.1f
                setPadding(dip(10), dip(6), dip(10), dip(6))
                background = boxBg(Color.TRANSPARENT, acc)
                setOnClickListener { showSettings() }
            })
        } else if (rightView != null) {
            bar.addView(rightView)
        }
        return bar
    }

    private fun header(s: String, topDp: Int = 14): TextView = TextView(this).apply {
        text = s
        setTextColor(mut); typeface = mono; textSize = 11f
        letterSpacing = 0.16f
        setPadding(dip(16), dip(topDp), dip(16), dip(6))
    }

    private fun outlineButton(label: String, color: Int, textSizeSp: Float = 12f, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label; setTextColor(color); typeface = mono; textSize = textSizeSp
            gravity = Gravity.CENTER
            setPadding(dip(14), dip(8), dip(14), dip(8))
            background = boxBg(Color.TRANSPARENT, color)
            minimumHeight = dip(44)
            setOnClickListener { onClick() }
        }

    private fun filledButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label; setTextColor(bg); typeface = mono; textSize = 13f
            setTypeface(mono, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dip(16), dip(10), dip(16), dip(10))
            background = boxBg(acc)
            minimumHeight = dip(44)
            setOnClickListener { onClick() }
        }

    private fun inputBox(initial: String = "", hintText: String = ""): EditText = EditText(this).apply {
        setText(initial)
        setTextColor(txt); typeface = mono; textSize = 12f
        hint = hintText
        setHintTextColor(Color.parseColor("#5c6575"))
        setSingleLine(true)
        background = boxBg(surf, brd)
        setPadding(dip(12), dip(10), dip(12), dip(10))
        minimumHeight = dip(42)
    }

    /** Ikon kotak kosong tipis bergaya Lucide untuk panel P4 EMPTY. */
    private class EmptyBoxIcon(context: Context, private val strokeColor: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = (1.6f * context.resources.displayMetrics.density).coerceAtLeast(1.5f)
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = w * 0.14f
            val left = pad; val right = w - pad
            val top = pad; val bot = h - pad
            val foldY = top + (bot - top) * 0.34f
            path.reset()
            path.moveTo(left + w * 0.08f, top)
            path.lineTo(right - w * 0.08f, top)
            path.lineTo(right, foldY)
            path.lineTo(right, bot)
            path.lineTo(left, bot)
            path.lineTo(left, foldY)
            path.close()
            canvas.drawPath(path, paint)
            canvas.drawLine(left, foldY, right, foldY, paint)
        }
    }

    private fun kotlinFolderSizeBytes(dir: File): Long {
        var bytes = 0L
        try {
            dir.walkTopDown().maxDepth(4).forEach { if (it.isFile) bytes += it.length() }
        } catch (_: Exception) {}
        return bytes
    }

    private fun folderSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (ExeStartJni.available) {
            val native = runCatching { ExeStartJni.directorySizeBytes(dir.absolutePath, 4) }.getOrDefault(-1L)
            if (native >= 0L) return native
        }
        return kotlinFolderSizeBytes(dir)
    }

    private fun folderSizeMb(dir: File): String {
        val bytes = folderSizeBytes(dir)
        return "${bytes / (1024 * 1024)} MB"
    }

    /**
     * BH-105 (optimasi Level 2): pengukuran guard pertumbuhan hanya pada pohon
     * VOLATILE (work, prefix, cache, dan core/log/trace/dmp top-level). Pohon
     * `filesDir/wine` statis ±350 MB setelah staging; menelusurnya tiap 1 detik
     * membuang I/O dan tidak pernah berubah selama run, sehingga tidak relevan
     * untuk deteksi kebocoran disk saat exe berjalan.
     */
    private fun volatileStorageBytes(): Long {
        var total = 0L
        listOf(File(filesDir, "work"), File(filesDir, "prefix"), cacheDir).forEach { dir ->
            total += runCatching { ExeStartJni.directorySizeBytes(dir.absolutePath, 12) }
                .getOrDefault(0L)
        }
        filesDir.listFiles()?.forEach { f ->
            if (f.isFile && (
                        f.name.startsWith("core.") || f.name == "core" ||
                            f.name.endsWith(".log") || f.name.endsWith(".trace") || f.name.endsWith(".dmp")
                        )
            ) {
                total += f.length()
            }
        }
        return total
    }

    /** BH-62: ruang kosong di partisi private app; -1 jika StatFs gagal. */
    private fun availableAppBytes(): Long = try {
        StatFs(filesDir.absolutePath).availableBytes
    } catch (_: Throwable) {
        -1L
    }

    /**
     * BH-108 (dev): total pemakaian storage aplikasi = `filesDir` + `cacheDir`,
     * termasuk aset Wine statis (beda dengan [volatileStorageBytes] yang hanya
     * pohon volatile). Dipakai quota absolut 1..4 GiB dari panel DEVELOPER.
     */
    private fun appTotalBytes(): Long {
        var total = 0L
        listOf(filesDir, cacheDir).forEach { dir ->
            total += runCatching { ExeStartJni.directorySizeBytes(dir.absolutePath, 12) }
                .getOrDefault(0L)
        }
        return total.coerceAtLeast(0L)
    }

    // ---------- PANEL 1 & 4: HOME (list / empty) ----------
    private fun showHome() {
        currentScreen = "home"
        screen.removeAllViews()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        root.addView(titleBar("ExeStart", home = true))
        root.addView(divider())

        val body = FrameLayout(this)
        if (pickers.isEmpty()) {
            // P4 · Empty state sesuai wireframe
            val emptyCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dip(24), dip(24), dip(24), dip(24))
            }
            emptyCol.addView(
                EmptyBoxIcon(this, Color.parseColor("#5c6575")),
                LinearLayout.LayoutParams(dip(56), dip(56)).apply { bottomMargin = dip(16) }
            )
            emptyCol.addView(TextView(this).apply {
                text = "Belum ada .exe"
                setTextColor(txt); typeface = mono; textSize = 13f
                setTypeface(mono, Typeface.BOLD)
                gravity = Gravity.CENTER
            })
            emptyCol.addView(TextView(this).apply {
                text = "Import file .exe untuk memulai"
                setTextColor(mut); typeface = mono; textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dip(6), 0, 0)
            })
            body.addView(emptyCol, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
        } else {
            // P1 · List card sesuai wireframe
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(bg)
                setPadding(0, 0, 0, dip(12))
            }
            col.addView(header("FILES · ${pickers.size}"))
            pickers.forEach { imp ->
                val f = imp.file
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = boxBg(surf, brd)
                    setPadding(dip(14), dip(12), dip(14), dip(10))
                }
                val topRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val metaCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                metaCol.addView(TextView(this).apply {
                    text = f.name
                    setTextColor(txt); typeface = mono; textSize = 13f
                    setTypeface(mono, Typeface.BOLD)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                metaCol.addView(TextView(this).apply {
                    text = "${f.length() / 1024} KB · ${imp.ext?.archName ?: "PE?"}"
                    setTextColor(mut); typeface = mono; textSize = 11f
                    setPadding(0, dip(2), 0, 0)
                })
                topRow.addView(metaCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dip(12)
                })
                val runBtn = outlineButton("Run", acc, textSizeSp = 12f) {
                    if (!running) showConfig(imp)
                }.apply {
                    minimumHeight = dip(38)
                    minimumWidth = dip(68)
                    setPadding(dip(14), dip(6), dip(14), dip(6))
                }
                topRow.addView(runBtn, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ))
                card.addView(topRow)

                val bottomRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dip(6), 0, 0)
                }
                bottomRow.addView(TextView(this).apply {
                    text = f.absolutePath
                    setTextColor(Color.parseColor("#6c7688"))
                    typeface = mono; textSize = 10f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val menuBtn = TextView(this).apply {
                    text = "···"
                    setTextColor(mut); typeface = mono; textSize = 14f
                    gravity = Gravity.CENTER
                    setPadding(dip(8), dip(2), dip(4), dip(2))
                    setOnClickListener { showItemMenu(it, imp) }
                }
                bottomRow.addView(menuBtn)
                card.addView(bottomRow)

                val cardLp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dip(16), dip(6), dip(16), dip(6)) }
                col.addView(card, cardLp)
            }
            col.addView(TextView(this).apply {
                text = "tap Run → config · tap ··· → menu (Config / Remove)"
                setTextColor(Color.parseColor("#5c6575"))
                typeface = mono; textSize = 10f
                setPadding(dip(16), dip(10), dip(16), dip(8))
            })
            body.addView(ScrollView(this).apply {
                setBackgroundColor(bg)
                addView(col)
            })
        }
        root.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Fixed bottom bar (touch >= 44dp)
        root.addView(divider())
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dip(16), dip(10), dip(16), dip(14))
        }
        bottomBar.addView(filledButton("+ Import .exe") { pickExe() },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(bottomBar)

        screen.addView(root)
        exitImmersive()
    }

    private fun showItemMenu(anchor: View, imp: ExeFilePicker.ImportResult) {
        val pm = PopupMenu(this, anchor)
        pm.menu.add(0, 1, 0, "Config")
        pm.menu.add(0, 2, 1, "Remove")
        pm.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> if (!running) showConfig(imp)
                2 -> {
                    // BH-102: hapus berdasarkan identitas path, bukan `idx` yang
                    // bisa basi bila daftar berubah antara menu dibuka dan diklik.
                    try { imp.file.delete() } catch (_: Exception) {}
                    val pos = pickers.indexOfFirst { it.file.absolutePath == imp.file.absolutePath }
                    if (pos >= 0) pickers.removeAt(pos)
                    showHome()
                }
            }
            true
        }
        pm.show()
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
                val result = try { picker.import(uri) } catch (_: Exception) { null }
                withContext(Dispatchers.Main) {
                    when {
                        result == null -> showErrorToast("Import gagal — tidak bisa membuka file") { pickExe() }
                        result.invalidReason != null -> showErrorToast(result.invalidReason) { pickExe() }
                        result.ext?.valid == true -> {
                            pickers.add(result)
                            showHome()
                        }
                        else -> showErrorToast("Bukan file .exe yang valid") { pickExe() }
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

    // ---------- PANEL 2: CONFIG / LAUNCH ----------
    private fun showConfig(imp: ExeFilePicker.ImportResult) {
        currentScreen = "config"
        screen.removeAllViews()
        val exe = imp.file
        val warnings = imp.ext?.warnings() ?: listOf(
            PeValidatorExt.Warning(true, imp.invalidReason ?: "Bukan file .exe yang valid")
        )
        val hardBlock = warnings.any { it.error }
        val primaryWarn = warnings.firstOrNull { it.error } ?: warnings.firstOrNull()

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        root.addView(titleBar("Run · ${exe.name}", onBack = { showHome() }))
        root.addView(divider())

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(0, 0, 0, dip(16))
        }
        val rowMargin = { top: Int ->
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dip(16), dip(top), dip(16), 0) }
        }

        // ARGUMENTS
        col.addView(header("ARGUMENTS"))
        val argsInput = inputBox(hintText = "--file \"test.txt\"")
        col.addView(argsInput, rowMargin(0))

        // WORKING DIRECTORY
        // BH-62: folder kerja dikunci di private app; tidak memakai Downloads/sdcard.
        val safeWorkDir = prefixMgr.privateWorkDir(exe)
        col.addView(header("WORKING DIRECTORY"))
        val workDirInput = inputBox(initial = safeWorkDir.absolutePath)
        workDirInput.isEnabled = false
        workDirInput.alpha = 0.65f
        val workRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        workRow.addView(workDirInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        workRow.addView(Space(this), LinearLayout.LayoutParams(dip(8), 1))
        workRow.addView(TextView(this).apply {
            text = "private · anti-trace"
            setTextColor(okColor); typeface = mono; textSize = 10f
            setPadding(dip(4), 0, 0, 0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        col.addView(workRow, rowMargin(0))

        // PREFIX segmented
        col.addView(header("PREFIX"))
        var useCustomPrefix = false
        val prefixRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val prefixCaption = TextView(this).apply {
            text = "${prefixMgr.prefixDir.absolutePath} · ${folderSizeMb(prefixMgr.prefixDir)}"
            setTextColor(mut); typeface = mono; textSize = 10f
            setPadding(dip(16), dip(4), dip(16), 0)
        }
        lateinit var defTab: TextView
        lateinit var cusTab: TextView
        fun stylePrefixTabs() {
            defTab.background = boxBg(if (!useCustomPrefix) surf else Color.TRANSPARENT, if (!useCustomPrefix) acc else brd)
            defTab.setTextColor(if (!useCustomPrefix) acc else mut)
            cusTab.background = boxBg(if (useCustomPrefix) surf else Color.TRANSPARENT, if (useCustomPrefix) acc else brd)
            cusTab.setTextColor(if (useCustomPrefix) acc else mut)
            prefixCaption.text = if (!useCustomPrefix) {
                "${prefixMgr.prefixDir.absolutePath} · ${folderSizeMb(prefixMgr.prefixDir)}"
            } else {
                "custom prefix disiapkan di rev berikutnya (pakai default)"
            }
        }
        defTab = TextView(this).apply {
            text = "default"; typeface = mono; textSize = 12f; gravity = Gravity.CENTER
            minimumHeight = dip(40)
            setOnClickListener { useCustomPrefix = false; stylePrefixTabs() }
        }
        cusTab = TextView(this).apply {
            text = "custom..."; typeface = mono; textSize = 12f; gravity = Gravity.CENTER
            minimumHeight = dip(40)
            setOnClickListener { useCustomPrefix = true; stylePrefixTabs() }
        }
        prefixRow.addView(defTab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        prefixRow.addView(Space(this), LinearLayout.LayoutParams(dip(8), 1))
        prefixRow.addView(cusTab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        stylePrefixTabs()
        col.addView(prefixRow, rowMargin(0))
        col.addView(prefixCaption)

        // DISPLAY
        col.addView(header("DISPLAY"))
        val dispBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = boxBg(surf, brd)
            setPadding(dip(12), dip(10), dip(12), dip(10))
            minimumHeight = dip(42)
        }
        dispBox.addView(TextView(this).apply {
            text = "Match screen"
            setTextColor(txt); typeface = mono; textSize = 12f
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        dispBox.addView(TextView(this).apply {
            text = "v"
            setTextColor(mut); typeface = mono; textSize = 11f
        })
        col.addView(dispBox, rowMargin(0))
        col.addView(TextView(this).apply {
            text = "GPU: Software · swiftshader · no GPU offload"
            setTextColor(mut); typeface = mono; textSize = 10f
            setPadding(dip(16), dip(4), dip(16), 0)
        })

        // ADVANCED (collapsible)
        col.addView(header("ADVANCED"))
        var advOpen = false
        val advDetail = TextView(this).apply {
            text = "WINEESYNC=0 · WINEFSYNC=0\nWINEDLLOVERRIDES=winemenubuilder.exe=d\nTMPDIR=<prefix>/drive_c/windows/temp"
            setTextColor(mut); typeface = mono; textSize = 11f
            setPadding(dip(12), dip(8), dip(12), dip(8))
            background = boxBg(surfDeep, brd)
            visibility = View.GONE
        }
        val advToggle = TextView(this).apply {
            text = "▸ WINEDEBUG=err+warn · RAM budget: auto"
            setTextColor(txt); typeface = mono; textSize = 11f
            background = boxBg(surf, brd)
            setPadding(dip(12), dip(10), dip(12), dip(10))
            setOnClickListener {
                advOpen = !advOpen
                advDetail.visibility = if (advOpen) View.VISIBLE else View.GONE
                text = (if (advOpen) "▾ " else "▸ ") + "WINEDEBUG=err+warn · RAM budget: auto"
            }
        }
        col.addView(advToggle, rowMargin(0))
        col.addView(advDetail, rowMargin(4))

        // PE CHECK banner (P2 wireframe)
        if (primaryWarn != null) {
            val isErr = primaryWarn.error
            val isOk = !isErr && primaryWarn.message.startsWith("OK")
            val bColor = when {
                isErr -> err
                isOk -> okColor
                else -> brd
            }
            val banner = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = boxBg(surf, bColor)
                setPadding(dip(12), dip(10), dip(12), dip(10))
            }
            banner.addView(TextView(this).apply {
                text = primaryWarn.message
                setTextColor(if (isErr) err else if (isOk) okColor else txt)
                typeface = mono; textSize = 11f
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dip(8) })
            banner.addView(TextView(this).apply {
                text = "Lihat detail"
                setTextColor(acc); typeface = mono; textSize = 11f
                setOnClickListener {
                    val allMsg = warnings.joinToString("\n") {
                        (if (it.error) "STOP · " else "INFO · ") + it.message
                    }
                    showErrorModal("Detail Validasi PE · ${exe.name}", allMsg)
                }
            })
            col.addView(banner, rowMargin(12))
        }

        root.addView(ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(col)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Fixed bottom bar
        root.addView(divider())
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(bg)
            setPadding(dip(16), dip(10), dip(16), dip(14))
        }
        bar.addView(outlineButton("Cancel", mut) { showHome() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.32f))
        bar.addView(Space(this), LinearLayout.LayoutParams(dip(10), 1))
        val startBtn = filledButton("Start") {
            if (!hardBlock) launch(exe, argsInput.text.toString())
        }
        if (hardBlock) {
            startBtn.isEnabled = false
            startBtn.alpha = 0.4f
        }
        bar.addView(startBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.68f))
        root.addView(bar)

        screen.addView(root)
        enterImmersive()
    }

    // ---------- PANEL 3: RUNNING / LOG ----------
    private fun closeActivePipes() {
        synchronized(activePipes) {
            for (p in activePipes) {
                try { p.close() } catch (_: Exception) {}
            }
            activePipes.clear()
        }
    }

    private fun stopActiveProcess(onStopped: ((Int) -> Unit)? = null) {
        timerJob?.cancel(); timerJob = null
        scope.launch(Dispatchers.IO) {
            val rc = if (ExeStartJni.available) {
                try { ExeStartJni.stopActive() } catch (_: Throwable) { -1 }
            } else 0
            closeActivePipes()
            outJob?.cancel(); outJob = null
            errJob?.cancel(); errJob = null
            runJob?.cancel(); runJob = null
            // BH-71: saat user menekan Stop, artefak volatile (trace/core/work/prefix)
            // langsung dibersihkan, tidak menunggu run berikutnya.
            try { prefixMgr.cleanVolatileRuntime() } catch (_: Throwable) {}
            withContext(Dispatchers.Main) {
                running = false
                onStopped?.invoke(rc)
            }
        }
    }

    private fun launch(exe: File, argLine: String) {
        currentScreen = "running"
        val prefix = prefixMgr.ensurePrefix()
        prefixMgr.cleanVolatileRuntime()
        val wineBin = prefixMgr.wineBinary()
        val box64Bin = prefixMgr.box64Binary()
        // BH-108 (dev): preferensi quota storage (OFF / 1..4 GiB) untuk uji lonjakan disk.
        val quotaPrefs = StorageQuotaPrefs(this)
        // BH-62: folder kerja selalu privat app; folder sumber/Downloads tidak
        // dipakai sebagai CWD karena exe/emulator dapat menulis trace/cache ke sana.
        val workDir: File = prefixMgr.privateWorkDir(exe)
        // BH-114: profil hardware otomatis (app menyesuaikan device).
        val hardware = HardwareProfile.collect(this)
        // BH-115: tuner kompatibilitas Linux/Wine-Box64; kontrak env native.
        val compatEnv = LinuxCompatTuner.environment(
            hardware.tier,
            prefix.absolutePath,
            workDir.absolutePath,
            File(workDir, "tmp").absolutePath
        )
        LinuxCompatTuner.writeCompatFile(filesDir, compatEnv)
        // BH-116: anti-loop lapis 1 (baris log berulang → hentikan proses).
        val loopGuard = LoopGuard()
        antiLoopTripped = false
        var diskBaselineBytes = 0L
        running = true
        screen.removeAllViews()

        var autoscroll = true
        val startMs = System.currentTimeMillis()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }

        lateinit var stopBtn: TextView
        stopBtn = outlineButton("Stop", err, textSizeSp = 12f) {
            if (!running) {
                showHome()
                return@outlineButton
            }
            stopBtn.isEnabled = false
            stopBtn.alpha = 0.5f
            stopBtn.text = "Stopping..."
            stopActiveProcess {
                stopBtn.text = "Stopped"
                showErrorToast("Proses dihentikan (SIGTERM/SIGKILL)")
            }
        }.apply {
            minimumHeight = dip(34)
            setPadding(dip(14), dip(4), dip(14), dip(4))
        }

        root.addView(titleBar("Running · ${exe.name}", rightView = stopBtn, onBack = {
            if (!running) showHome()
            else showErrorToast("Tekan Stop dulu sebelum kembali")
        }))
        root.addView(divider())

        // Status row (dot + PID + elapsed time)
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dip(16), dip(10), dip(16), dip(8))
        }
        val dot = TextView(this).apply {
            text = "● "
            setTextColor(okColor); typeface = mono; textSize = 11f
        }
        val statusInfo = TextView(this).apply {
            text = "menyiapkan..."
            setTextColor(mut); typeface = mono; textSize = 11f
        }
        statusRow.addView(dot)
        statusRow.addView(statusInfo)
        root.addView(statusRow)

        // Log container
        val logScroll = ScrollView(this).apply {
            background = boxBg(surfDeep, brd)
        }
        val logView = TextView(this).apply {
            setTextColor(Color.parseColor("#b9c2d0"))
            typeface = mono; textSize = 11f
            setPadding(dip(12), dip(12), dip(12), dip(12))
            setLineSpacing(dip(2).toFloat(), 1f)
        }
        logScroll.addView(logView)
        root.addView(logScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            setMargins(dip(16), 0, dip(16), dip(6))
        })

        val autoHint = TextView(this).apply {
            text = "autoscroll: on · tap log = pause"
            setTextColor(Color.parseColor("#5c6575"))
            typeface = mono; textSize = 10f
            setPadding(dip(16), 0, dip(16), dip(8))
        }
        logView.setOnClickListener {
            autoscroll = !autoscroll
            autoHint.text = "autoscroll: ${if (autoscroll) "on" else "paused"} · tap log = toggle"
        }
        root.addView(autoHint)

        // Bottom bar: Clear log · Copy log · Back to files
        val uiLog = ArrayDeque<String>()
        fun pushLog(line: String) {
            logCapture.emit(line)
            // BH-116: umpan anti-loop lapis 1 pada setiap baris log.
            val loopDecision = loopGuard.observe(line)
            if (loopDecision.tripped && !antiLoopTripped) {
                antiLoopTripped = true
                logCapture.emit(
                    "ANTI-LOOP: pola berulang \"${loopDecision.normalized.take(64)}\" " +
                        "×${loopDecision.repeats} — proses akan dihentikan"
                )
            }
            synchronized(uiLog) {
                uiLog.addLast(line)
                while (uiLog.size > 200) uiLog.removeFirst()
            }
            val snap = synchronized(uiLog) { uiLog.joinToString("\n") }
            runOnUiThread {
                logView.text = snap
                if (autoscroll) logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
            }
        }

        root.addView(divider())
        val bot = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(bg)
            setPadding(dip(16), dip(10), dip(16), dip(14))
        }
        bot.addView(outlineButton("Clear log", mut, 11f) {
            synchronized(uiLog) { uiLog.clear() }
            logView.text = ""
        }.apply { minimumHeight = dip(38) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        bot.addView(Space(this), LinearLayout.LayoutParams(dip(8), 1))
        bot.addView(outlineButton("Copy log", mut, 11f) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("exestart-log", logView.text))
            Toast.makeText(this, "Log disalin", Toast.LENGTH_SHORT).show()
        }.apply { minimumHeight = dip(38) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        bot.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f))
        bot.addView(TextView(this).apply {
            text = "Back to files"
            setTextColor(acc); typeface = mono; textSize = 11f
            setPadding(dip(8), dip(8), dip(4), dip(8))
            setOnClickListener {
                if (!running) showHome()
                else showErrorToast("Tekan Stop dulu untuk menghentikan proses")
            }
        })
        root.addView(bot)

        screen.addView(root)

        // Pre-flight check: jangan fork() bila tidak ada Wine maupun Box64 yang
        // valid secara ELF (BH-69: file ada tapi bukan ELF AArch64 tidak lolos).
        // Bila Box64 tersedia (mode APK no-wine), lanjut ke runJob agar
        // fallback BH-42 dapat mengeksekusi PE x86/x86_64 tanpa Wine.
        if (!prefixMgr.hasValidRuntime()) {
            running = false
            dot.setTextColor(err)
            statusInfo.text = "stopped · no valid runtime (exit 127)"
            stopBtn.isEnabled = true
            stopBtn.alpha = 1f
            stopBtn.text = "Kembali"
            stopBtn.setTextColor(acc)
            stopBtn.background = boxBg(Color.TRANSPARENT, acc)
            pushLog("[ExeStart] Tidak ada runtime ELF AArch64 valid (Wine maupun Box64) — eksekusi dibatalkan sebelum fork().")
            pushLog("  target exe : ${exe.name} (${exe.length() / 1024} KB)")
            pushLog("  wine path  : ${wineBin.absolutePath} (tidak valid)")
            pushLog("  box64      : ${box64Bin?.name ?: "tidak ada"}")
            pushLog("  native jni : ${if (ExeStartJni.available) "OK" else "TIDAK ADA"}")
            pushLog("  prefix     : ${prefix.absolutePath}")
            val wineAssetEntries = try { assets.list("wine")?.isNotEmpty() == true } catch (_: Exception) { false }
            val wineHint = if (wineAssetEntries) {
                "aset Wine parsial terkemas di APK, tetapi loader Wine belum tersedia lengkap."
            } else {
                "APK ini mode no-wine: loader Wine belum tersedia."
            }
            pushLog("  alasan     : $wineHint")
            showErrorToast("Wine gagal start · exit 127") {
                showErrorModal(
                    "Gagal menjalankan .exe",
                    "${exe.name} belum bisa dijalankan karena loader Wine (libwine64.so/wine) belum tersedia lengkap.\n\n$wineHint\nMode saat ini: no-wine · exit 127",
                    primaryLabel = "Tutup"
                )
            }
            return
        }

        if (!ExeStartJni.available) {
            running = false
            dot.setTextColor(err)
            statusInfo.text = "error · native bridge tidak ada"
            stopBtn.text = "Kembali"
            pushLog("[ExeStart] libexestart_jni.so tidak tersedia — tidak bisa menjalankan proses.")
            showErrorToast("Native bridge tidak tersedia")
            return
        }

        // BH-62: batalkan fork bila partisi private app kurang dari 1 GiB kosong.
        // Aset Wine/Box64 saja sudah besar; mencegah HP penuh saat uji coba.
        val freeBytes = availableAppBytes()
        pushLog("free app storage: ${if (freeBytes >= 0L) "${freeBytes / 1_048_576} MB" else "tidak terbaca"} (minimum aman 1024 MB)")
        if (freeBytes >= 0L && freeBytes < 1_073_741_824L) {
            running = false
            dot.setTextColor(err)
            statusInfo.text = "stopped · storage guard"
            stopBtn.isEnabled = true
            stopBtn.alpha = 1f
            stopBtn.text = "Kembali"
            pushLog("STORAGE GUARD: hanya ${freeBytes / 1_048_576} MB kosong — proses dibatalkan sebelum fork().")
            showErrorToast("Ruang kosong kurang dari 1 GB") {
                showErrorModal(
                    "Storage guard · run dibatalkan",
                    "ExeStart butuh setidaknya 1 GB ruang kosong di partisi aplikasi agar aset Wine/Box64 dan artefak sementara tidak memenuhi penyimpanan.\n\nKosongkan sebagian ruang, lalu coba lagi. Folder kerja yang tidak berada di Downloads juga sudah dipakai otomatis.",
                    primaryLabel = "Tutup"
                )
            }
            return
        }

        // BH-108 (dev): quota absolut 1..4 GiB (filesDir + cacheDir).
        // OFF = guard batas dimatikan (perilaku lama); aktif = batas total storage app.
        if (quotaPrefs.enabled) {
            val quotaBytes = quotaPrefs.quotaBytes
            val usageNow = appTotalBytes()
            pushLog("storage quota   : ${quotaPrefs.quotaGb} GiB · terpakai ${usageNow / 1_048_576} MB")
            if (StorageQuotaPolicy.tripped(usageNow, quotaPrefs.quotaGb)) {
                running = false
                dot.setTextColor(err)
                statusInfo.text = "stopped · quota guard"
                stopBtn.isEnabled = true
                stopBtn.alpha = 1f
                stopBtn.text = "Kembali"
                pushLog("STORAGE QUOTA: total ${usageNow / 1_048_576} MB >= batas ${quotaBytes / 1_048_576} MB — fork dibatalkan sebelum Start.")
                showErrorToast("Storage quota (DEV) terlampaui") {
                    showErrorModal(
                        "Storage quota · run dibatalkan",
                        "Batas dev ${quotaPrefs.quotaGb} GiB sudah terlampaui (terpakai ${usageNow / 1_048_576} MB). " +
                            "Naikkan batas di Settings → DEVELOPER, matikan guard (OFF), atau bersihkan data app lalu coba lagi.",
                        primaryLabel = "Tutup"
                    )
                }
                return
            }
        }

        // BH-117: pindai runtime/bahasa pembawa exe (info non-fatal sebelum fork).
        val headBuf = ByteArray(65536)
        val readN = runCatching { exe.inputStream().use { it.read(headBuf) } }.getOrDefault(-1)
        val exeHead = if (readN > 0) headBuf.copyOf(readN) else ByteArray(0)
        val runtimeHits = RuntimeClassifier.scan(exeHead)
        runtimeHits.forEach { h ->
            pushLog("runtime hint : ${h.family.label} [${h.evidence}]" +
                if (h.family.supported) "" else " · belum didukung native")
        }
        val unsupportedRuntimes = runtimeHits.filter { !it.family.supported }
        if (unsupportedRuntimes.isNotEmpty()) {
            pushLog("compat note   : ${unsupportedRuntimes.size} runtime pihak ketiga belum native — hasil di perangkat bisa berbeda")
            RuntimeClassifier.unsupportedAdvice(runtimeHits).forEach { pushLog("  advice       : $it") }
        }
        pushLog("hardware      : ${hardware.summaryLine()}")
        pushLog("linux compat  : tier=${compatEnv["EXESTART_TIER"]} · dynarec=${compatEnv["BOX64_DYNAREC"]} · box64_log=${compatEnv["BOX64_LOG"]} · wine=${compatEnv["WINEDEBUG"]} · arena_max=${compatEnv["MALLOC_ARENA_MAX"]}")

        // Timer elapsed + PID live + penjaga pertumbuhan disk (BH-59)
        timerJob = scope.launch {
            while (running) {
                val sec = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
                val mm = sec / 60L; val ss = sec % 60L
                val pid = try { ExeStartJni.activePid() } catch (_: Throwable) { 0 }
                val pidTxt = if (pid > 0) "PID $pid" else "starting"
                statusInfo.text = "$pidTxt · %02d:%02d".format(mm, ss)
                if (diskBaselineBytes > 0L) {
                    val nowBytes = volatileStorageBytes()
                    val growth = nowBytes - diskBaselineBytes
                    if (growth > 262_144_000L) {
                        pushLog("DISK GUARD: tumbuh ${growth / 1_048_576} MB (>250 MB saat run) — proses dihentikan")
                        listOf(
                            "work" to workDir,
                            "prefix" to prefix,
                            "cache" to cacheDir,
                            "files" to filesDir,
                        ).forEach { (label, dir) ->
                            val bytes = runCatching { ExeStartJni.directorySizeBytes(dir.absolutePath, 12) }.getOrDefault(0L)
                            pushLog("  $label: ${bytes / 1_048_576} MB")
                        }
                        stopActiveProcess()
                        break
                    }
                }
                // BH-108 (dev): quota absolut (total filesDir+cacheDir) terpisah dari
                // guard pertumbuhan +250 MB; aktif hanya bila panel DEVELOPER memilih 1..4 GiB.
                if (quotaPrefs.enabled) {
                    val usageNow = appTotalBytes()
                    if (StorageQuotaPolicy.tripped(usageNow, quotaPrefs.quotaGb)) {
                        pushLog("STORAGE QUOTA: total ${usageNow / 1_048_576} MB >= batas ${quotaPrefs.quotaBytes / 1_048_576} MB — proses dihentikan")
                        listOf(
                            "files" to filesDir,
                            "cache" to cacheDir,
                            "work" to File(filesDir, "work"),
                            "prefix" to prefix,
                        ).forEach { (label, dir) ->
                            val bytes = runCatching { ExeStartJni.directorySizeBytes(dir.absolutePath, 12) }.getOrDefault(0L)
                            pushLog("  $label: ${bytes / 1_048_576} MB")
                        }
                        stopActiveProcess()
                        break
                    }
                }
                // BH-116: latch anti-loop trip dari pushLog → hentikan fork.
                if (antiLoopTripped) {
                    pushLog("ANTI-LOOP: guard lapis-1 trip — proses dihentikan")
                    stopActiveProcess()
                    break
                }
                delay(1000L)
            }
        }

        pushLog("[ExeStart] menjalankan ${exe.name} via ${wineBin.name}...")
        runJob = scope.launch(Dispatchers.IO) run@{
            val args = splitArgs(argLine)
            // BH-32: ekstrak aset Wine ke filesDir sebelum fork; assets tidak bisa
            // dijadikan WINEDLLPATH langsung oleh loader bionic.
            val runtimeDir = try {
                prefixMgr.ensureRuntime().absolutePath
            } catch (t: Throwable) {
                "(ekstraksi aset Wine gagal: ${t.javaClass.simpleName})"
            }
            pushLog("wine runtime: $runtimeDir")
            prefixMgr.stageReport.forEach { pushLog(it) }
            // BH-33: setelah staging, binary executable dipilih ulang dari filesDir.
            val activeWineBin = prefixMgr.wineBinary()
            pushLog("wine binary : ${activeWineBin.absolutePath} (exists=${activeWineBin.exists()}, exec=${activeWineBin.canExecute()})")
            // BH-53: direktori nativeLibraryDir adalah jalur exec paling aman dari
            // noexec; rekan wineserver/box64 di situ dicetak agar mudah dibanding.
            val nativeDir = java.io.File(applicationInfo.nativeLibraryDir)
            listOf("libwine64.so", "libwine.so", "libwineserver.so", "libbox64.so").forEach { name ->
                val f = java.io.File(nativeDir, name)
                if (f.exists()) pushLog("  native/$name : exists=true exec=${f.canExecute()} (${f.length() / 1024} KB)")
            }
            // BH-100: cek ulang ruang kosong SETELAH ekstraksi aset (ensureRuntime
            // menyalin ratusan MB aset Wine). Bila partisi tersisa <512 MB, batalkan
            // fork dan bersihkan volatile — mencegah emulator mengisi disk sampai
            // penuh di tengah eksekusi (gejala storage meledak <2 menit).
            val freeAfterStage = availableAppBytes()
            if (freeAfterStage in 0L until 536_870_912L) {
                pushLog("STORAGE GUARD: sisa ${freeAfterStage / 1_048_576} MB setelah staging (<512 MB) — fork dibatalkan")
                prefixMgr.pruneTransientArtifacts()
                withContext(Dispatchers.Main) {
                    running = false
                    statusInfo.text = "stopped · storage guard"
                    stopBtn.isEnabled = true
                    stopBtn.alpha = 1f
                    stopBtn.text = "Kembali"
                }
                return@run
            }
            // BH-108 (dev): quota absolut setelah ekstraksi aset besar (staging Wine/Box64).
            if (quotaPrefs.enabled) {
                val usageAfterStage = appTotalBytes()
                if (StorageQuotaPolicy.tripped(usageAfterStage, quotaPrefs.quotaGb)) {
                    pushLog("STORAGE QUOTA: total ${usageAfterStage / 1_048_576} MB >= batas ${quotaPrefs.quotaBytes / 1_048_576} MB setelah staging — fork dibatalkan")
                    prefixMgr.pruneTransientArtifacts()
                    withContext(Dispatchers.Main) {
                        running = false
                        statusInfo.text = "stopped · quota guard"
                        stopBtn.isEnabled = true
                        stopBtn.alpha = 1f
                        stopBtn.text = "Kembali"
                    }
                    return@run
                }
            }
            // BH-59/BH-105: ukuran dasar pohon volatile diambil SETELAH ekstraksi
            // aset (bukan sebelum), sehingga hanya pertumbuhan saat exe berjalan
            // yang diawasi guard; pohon wine statis tidak ikut dihitung tiap detik.
            diskBaselineBytes = volatileStorageBytes()
            pushLog("volatile baseline: ${diskBaselineBytes / 1_048_576} MB (work+prefix+cache+core/log, guard stop > +250 MB)")
            listOf(
                "wine" to File(runtimeDir),
                "prefix" to prefix,
                "work" to File(filesDir, "work"),
                "cache" to cacheDir,
            ).forEach { (label, dir) ->
                val bytes = runCatching { ExeStartJni.directorySizeBytes(dir.absolutePath, 12) }.getOrDefault(0L)
                pushLog("  baseline $label: ${bytes / 1_048_576} MB")
            }
            val ntdllCandidates = listOf(
                File(runtimeDir, "ntdll.so"),
                File(runtimeDir, "bin/ntdll.so"),
                File(runtimeDir, "loader/ntdll.so"),
                File(runtimeDir, "dlls/ntdll/ntdll.so"),
                File(runtimeDir, "lib/wine/aarch64-unix/ntdll.so")
            )
            val ntdllFound = ntdllCandidates.firstOrNull { it.exists() }
            pushLog("ntdll.so    : ${ntdllFound?.absolutePath ?: "TIDAK ADA di layout staging"}")
            // BH-53: diagnostik ELF juga untuk ntdll.so — binary loader valid saja
            // tidak menjamin dependency (.so Unix) tersedia saat dlopen.
            if (ExeStartJni.available && ntdllFound != null) {
                try {
                    ExeStartJni.wineDiagnose(ntdllFound.absolutePath).lines().forEach { pushLog(it) }
                } catch (_: Throwable) {}
            }
            // BH-40: identitas PE + diagnostik ELF binary sebelum fork — memisahkan
            // gagal execve (errno) dari binary yang salah format/kurang dependency.
            val imp = pickers.firstOrNull { it.file == exe }
            val machine = imp?.ext?.machine ?: 0
            pushLog("pe machine  : 0x${machine.toString(16).uppercase()} · ${imp?.ext?.archName ?: "unknown"}")
            if (ExeStartJni.available) {
                val diag = try {
                    ExeStartJni.wineDiagnose(activeWineBin.absolutePath)
                } catch (t: Throwable) {
                    "(diagnose gagal: ${t.javaClass.simpleName})"
                }
                diag.lines().forEach { pushLog(it) }
            }
            val pOut = android.os.ParcelFileDescriptor.createPipe()
            val pErr = android.os.ParcelFileDescriptor.createPipe()
            synchronized(activePipes) {
                activePipes.add(pOut[0]); activePipes.add(pOut[1])
                activePipes.add(pErr[0]); activePipes.add(pErr[1])
            }
            val readOut = android.os.ParcelFileDescriptor.AutoCloseInputStream(pOut[0])
            val readErr = android.os.ParcelFileDescriptor.AutoCloseInputStream(pErr[0])
            outJob = scope.launch(Dispatchers.IO) {
                try {
                    java.io.BufferedReader(java.io.InputStreamReader(readOut)).useLines { seq ->
                        seq.forEach { pushLog(it) }
                    }
                } catch (_: Exception) {}
            }
            errJob = scope.launch(Dispatchers.IO) {
                try {
                    java.io.BufferedReader(java.io.InputStreamReader(readErr)).useLines { seq ->
                        seq.forEach { pushLog(it) }
                    }
                } catch (_: Exception) {}
            }
            var rc = try {
                ExeStartJni.execWine(
                    activeWineBin.absolutePath, exe.absolutePath, args,
                    prefix.absolutePath, workDir.absolutePath, pOut[1].fd, pErr[1].fd
                )
            } finally {
                closeActivePipes()
                outJob?.cancel(); outJob = null
                errJob?.cancel(); errJob = null
                timerJob?.cancel(); timerJob = null
            }
            // BH-42: PE x86/x86_64 tidak bisa dieksekusi Wine arm64ec; bila Wine
            // gagal, fallback langsung ke Box64 (emulasi x86 di AArch64).
            val boxBin = prefixMgr.box64Binary()
            var boxHandled = false
            if (
                ExeStartJni.available &&
                RunResultPolicy.shouldFallbackToBox64(rc, machine, boxBin != null)
            ) {
                pushLog("wine exit $rc — fallback Box64 (${boxBin.name}) untuk PE ${imp?.ext?.archName ?: "x86"}")
                pushLog("  box64 path: ${boxBin.absolutePath} (exists=${boxBin.exists()}, exec=${boxBin.canExecute()})")
                if (ExeStartJni.available) {
                    try { ExeStartJni.wineDiagnose(boxBin.absolutePath).lines().forEach { pushLog(it) } } catch (_: Throwable) {}
                }
                val bOut = android.os.ParcelFileDescriptor.createPipe()
                val bErr = android.os.ParcelFileDescriptor.createPipe()
                synchronized(activePipes) {
                    activePipes.add(bOut[0]); activePipes.add(bOut[1])
                    activePipes.add(bErr[0]); activePipes.add(bErr[1])
                }
                val bReadOut = android.os.ParcelFileDescriptor.AutoCloseInputStream(bOut[0])
                val bReadErr = android.os.ParcelFileDescriptor.AutoCloseInputStream(bErr[0])
                val bOutJob = scope.launch(Dispatchers.IO) {
                    try {
                        java.io.BufferedReader(java.io.InputStreamReader(bReadOut)).useLines { seq ->
                            seq.forEach { pushLog(it) }
                        }
                    } catch (_: Exception) {}
                }
                val bErrJob = scope.launch(Dispatchers.IO) {
                    try {
                        java.io.BufferedReader(java.io.InputStreamReader(bReadErr)).useLines { seq ->
                            seq.forEach { pushLog(it) }
                        }
                    } catch (_: Exception) {}
                }
                val boxRc = try {
                    ExeStartJni.execBox64(
                        boxBin.absolutePath, exe.absolutePath, args,
                        workDir.absolutePath, bOut[1].fd, bErr[1].fd
                    )
                } finally {
                    closeActivePipes()
                    bOutJob.cancel(); bErrJob.cancel()
                }
                pushLog("[ExeStart] box64 exit $boxRc")
                boxHandled = true
                rc = boxRc
            }
            withContext(Dispatchers.Main) {
                running = false
                dot.setTextColor(if (rc == 0) okColor else err)
                statusInfo.text = "selesai · exit $rc"
                stopBtn.isEnabled = true
                stopBtn.alpha = 1f
                stopBtn.text = "Kembali"
                stopBtn.setTextColor(acc)
                stopBtn.background = boxBg(Color.TRANSPARENT, acc)
                if (rc != 0) {
                    if (rc == 127 && !boxHandled) showErrorToast("Wine gagal start · exit 127")
                    else showErrorToast(if (boxHandled) "Box64 keluar dengan exit $rc" else "Proses keluar dengan exit $rc")
                }
                pushLog("[ExeStart] selesai (exit $rc)")
                withContext(Dispatchers.IO) {
                    prefixMgr.cleanVolatileRuntime()
                    pushLog("cleanup volatile: work/temp/cache/trace/core dibersihkan")
                }
            }
        }
    }

    // ---------- PANEL 4/5: TOAST ERROR + MODAL ERROR (FATAL) ----------
    private fun showErrorToast(msg: String, actionLabel: String = "Coba lagi", onAction: (() -> Unit)? = null) {
        val t = Toast(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = boxBg(surf, err)
            setPadding(dip(12), dip(10), dip(12), dip(10))
        }
        row.addView(TextView(this).apply {
            text = "!"
            setTextColor(err); typeface = mono; textSize = 11f
            setTypeface(mono, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(dip1, err)
            }
        }, LinearLayout.LayoutParams(dip(18), dip(18)).apply { marginEnd = dip(10) })
        row.addView(TextView(this).apply {
            text = msg
            setTextColor(txt); typeface = mono; textSize = 11f
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (onAction != null) {
            row.addView(TextView(this).apply {
                text = actionLabel
                setTextColor(acc); typeface = mono; textSize = 11f
                setPadding(dip(12), 0, 0, 0)
                setOnClickListener { t.cancel(); onAction() }
            })
        }
        @Suppress("DEPRECATION")
        t.view = row
        t.duration = Toast.LENGTH_LONG
        t.setGravity(Gravity.BOTTOM or Gravity.FILL_HORIZONTAL, 0, dip(56))
        t.show()
    }

    private fun showErrorModal(title: String, body: String, primaryLabel: String = "Tutup", onPrimary: (() -> Unit)? = null) {
        val dlg = android.app.Dialog(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = boxBg(surf, brd)
            setPadding(dip(18), dip(18), dip(18), dip(16))
        }
        card.addView(TextView(this).apply {
            text = title
            setTextColor(txt); typeface = mono; textSize = 14f
            setTypeface(mono, Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = body
            setTextColor(mut); typeface = mono; textSize = 11f
            setPadding(0, dip(10), 0, dip(16))
            setLineSpacing(dip(2).toFloat(), 1f)
        })
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(outlineButton("Tutup", mut, 12f) { dlg.dismiss() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (onPrimary != null) {
            btnRow.addView(Space(this), LinearLayout.LayoutParams(dip(8), 1))
            btnRow.addView(outlineButton(primaryLabel, acc, 12f) { dlg.dismiss(); onPrimary() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        card.addView(btnRow)
        dlg.setContentView(card)
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        dlg.show()
    }

    // ---------- PANEL 6: SETTINGS + CONTROLLER (UI existing dipertahankan) ----------
    private fun showSettings() {
        currentScreen = "settings"
        screen.removeAllViews()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        col.addView(titleBar("Settings", onBack = { showHome() }))
        col.addView(divider())

        col.addView(header("RUNTIME"))
        val jni = com.onisonge.exestart.controller.GameControllerBridge.available
        val wineBin = prefixMgr.wineBinary()
        val box64Bin = prefixMgr.box64Binary()
        col.addView(kv("native bridge", if (jni) "libexestart_jni (Rust) OK" else "TIDAK ADA"))
        col.addView(kv("wine runtime", if (wineBin.exists()) "OK · ${wineBin.name}" else "belum ada (no-wine)"))
        col.addView(kv("box64 runtime", if (box64Bin != null) "OK · ${box64Bin.name}" else "belum ada"))
        col.addView(kv("prefix", prefixMgr.prefixDir.absolutePath))

        col.addView(com.onisonge.exestart.ui.ControllerSettingsScreen.build(
            this,
            onOpenTest = { showControllerTest() },
            onImportRequest = { pickLayoutJson() },
            onOpenCheatMode = { showCheatMode() }
        ))

        // BH-108 (dev): section batas storage (OFF / 1..4 GiB) di dalam ScrollView
        // Settings sehingga seluruh panel dev bisa digulir; tambahan fitur dev
        // berikutnya ditumpuk di builder StorageQuotaScreen.
        col.addView(com.onisonge.exestart.ui.StorageQuotaScreen.build(this))

        // BH-114..117: kartu profil hardware, compat Linux, anti-loop, dan runtime hints.
        col.addView(com.onisonge.exestart.ui.DevOverviewScreen.build(this))

        col.addView(header("ABOUT"))
        col.addView(TextView(this).apply {
            // BH-76: versi dibaca dari BuildConfig (build.gradle.kts), bukan string
            // hardcoded yang bisa basi setiap naik versionCode/versionName.
            text = "ExeStart ${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE}) · minSdk 26 (Android 8)\n" +
                "Box64 v0.3.8 (pin 81c56d7) · Wine experimental\n" +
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
        col.addView(titleBar("Controller Test", onBack = { showSettings() }))
        col.addView(divider())
        col.addView(com.onisonge.exestart.ui.ControllerTestScreen.build(this))
        screen.addView(col)
    }

    private fun showCheatMode() {
        currentScreen = "cheat"
        screen.removeAllViews()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        col.addView(titleBar("Cheat Mode", onBack = { showSettings() }))
        col.addView(divider())
        col.addView(com.onisonge.exestart.ui.CheatModeScreen.build(this))
        screen.addView(col)
    }

    override fun onBackPressed() {
        when (currentScreen) {
            "running" -> if (!running) showHome() else showErrorToast("Tekan Stop dulu untuk menghentikan proses")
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

    override fun onDestroy() {
        timerJob?.cancel()
        if (running && ExeStartJni.available) {
            try { ExeStartJni.stopActive() } catch (_: Throwable) {}
        }
        closeActivePipes()
        scope.cancel()
        super.onDestroy()
    }
}
