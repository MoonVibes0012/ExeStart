package com.onisonge.exestart.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.onisonge.exestart.MainActivity
import com.onisonge.exestart.controller.ControllerPrefs
import com.onisonge.exestart.controller.ControllerRenderer
import com.onisonge.exestart.controller.ResolvedControl
import com.onisonge.exestart.controller.TouchRouter
import com.onisonge.exestart.controller.VirtualControllerMapping
import com.onisonge.exestart.controller.GameControllerBridge

/**
 * TEST MODE (rev B) — panel live: layout preset dirender dalam box mini,
 * sentuhan → TouchRouter → tampilkan event real-time (axis/button/key) + state
 * native queue (drainGamepadEvents) supaya jalur JNI terverifikasi end-to-end.
 */
object ControllerTestScreen {

    private val bg = Color.parseColor("#0a0c10")
    private val brd = Color.parseColor("#2a3040")
    private val txt = Color.parseColor("#e6e9ef")
    private val mut = Color.parseColor("#8a93a4")
    private val acc = Color.parseColor("#4ba3a3")
    private val ok = Color.parseColor("#4ba36c")

    fun dip(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun build(activity: MainActivity): View {
        val ctx = activity
        val prefs = ControllerPrefs(ctx)
        val defaults = ControllerPrefs.readDefaults(ctx)
        val layout = prefs.layoutFor(prefs.preset, defaults)

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
        }
        col.addView(TextView(ctx).apply {
            text = "TEST · ${layout.name.uppercase()} · sentuh pad di bawah"
            setTextColor(txt); typeface = Typeface.MONOSPACE; textSize = 13f
            setPadding(dip(ctx, 16), dip(ctx, 12), dip(ctx, 16), dip(ctx, 4))
        })
        col.addView(TextView(ctx).apply {
            text = "native lib: ${if (GameControllerBridge.available) "OK (event masuk antrian Rust)" else "TIDAK ADA (event dibuang)"}"
            setTextColor(if (GameControllerBridge.available) ok else mut)
            typeface = Typeface.MONOSPACE; textSize = 11f
            setPadding(dip(ctx, 16), 0, dip(ctx, 16), dip(ctx, 8))
        })

        val statusView = TextView(ctx).apply {
            setTextColor(acc); typeface = Typeface.MONOSPACE; textSize = 12f
            setPadding(dip(ctx, 16), dip(ctx, 8), dip(ctx, 16), dip(ctx, 8))
        }
        val nativeView = TextView(ctx).apply {
            setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 11f
            setPadding(dip(ctx, 16), 0, dip(ctx, 16), dip(ctx, 8))
        }

        val pad = MiniPadView(ctx, layout, prefs.scale / 100f) { events ->
            val sb = StringBuilder()
            for (e in events) sb.append(e).append('\n')
            statusView.text = sb.toString()
            if (GameControllerBridge.available) {
                val drained = GameControllerBridge.drainGamepadEvents()
                if (drained.isNotEmpty()) {
                    val nsb = StringBuilder("native out: ")
                    var i = 0
                    while (i + 2 < drained.size) {
                        nsb.append(VirtualControllerMapping.describe(drained[i], drained[i + 1], drained[i + 2])).append(' ')
                        i += 3
                    }
                    nativeView.text = nsb.toString()
                }
            }
        }
        col.addView(pad, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dip(ctx, 220)).apply {
            setMargins(dip(ctx, 16), 0, dip(ctx, 16), 0) })
        col.addView(statusView)
        col.addView(nativeView)

        col.addView(TextView(ctx).apply {
            text = "MAPPING XINPUT (rev C → Wine)\n" +
                "A=0x1000 B=0x2000 X=0x4000 Y=0x8000\n" +
                "DPAD=0x0001..0x0008 · START=0x0010 · SELECT=0x0020\n" +
                "LS=0x0040 RS=0x0080 LB=0x0100 RB=0x0200 GUIDE=0x0400\n" +
                "AXIS: LX=0 LY=1 RX=2 RY=3 LT=4 RT=5 (trigger 0..255)"
            setTextColor(mut); typeface = Typeface.MONOSPACE; textSize = 11f
            setPadding(dip(ctx, 16), dip(ctx, 12), dip(ctx, 16), dip(ctx, 16))
        })

        return ScrollView(ctx).apply { addView(col); setBackgroundColor(bg) }
    }

    /** Pad mini: render + route touch ke TouchRouter (tanpa overlay service). */
    private class MiniPadView(
        context: Context,
        layout: com.onisonge.exestart.controller.ControllerLayout,
        scaleF: Float,
        private val onEvents: (List<String>) -> Unit
    ) : View(context) {

        private val renderer = ControllerRenderer(resources.displayMetrics.density)
        private var resolved: List<ResolvedControl> = emptyList()
        private val events = ArrayList<String>()
        private val router: TouchRouter

        init {
            val sink: (Int, Int, Int) -> Unit = { t, c, v ->
                if (GameControllerBridge.available) GameControllerBridge.gamepadEvent(t, c, v)
            }
            router = TouchRouter(emptyList(), sink)
            setBackgroundColor(Color.parseColor("#060809"))
            post {
                resolved = layout.resolve(width.toFloat(), height.toFloat(), scaleF)
                router.updateControls(resolved)
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val pressed = router.pressedIds()
            renderer.drawGroupHousings(canvas, resolved, 1.0f)
            for (rc in resolved) {
                renderer.drawControl(canvas, rc, rc.spec.id in pressed, 1.0f)
                if (rc.shape == "stick" || rc.spec.type == "stick") {
                    val st = router.stickState(rc.spec.id)
                    renderer.drawStickThumb(canvas, rc, st?.thumbX ?: 0f, st?.thumbY ?: 0f, 1.0f)
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                    router.onDown(event.getPointerId(event.actionIndex), event.getX(event.actionIndex), event.getY(event.actionIndex))
                MotionEvent.ACTION_MOVE ->
                    for (i in 0 until event.pointerCount)
                        router.onMove(event.getPointerId(i), event.getX(i), event.getY(i))
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                    router.onUp(event.getPointerId(event.actionIndex), event.getX(event.actionIndex), event.getY(event.actionIndex))
                MotionEvent.ACTION_CANCEL -> router.onCancel()
            }
            events.clear()
            events.addAll(router.lastEvents)
            onEvents(events.toList())
            invalidate()
            return true
        }
    }
}
