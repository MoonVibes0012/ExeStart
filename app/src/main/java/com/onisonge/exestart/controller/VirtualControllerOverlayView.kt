package com.onisonge.exestart.controller

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * Overlay view jendela kontrol (bukan knob): menggambar semua kontrol virtual
 * + mode edit (long-press → drag posisi, pinch → ubah ukuran, SAVE/RESET/CANCEL).
 *
 * Koordinat kontrol disimpan sebagai fraksi LAYAR (screen fractions) — tahan
 * perangkat apa pun. View ini menerima koordinat lokal; service memberi origin
 * jendela (bbox) untuk konversi.
 */
class VirtualControllerOverlayView(
    context: Context,
    private val prefs: ControllerPrefs,
    private val defaults: Map<String, ControllerLayout>,
    private val onExit: () -> Unit,
    private val onSave: () -> Unit
) : View(context) {

    var renderer = ControllerRenderer(resources.displayMetrics.density)
        private set

    /** Posisi jendela (bbox) dalam piksel layar — diset service sebelum attach. */
    var originX = 0f
    var originY = 0f
    var screenW = resources.displayMetrics.widthPixels.toFloat()
    var screenH = resources.displayMetrics.heightPixels.toFloat()

    private var layout: ControllerLayout = ControllerLayout(1, "", emptyList())
    private var resolved: List<ResolvedControl> = emptyList()
    private var router: TouchRouter

    /** true saat mode edit aktif. */
    var editMode = false
        private set
    private var selectedId: String? = null
    private var dragId: String? = null

    private val ripples = ArrayList<Ripple>()
    private var lastDownMs = 0L

    private class Ripple(var cx: Float, var cy: Float, var start: Long, var baseR: Float)

    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4ba3a3")
        style = Paint.Style.FILL
    }
    private val chromeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#e6e9ef")
        typeface = android.graphics.Typeface.MONOSPACE
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val chromeBtn = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141820")
        style = Paint.Style.FILL
    }
    private val chromeBorderOk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4ba36c")
        style = Paint.Style.STROKE
        strokeWidth = renderer.d(1.5f)
    }
    private val chromeBorderErr = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#d95757")
        style = Paint.Style.STROKE
        strokeWidth = renderer.d(1.5f)
    }
    private val chromeBorderMut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8a93a4")
        style = Paint.Style.STROKE
        strokeWidth = renderer.d(1f)
    }

    private var saveBtn = RectF(); private var resetBtn = RectF(); private var cancelBtn = RectF()
    private var longPressFired = false

    private val scaleDetector: ScaleGestureDetector

    init {
        router = TouchRouter(emptyList(), sink = { t, c, v ->
            GameControllerBridge.gamepadEvent(t, c, v)
            if (prefs.haptics && t != VirtualControllerMapping.TYPE_AXIS) haptic()
        }, actionSink = { action, _ ->
            if (action == "exit") onExit()
        })
        scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val id = selectedId ?: return true
                val spec = layout.control(id) ?: return true
                val nf = (spec.sizeFactor * detector.scaleFactor).coerceIn(0.6f, 1.8f)
                replaceSpec(spec.copy(sizeFactor = nf))
                return true
            }
        })
        reloadPrefs()
    }

    /** Baca ulang prefs (preset/opacity/scale) + re-resolve. */
    fun reloadPrefs() {
        layout = prefs.layoutFor(prefs.preset, defaults)
        resolve()
    }

    fun applyPrefs() = reloadPrefs()

    fun refreshSize() {
        screenW = resources.displayMetrics.widthPixels.toFloat()
        screenH = resources.displayMetrics.heightPixels.toFloat()
        reloadPrefs()
    }

    /** Kontrol ter-resolve (koordinat layar) — dipakai service hitung bbox jendela. */
    fun layoutControls(): List<ResolvedControl> = resolved

    fun enterEditMode() {
        editMode = true
        selectedId = null
        router.onCancel()
        resolve()
    }

    private fun resolve() {
        resolved = layout.resolve(screenW, screenH, prefs.scale / 100f)
        router.updateControls(resolved)
        invalidate()
    }

    fun haptic() {
        if (!prefs.haptics) return
        try {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") v.vibrate(15)
            }
        } catch (_: Exception) {}
    }

    // ---------- drawing ----------

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val op = prefs.opacity / 100f
        // BH-95: panggil pressedIds() sekali per frame (bukan dua kali); daftar
        // dibangun ulang dari pointer aktif tiap pemanggilan.
        val pressedIds = router.pressedIds()
        val locals = resolved.map { it.copy(cx = it.cx - originX, cy = it.cy - originY) }
        renderer.drawGroupHousings(canvas, locals, op)
        for (local in locals) {
            renderer.drawControl(canvas, local, local.spec.id in pressedIds, op,
                selected = editMode && local.spec.id == selectedId)
            if (local.shape == "stick" || local.spec.type == "stick") {
                val st = router.stickState(local.spec.id)
                renderer.drawStickThumb(canvas, local, st?.thumbX ?: 0f, st?.thumbY ?: 0f, op)
            }
        }
        // ripple
        val now = System.currentTimeMillis()
        val it = ripples.iterator()
        while (it.hasNext()) {
            val r = it.next()
            val t = (now - r.start) / 150f
            if (t >= 1f) { it.remove(); continue }
            ripplePaint.alpha = (77 * (1 - t) * op).toInt().coerceIn(0, 77)
            canvas.drawCircle(r.cx - originX, r.cy - originY, r.baseR * (1f + 0.5f * t), ripplePaint)
        }
        if (ripples.isNotEmpty() || pressedIds.isNotEmpty()) postInvalidateOnAnimation()
        if (editMode) drawEditChrome(canvas)
    }

    private fun drawEditChrome(canvas: Canvas) {
        val d = renderer.d(8f)
        val btnH = renderer.d(34f)
        val top = renderer.d(6f)
        val saveW = renderer.d(72f)
        val resetW = renderer.d(84f)
        val cancelW = renderer.d(92f)
        val totalW = saveW + resetW + cancelW + d * 2
        val viewW = if (width > 0) width.toFloat() else (screenW - originX).coerceAtLeast(totalW)
        var x = ((viewW - totalW) / 2f).coerceAtLeast(d)
        chromeText.textSize = renderer.d(11f)
        canvas.drawText("EDIT — drag=geser · pinch=ukuran", viewW / 2f, top + btnH + renderer.d(16f), chromeText)
        saveBtn.set(x, top, x + saveW, top + btnH); x += saveW + d
        resetBtn.set(x, top, x + resetW, top + btnH); x += resetW + d
        cancelBtn.set(x, top, x + cancelW, top + btnH)
        fun drawBtn(r: RectF, label: String, border: Paint) {
            canvas.drawRoundRect(r, renderer.d(4f), renderer.d(4f), chromeBtn)
            canvas.drawRoundRect(r, renderer.d(4f), renderer.d(4f), border)
            chromeText.textSize = renderer.d(13f)
            canvas.drawText(label, r.centerX(), r.centerY() + chromeText.textSize / 3, chromeText)
        }
        drawBtn(saveBtn, "SAVE", chromeBorderOk)
        drawBtn(resetBtn, "RESET", chromeBorderErr)
        drawBtn(cancelBtn, "CANCEL", chromeBorderMut)
    }

    // ---------- touch ----------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                val pid = event.getPointerId(i)
                val x = event.getX(i) + originX
                val y = event.getY(i) + originY
                if (editMode) {
                    handleEditDown(x, y)
                    return true
                }
                val rc = resolved.lastOrNull { it.contains(x, y) }
                if (rc != null) {
                    if (rc.isEditable && rc.spec.type != "action") {
                        scheduleLongPress(rc)
                    }
                    ripples.add(Ripple(rc.cx, rc.cy, System.currentTimeMillis(), rc.w / 2))
                }
                val handled = router.onDown(pid, x, y)
                lastDownMs = System.currentTimeMillis()
                return handled || rc != null
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val x = event.getX(i) + originX
                    val y = event.getY(i) + originY
                    if (editMode) {
                        dragOrResize(x, y)
                        continue
                    }
                    if (dragId == null) router.onMove(pid, x, y)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = event.actionIndex
                val pid = event.getPointerId(i)
                val x = event.getX(i) + originX
                val y = event.getY(i) + originY
                cancelLongPressTimer()
                if (editMode) {
                    handleEditUp(x, y)
                    return true
                }
                dragId = null
                router.onUp(pid, x, y)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelLongPressTimer()
                dragId = null
                router.onCancel()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleEditDown(x: Float, y: Float) {
        when {
            saveBtn.contains(x - originX, y - originY) -> saveEdit()
            resetBtn.contains(x - originX, y - originY) -> { resetToDefault() }
            cancelBtn.contains(x - originX, y - originY) -> exitEdit()
            else -> {
                val rc = resolved.lastOrNull { it.contains(x, y) && it.isEditable }
                if (rc != null) selectedId = rc.spec.id
                dragId = selectedId
                resolve()
            }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private fun handleEditUp(_x: Float, _y: Float) {
        dragId = null
        resolve()
    }

    private fun dragOrResize(x: Float, y: Float) {
        val id = dragId ?: return
        if (scaleDetector.isInProgress) return
        val spec = layout.control(id) ?: return
        val nx = (x / screenW).coerceIn(0.02f, 0.98f)
        val ny = (y / screenH).coerceIn(0.02f, 0.98f)
        replaceSpec(spec.copy(x = nx, y = ny))
    }

    private fun replaceSpec(newSpec: ControlSpec) {
        layout = layout.copy(controls = layout.controls.map { if (it.id == newSpec.id) newSpec else it })
        resolve()
    }

    private fun saveEdit() {
        selectedId = null
        dragId = null
        editMode = false
        prefs.saveOverride(prefs.preset, layout)
        resolve()
        onSave()
        haptic()
    }

    fun resetToDefault() {
        prefs.resetOverride(prefs.preset)
        layout = prefs.layoutFor(prefs.preset, defaults)
        selectedId = null
        dragId = null
        editMode = false
        resolve()
        onSave()
    }

    fun exitEdit() {
        editMode = false
        selectedId = null
        dragId = null
        reloadPrefs() // buang perubahan belum disave
    }

    private var longPressPending = false

    private fun scheduleLongPress(rc: ResolvedControl) {
        longPressPending = true
        postDelayed({
            if (longPressPending && dragId == null && !editMode) {
                val still = router.pressedIds().contains(rc.spec.id)
                if (still) {
                    editMode = true
                    selectedId = rc.spec.id
                    router.onCancel()
                    resolve()
                }
            }
            longPressPending = false
        }, LONG_PRESS_MS)
    }

    private fun cancelLongPressTimer() { longPressPending = false }

    companion object {
        const val LONG_PRESS_MS = 450L
    }
}
