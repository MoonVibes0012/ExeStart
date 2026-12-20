package com.onisonge.exestart.controller

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout

/**
 * Jendela knob kecil (selalu tampil): CTRL=collapse/expand, KB=keyboard sistem,
 * EDIT=mode editor, EXIT=matikan overlay. Bisa didrag — posisi disimpan (prefs).
 *
 * Keyboard: memfokuskan EditText transparan + InputMethodManager.showSoftInput —
 * tiap keycode diteruskan ke native sebagai event TYPE_KEY (kontrak rev C).
 */
class VirtualControllerKnobView(
    context: Context,
    private val prefs: ControllerPrefs,
    private val onToggleCollapse: () -> Unit,
    private val onExit: () -> Unit,
    private val onEditRequest: () -> Unit,
    private val onKeyboardToggle: () -> Unit
) : FrameLayout(context) {

    private val d = resources.displayMetrics.density
    private var screenW = resources.displayMetrics.widthPixels.toFloat()
    private var screenH = resources.displayMetrics.heightPixels.toFloat()

    fun refreshScreenSize() {
        screenW = resources.displayMetrics.widthPixels.toFloat()
        screenH = resources.displayMetrics.heightPixels.toFloat()
    }

    private val rectCtrl = RectF(); private val rectKb = RectF()
    private val rectEdit = RectF(); private val rectExit = RectF()
    private var downRawX = 0f; private var downRawY = 0f
    private var lastRawX = 0f; private var lastRawY = 0f
    private var knobMoved = false
    private var downAt = 0L

    val input = EditText(context).apply {
        setTextColor(Color.parseColor("#e6e9ef"))
        setBackgroundColor(Color.parseColor("#141820"))
        typeface = android.graphics.Typeface.MONOSPACE
        textSize = 12f
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt())
        setOnKeyListener { _, keyCode, event ->
            if (event.repeatCount == 0) {
                val v = if (event.action == KeyEvent.ACTION_DOWN) 1 else 0
                GameControllerBridge.gamepadEvent(VirtualControllerMapping.TYPE_KEY, keyCode, v)
            }
            false // EditText tetap normal — user bisa mengetik teks nyata
        }
    }

    private val rowH = ControllerLayout.KNOB * d

    init {
        addView(input, LayoutParams((150 * d).toInt(), LayoutParams.WRAP_CONTENT).apply {
            topMargin = rowH.toInt() + (4 * d).toInt()
            marginStart = (4 * d).toInt()
        })
        input.visibility = GONE
        setWillNotDraw(false)
    }

    /** Tampilkan/sembunyikan EditText + minta keyboard sistem. */
    fun toggleKeyboard() {
        if (input.visibility == VISIBLE) {
            input.visibility = GONE
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(input.windowToken, 0)
        } else {
            input.visibility = VISIBLE
            input.requestFocus()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val knob = ControllerLayout.KNOB * d
        val btnW = ControllerLayout.BASE_ACTION_W * d
        val gap = 8 * d
        val rowW = knob + 3 * (btnW + gap)
        val inputH = if (input.visibility == VISIBLE) input.measuredHeight + 4 * d else 0f
        if (input.visibility == VISIBLE) {
            val wms = MeasureSpec.makeMeasureSpec((150 * d).toInt(), MeasureSpec.EXACTLY)
            input.measure(wms, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        }
        setMeasuredDimension(rowW.toInt(), (rowH + inputH).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val op = prefs.opacity / 100f
        val knob = ControllerLayout.KNOB * d
        val btnW = ControllerLayout.BASE_ACTION_W * d
        val gap = 8 * d
        var x = 0f
        rectCtrl.set(x, 0f, x + knob, knob); x += knob + gap
        rectKb.set(x, 0f, x + btnW, knob); x += btnW + gap
        rectEdit.set(x, 0f, x + btnW, knob); x += btnW + gap
        rectExit.set(x, 0f, x + btnW, knob)

        drawBtn(canvas, rectCtrl, if (prefs.collapsed) "CTRL" else "HIDE", "#4ba3a3", op)
        drawBtn(canvas, rectKb, "KB", "#2a3040", op)
        drawBtn(canvas, rectEdit, "EDIT", "#2a3040", op)
        drawBtn(canvas, rectExit, "EXIT", "#d95757", op)
    }

    private fun drawBtn(canvas: Canvas, r: RectF, label: String, borderHex: String, op: Float) {
        val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#141820"); style = Paint.Style.FILL
            alpha = (160 * op).toInt().coerceIn(0, 255)
        }
        val pb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(borderHex); style = Paint.Style.STROKE
            strokeWidth = 1.5f * d; alpha = (255 * op).toInt().coerceIn(0, 255)
        }
        canvas.drawRoundRect(r, 4 * d, 4 * d, bp)
        canvas.drawRoundRect(r, 4 * d, 4 * d, pb)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; typeface = android.graphics.Typeface.MONOSPACE
            isFakeBoldText = true; textSize = 13 * d; textAlign = Paint.Align.CENTER
            alpha = (255 * op).toInt().coerceIn(0, 255)
        }
        canvas.drawText(label, r.centerX(), r.centerY() + tp.textSize / 3, tp)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX; downRawY = event.rawY
                lastRawX = downRawX; lastRawY = downRawY
                knobMoved = false; downAt = System.currentTimeMillis()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastRawX
                val dy = event.rawY - lastRawY
                if (!knobMoved && (kotlin.math.abs(event.rawX - downRawX) > 10 * d ||
                        kotlin.math.abs(event.rawY - downRawY) > 10 * d)) {
                    knobMoved = true
                }
                (layoutParams as? WindowManager.LayoutParams)?.let { lp ->
                    lp.x += dx.toInt(); lp.y += dy.toInt()
                    try { (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                        .updateViewLayout(this, lp) } catch (_: Exception) {}
                }
                lastRawX = event.rawX; lastRawY = event.rawY
                return true
            }
            MotionEvent.ACTION_UP -> {
                (layoutParams as? WindowManager.LayoutParams)?.let { lp ->
                    if (knobMoved) {
                        prefs.knobX = (lp.x / screenW).coerceIn(0f, 1f)
                        prefs.knobY = (lp.y / screenH).coerceIn(0f, 1f)
                    }
                }
                if (!knobMoved && System.currentTimeMillis() - downAt < 400L) {
                    when {
                        rectCtrl.contains(event.x, event.y) -> onToggleCollapse()
                        rectKb.contains(event.x, event.y) -> onKeyboardToggle()
                        rectEdit.contains(event.x, event.y) -> onEditRequest()
                        rectExit.contains(event.x, event.y) -> onExit()
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
