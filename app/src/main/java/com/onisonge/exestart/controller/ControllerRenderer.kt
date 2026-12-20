package com.onisonge.exestart.controller

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface

/**
 * Renderer kontrol virtual — dipakai overlay service dan test screen.
 * Palet & gaya sesuai docs/UI_TOKENS.md (anti-AI: mono, border 1-2px, radius ≤4dp,
 * tanpa gradient/glow/emoji). Semua alpha dikontrol opacity user (0.2..1.0).
 */
class ControllerRenderer(private val density: Float) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141820")
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2a3040")
        style = Paint.Style.STROKE
        strokeWidth = d(1f).coerceAtLeast(1f)
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4ba3a3")
        style = Paint.Style.STROKE
        strokeWidth = d(2f).coerceAtLeast(2f)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#e6e9ef")
        typeface = Typeface.MONOSPACE
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4ba3a3")
        style = Paint.Style.FILL
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8a93a4")
        style = Paint.Style.FILL
    }
    private val errorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#d95757")
        style = Paint.Style.STROKE
        strokeWidth = d(1f).coerceAtLeast(1f)
    }

    private val rect = RectF()
    private val path = Path()

    fun d(dp: Float): Float = dp * density

    /** Gambar satu kontrol. cx,cy = pusat (view-local). opacityF = 0.2..1.0. */
    fun drawControl(canvas: Canvas, rc: ResolvedControl, pressed: Boolean, opacityF: Float,
                    selected: Boolean = false) {
        val save = canvas.save()
        val scaleF = if (pressed) 0.95f else 1.0f
        canvas.translate(rc.cx, rc.cy)
        canvas.scale(scaleF, scaleF)
        borderPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)
        bgPaint.alpha = (160 * opacityF).toInt().coerceIn(0, 255) // ~0.62 bg alpha
        textPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)
        thumbPaint.alpha = (200 * opacityF).toInt().coerceIn(0, 255)
        arrowPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)
        val stroke = if (pressed) accentPaint else borderPaint
        when (rc.shape) {
            "stick" -> {
                rect.set(-rc.w / 2, -rc.h / 2, rc.w / 2, rc.h / 2)
                canvas.drawCircle(0f, 0f, rc.w / 2, bgPaint)
                canvas.drawCircle(0f, 0f, rc.w / 2, if (pressed) accentPaint else borderPaint)
            }
            "arrow" -> drawArrow(canvas, rc, pressed, opacityF)
            "rrect" -> {
                rect.set(-rc.w / 2, -rc.h / 2, rc.w / 2, rc.h / 2)
                canvas.drawRoundRect(rect, d(4f), d(4f), bgPaint)
                canvas.drawRoundRect(rect, d(4f), d(4f), stroke)
                drawLabel(canvas, rc, textPaint)
            }
            else -> { // circle
                canvas.drawCircle(0f, 0f, rc.w / 2, bgPaint)
                canvas.drawCircle(0f, 0f, rc.w / 2, stroke)
                drawLabel(canvas, rc, textPaint)
            }
        }
        if (selected) {
            rect.set(-rc.w / 2 - d(4f), -rc.h / 2 - d(4f), rc.w / 2 + d(4f), rc.h / 2 + d(4f))
            canvas.drawRect(rect, accentPaint)
        }
        canvas.restoreToCount(save)
    }

    /** Thumb stick pada offset (dx,dy) dari pusat stick. */
    fun drawStickThumb(canvas: Canvas, rc: ResolvedControl, dx: Float, dy: Float, opacityF: Float) {
        thumbPaint.alpha = (200 * opacityF).toInt().coerceIn(0, 255)
        val maxR = rc.w / 2 - d(12f)
        canvas.drawCircle(dx.coerceIn(-maxR, maxR), dy.coerceIn(-maxR, maxR), d(ControllerLayout.BASE_THUMB / 2), thumbPaint)
        borderPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)
val r = d(3f)
        val cx = dx.coerceIn(-maxR, maxR); val cy = dy.coerceIn(-maxR, maxR)
        rect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawCircle(cx, cy, d(2f), borderPaint)
    }

    private fun drawArrow(canvas: Canvas, rc: ResolvedControl, pressed: Boolean, opacityF: Float) {
        val s = rc.w / 2
        path.reset()
        when (rc.spec.dir) {
            "up" -> { path.moveTo(0f, -s); path.lineTo(s * 0.7f, s * 0.45f); path.lineTo(-s * 0.7f, s * 0.45f) }
            "down" -> { path.moveTo(0f, s); path.lineTo(s * 0.7f, -s * 0.45f); path.lineTo(-s * 0.7f, -s * 0.45f) }
            "left" -> { path.moveTo(-s, 0f); path.lineTo(s * 0.45f, -s * 0.7f); path.lineTo(s * 0.45f, s * 0.7f) }
            else -> { path.moveTo(s, 0f); path.lineTo(-s * 0.45f, -s * 0.7f); path.lineTo(-s * 0.45f, s * 0.7f) }
        }
        path.close()
        val fill = if (pressed) thumbPaint else arrowPaint
        canvas.drawPath(path, fill)
        canvas.drawPath(path, if (pressed) accentPaint else borderPaint)
    }

    private fun drawLabel(canvas: Canvas, rc: ResolvedControl, p: Paint) {
        val label = rc.spec.label
        if (label.isEmpty()) return
        val size = d(14f) * rc.spec.sizeFactor.coerceAtMost(1.2f)
        p.textSize = size
        val y = if (rc.shape == "rrect") p.textSize / 3 else p.textSize / 3
        canvas.drawText(label, 0f, y, p)
    }

    /** Label kecil untuk mode edit/debug. */
    fun debugLabel(canvas: Canvas, text: String, cx: Float, cy: Float, opacityF: Float) {
        textPaint.textSize = d(11f)
        textPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)
        canvas.drawText(text, cx, cy, textPaint)
    }
}
