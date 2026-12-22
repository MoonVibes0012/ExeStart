package com.onisonge.exestart.controller

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface

/**
 * Renderer kontrol virtual — mengadopsi desain prototype docs/img/virtual_controller_mockup.jpg
 * dengan optimasi Canvas ringan (tanpa blur shader berat agar mulus di Android 8+).
 *
 * Perbaikan visual:
 * - Analog stick konsentris ganda + ring tengah halus + titik cyan terang
 * - D-Pad cross housing 12-vertex menyatu (tanpa garis silang + di tengah)
 * - Face button diamond housing bersudut membulat halus (CornerPathEffect)
 * - Tombol hero GUIDE (lingkaran ganda aksen cyan)
 * - Pill EXIT berbingkai merah fungsional (#d95757)
 * - Ukuran label otomatis menyesuaikan kotak agar tidak pernah terpotong
 */
class ControllerRenderer(private val density: Float) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#11161e")
        style = Paint.Style.FILL
    }
    private val stickBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0d121a")
        style = Paint.Style.FILL
    }
    private val innerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141b26")
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2d3a4d")
        style = Paint.Style.STROKE
        strokeWidth = d(1.25f).coerceAtLeast(1f)
    }
    private val housingStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22d3ee")
        style = Paint.Style.STROKE
        strokeWidth = d(1.1f).coerceAtLeast(1f)
        strokeJoin = Paint.Join.ROUND
    }
    private val housingFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#101722")
        style = Paint.Style.FILL
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4ba3a3")
        style = Paint.Style.STROKE
        strokeWidth = d(1.9f).coerceAtLeast(1.8f)
    }
    private val accentBrightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22d3ee")
        style = Paint.Style.STROKE
        strokeWidth = d(2.2f).coerceAtLeast(2f)
    }
    private val errorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#d95757")
        style = Paint.Style.STROKE
        strokeWidth = d(1.8f).coerceAtLeast(1.5f)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#e6e9ef")
        typeface = Typeface.MONOSPACE
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#151d28")
        style = Paint.Style.FILL
    }
    private val thumbInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1e2938")
        style = Paint.Style.FILL
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22d3ee")
        style = Paint.Style.FILL
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9aa4b5")
        style = Paint.Style.FILL
        strokeJoin = Paint.Join.ROUND
    }
    private val arrowPressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22d3ee")
        style = Paint.Style.FILL
        strokeJoin = Paint.Join.ROUND
    }

    private val rect = RectF()
    private val path = Path()
    private val dpadCornerEffect by lazy { CornerPathEffect(d(7f).coerceAtLeast(4f)) }
    private val diamondCornerEffect by lazy { CornerPathEffect(d(14f).coerceAtLeast(8f)) }

    fun d(dp: Float): Float = dp * density

    /**
     * Gambar bingkai pengelompokan halus (D-Pad cross menyatu & Face button diamond membulat)
     * di belakang kontrol agar menyerupai desain prototype tanpa garis berpotongan.
     */
    fun drawGroupHousings(canvas: Canvas, controls: List<ResolvedControl>, opacityF: Float) {
        housingStrokePaint.alpha = (95 * opacityF).toInt().coerceIn(0, 255)
        housingFillPaint.alpha = (115 * opacityF).toInt().coerceIn(0, 255)

        val dpad = controls.filter { it.spec.type == "dpad" }
        if (dpad.size == 4) {
            val minX = dpad.minOf { it.cx - it.w / 2f } - d(3f)
            val maxX = dpad.maxOf { it.cx + it.w / 2f } + d(3f)
            val minY = dpad.minOf { it.cy - it.h / 2f } - d(3f)
            val maxY = dpad.maxOf { it.cy + it.h / 2f } + d(3f)
            val cx = (minX + maxX) / 2f
            val cy = (minY + maxY) / 2f
            val halfArm = (dpad.first().w * 0.56f).coerceAtMost((maxX - minX) * 0.24f)

            // Cross tunggal 12 titik (tanpa garis silang di bagian tengah)
            path.reset()
            path.moveTo(cx - halfArm, minY)
            path.lineTo(cx + halfArm, minY)
            path.lineTo(cx + halfArm, cy - halfArm)
            path.lineTo(maxX, cy - halfArm)
            path.lineTo(maxX, cy + halfArm)
            path.lineTo(cx + halfArm, cy + halfArm)
            path.lineTo(cx + halfArm, maxY)
            path.lineTo(cx - halfArm, maxY)
            path.lineTo(cx - halfArm, cy + halfArm)
            path.lineTo(minX, cy + halfArm)
            path.lineTo(minX, cy - halfArm)
            path.lineTo(cx - halfArm, cy - halfArm)
            path.close()

            housingFillPaint.pathEffect = dpadCornerEffect
            housingStrokePaint.pathEffect = dpadCornerEffect
            canvas.drawPath(path, housingFillPaint)
            canvas.drawPath(path, housingStrokePaint)
            housingFillPaint.pathEffect = null
            housingStrokePaint.pathEffect = null
        }

        val faceIds = setOf("A", "B", "X", "Y", "CROSS", "CIRCLE", "SQUARE", "TRIANGLE", "B1", "B2", "B3", "B4")
        val face = controls.filter { it.spec.id in faceIds && it.shape == "circle" }
        if (face.size == 4) {
            val top = face.minByOrNull { it.cy }!!
            val bot = face.maxByOrNull { it.cy }!!
            val lft = face.minByOrNull { it.cx }!!
            val rgt = face.maxByOrNull { it.cx }!!
            val pad = top.w * 0.72f
            path.reset()
            path.moveTo(top.cx, top.cy - pad)
            path.lineTo(rgt.cx + pad, rgt.cy)
            path.lineTo(bot.cx, bot.cy + pad)
            path.lineTo(lft.cx - pad, lft.cy)
            path.close()

            housingFillPaint.pathEffect = diamondCornerEffect
            housingStrokePaint.pathEffect = diamondCornerEffect
            canvas.drawPath(path, housingFillPaint)
            canvas.drawPath(path, housingStrokePaint)
            housingFillPaint.pathEffect = null
            housingStrokePaint.pathEffect = null
        }
    }

    /** Gambar satu kontrol. cx,cy = pusat (view-local). opacityF = 0.2..1.0. */
    fun drawControl(
        canvas: Canvas,
        rc: ResolvedControl,
        pressed: Boolean,
        opacityF: Float,
        selected: Boolean = false
    ) {
        val save = canvas.save()
        val scaleF = if (pressed) 0.94f else 1.0f
        canvas.translate(rc.cx, rc.cy)
        canvas.scale(scaleF, scaleF)

        val isExit = rc.spec.action == "exit"
        val isGuide = rc.spec.id == "GUIDE"
        val isStick = rc.shape == "stick" || rc.spec.type == "stick"
        val isFace = rc.spec.id in setOf("A", "B", "X", "Y", "CROSS", "CIRCLE", "SQUARE", "TRIANGLE", "B1", "B2", "B3", "B4")

        borderPaint.alpha = (230 * opacityF).toInt().coerceIn(0, 255)
        bgPaint.alpha = (205 * opacityF).toInt().coerceIn(0, 255)
        stickBasePaint.alpha = (210 * opacityF).toInt().coerceIn(0, 255)
        innerFillPaint.alpha = (190 * opacityF).toInt().coerceIn(0, 255)
        accentPaint.alpha = (225 * opacityF).toInt().coerceIn(0, 255)
        accentBrightPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)
        errorPaint.alpha = (240 * opacityF).toInt().coerceIn(0, 255)
        textPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)
        arrowPaint.alpha = (235 * opacityF).toInt().coerceIn(0, 255)
        arrowPressedPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)

        val stroke = when {
            isExit -> errorPaint
            pressed -> accentBrightPaint
            isGuide -> accentBrightPaint
            isFace -> accentPaint
            else -> borderPaint
        }

        when {
            isStick -> {
                val outerR = rc.w / 2f
                val midR = outerR * 0.78f
                canvas.drawCircle(0f, 0f, outerR, stickBasePaint)
                canvas.drawCircle(0f, 0f, outerR, if (pressed) accentBrightPaint else accentPaint)
                canvas.drawCircle(0f, 0f, midR, borderPaint)
            }
            rc.shape == "arrow" -> drawArrow(canvas, rc, pressed)
            rc.shape == "rrect" -> {
                rect.set(-rc.w / 2f, -rc.h / 2f, rc.w / 2f, rc.h / 2f)
                val rad = (rc.h / 2f).coerceAtMost(d(16f))
                canvas.drawRoundRect(rect, rad, rad, bgPaint)
                canvas.drawRoundRect(rect, rad, rad, stroke)
                textPaint.color = when {
                    isExit -> Color.parseColor("#f08080")
                    pressed || isGuide -> Color.parseColor("#22d3ee")
                    else -> Color.parseColor("#e6e9ef")
                }
                drawLabel(canvas, rc, textPaint)
                textPaint.color = Color.parseColor("#e6e9ef")
            }
            else -> { // circle
                val r = rc.w / 2f
                canvas.drawCircle(0f, 0f, r, bgPaint)
                canvas.drawCircle(0f, 0f, r, stroke)
                if (isGuide) {
                    canvas.drawCircle(0f, 0f, r * 0.84f, accentPaint)
                }
                textPaint.color = when {
                    pressed || isGuide -> Color.parseColor("#22d3ee")
                    isFace -> Color.parseColor("#d8f6fb")
                    else -> Color.parseColor("#e6e9ef")
                }
                drawLabel(canvas, rc, textPaint)
                textPaint.color = Color.parseColor("#e6e9ef")
            }
        }
        if (selected) {
            rect.set(-rc.w / 2f - d(4f), -rc.h / 2f - d(4f), rc.w / 2f + d(4f), rc.h / 2f + d(4f))
            canvas.drawRect(rect, accentBrightPaint)
        }
        canvas.restoreToCount(save)
    }

    /** Thumb stick konsentris ganda pada offset (dx,dy) dari pusat stick. */
    fun drawStickThumb(canvas: Canvas, rc: ResolvedControl, dx: Float, dy: Float, opacityF: Float) {
        val outerR = rc.w / 2f
        val thumbR = (outerR * 0.44f).coerceAtLeast(d(6f))
        val maxR = (outerR - thumbR * 0.80f).coerceAtLeast(0f)
        val rawLen = kotlin.math.sqrt(dx * dx + dy * dy)
        val clampedX: Float
        val clampedY: Float
        if (rawLen > maxR && rawLen > 0f) {
            clampedX = dx / rawLen * maxR
            clampedY = dy / rawLen * maxR
        } else {
            clampedX = dx
            clampedY = dy
        }
        val tx = rc.cx + clampedX
        val ty = rc.cy + clampedY

        thumbPaint.alpha = (230 * opacityF).toInt().coerceIn(0, 255)
        thumbInnerPaint.alpha = (210 * opacityF).toInt().coerceIn(0, 255)
        accentBrightPaint.alpha = (240 * opacityF).toInt().coerceIn(0, 255)
        borderPaint.alpha = (200 * opacityF).toInt().coerceIn(0, 255)
        dotPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)

        canvas.drawCircle(tx, ty, thumbR, thumbPaint)
        canvas.drawCircle(tx, ty, thumbR * 0.72f, thumbInnerPaint)
        canvas.drawCircle(tx, ty, thumbR, accentBrightPaint)
        canvas.drawCircle(tx, ty, thumbR * 0.72f, borderPaint)
        canvas.drawCircle(tx, ty, (thumbR * 0.25f).coerceAtLeast(d(2.5f)), dotPaint)
    }

    private fun drawArrow(canvas: Canvas, rc: ResolvedControl, pressed: Boolean) {
        val s = rc.w * 0.42f
        path.reset()
        when (rc.spec.dir) {
            "up" -> { path.moveTo(0f, -s); path.lineTo(s * 0.72f, s * 0.52f); path.lineTo(-s * 0.72f, s * 0.52f) }
            "down" -> { path.moveTo(0f, s); path.lineTo(s * 0.72f, -s * 0.52f); path.lineTo(-s * 0.72f, -s * 0.52f) }
            "left" -> { path.moveTo(-s, 0f); path.lineTo(s * 0.52f, -s * 0.72f); path.lineTo(s * 0.52f, s * 0.72f) }
            else -> { path.moveTo(s, 0f); path.lineTo(-s * 0.52f, -s * 0.72f); path.lineTo(-s * 0.52f, s * 0.72f) }
        }
        path.close()
        canvas.drawPath(path, if (pressed) arrowPressedPaint else arrowPaint)
        canvas.drawPath(path, if (pressed) accentBrightPaint else borderPaint)
    }

    private fun drawLabel(canvas: Canvas, rc: ResolvedControl, p: Paint) {
        val label = rc.spec.label.ifEmpty { rc.spec.action.uppercase() }
        if (label.isEmpty()) return
        val maxH = rc.h * 0.48f
        val maxW = rc.w * 0.80f
        var size = minOf(d(14f) * rc.spec.sizeFactor.coerceAtMost(1.25f), maxH).coerceAtLeast(d(7f))
        p.textSize = size
        val measured = p.measureText(label)
        if (measured > maxW && measured > 0f) {
            size = (size * (maxW / measured)).coerceAtLeast(d(6f))
            p.textSize = size
        }
        val fm = p.fontMetrics
        val baseline = -(fm.ascent + fm.descent) / 2f
        canvas.drawText(label, 0f, baseline, p)
    }

    /** Label kecil untuk mode edit/debug. */
    fun debugLabel(canvas: Canvas, text: String, cx: Float, cy: Float, opacityF: Float) {
        textPaint.textSize = d(11f)
        textPaint.alpha = (255 * opacityF).toInt().coerceIn(0, 255)
        canvas.drawText(text, cx, cy, textPaint)
    }
}
