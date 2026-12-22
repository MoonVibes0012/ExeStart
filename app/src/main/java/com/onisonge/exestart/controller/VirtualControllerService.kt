package com.onisonge.exestart.controller

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager

/**
 * Overlay service virtual controller (TYPE_APPLICATION_OVERLAY, API 26+).
 *
 * Dua jendela:
 *  1. Controls window — bbox semua kontrol (fraction of screen), FLAG_NOT_TOUCH_MODAL
 *     sehingga sentuhan di luar box tetap sampai ke aplikasi/game di bawah.
 *  2. Knob window — CTRL/KB/EDIT/EXIT, draggable.
 *
 * Kontrol: start/stop dari MainActivity Settings (Controller section). Perubahan
 * prefs saat jalan → kirim intent ACTION_APPLY (service re-read).
 */
class VirtualControllerService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var prefs: ControllerPrefs
    private var defaults: Map<String, ControllerLayout> = emptyMap()

    private var controlsView: VirtualControllerOverlayView? = null
    private var knobView: VirtualControllerKnobView? = null
    private var controlsLp: WindowManager.LayoutParams? = null
    private var knobLp: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = ControllerPrefs(this)
        defaults = ControllerPrefs.readDefaults(this)
        attachKnob()
        attachControls()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_APPLY -> {
                controlsView?.refreshSize()
                controlsView?.applyPrefs()
                relayoutControls()
                knobView?.invalidate()
            }
            ACTION_EDIT -> enterEdit()
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        controlsView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        knobView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        controlsView = null; knobView = null
        running = false
        super.onDestroy()
    }

    @SuppressLint("InflateParams")
    private fun attachControls() {
        val view = VirtualControllerOverlayView(this, prefs, defaults,
            onExit = { prefs.enabled = false; stopSelf() },
            onSave = { relayoutControls() })
        controlsView = view
        relayoutControls()
    }

    /** Hitung bbox kontrol + pasang/geser jendela controls. */
    private fun relayoutControls() {
        val view = controlsView ?: return
        view.refreshSize()
        if (prefs.collapsed) {
            if (view.windowToken != null) {
                try { wm.removeView(view) } catch (_: Exception) {}
            }
            return
        }
        val dm = resources.displayMetrics
        val resolved = view.layoutControls()
        if (resolved.isEmpty()) return
        val pad = (12 * resources.displayMetrics.density).toInt()
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = Int.MIN_VALUE; var b = Int.MIN_VALUE
        for (rc in resolved) {
            l = minOf(l, (rc.cx - rc.w / 2).toInt()); r = maxOf(r, (rc.cx + rc.w / 2).toInt())
            t = minOf(t, (rc.cy - rc.h / 2).toInt()); b = maxOf(b, (rc.cy + rc.h / 2).toInt())
        }
        l = (l - pad).coerceAtLeast(0); t = (t - pad).coerceAtLeast(0)
        r = (r + pad).coerceAtMost(dm.widthPixels); b = (b + pad).coerceAtMost(dm.heightPixels)
        view.originX = l.toFloat(); view.originY = t.toFloat()
        val lp = controlsLp ?: WindowManager.LayoutParams(
            r - l, b - t,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).also { controlsLp = it }
        lp.width = r - l; lp.height = b - t
        lp.x = l; lp.y = t
        lp.gravity = Gravity.TOP or Gravity.START
        if (view.windowToken == null) {
            try { wm.addView(view, lp) } catch (_: Exception) {}
        } else {
            try { wm.updateViewLayout(view, lp) } catch (_: Exception) {}
        }
    }

    private fun attachKnob() {
        val view = VirtualControllerKnobView(this, prefs,
            onToggleCollapse = {
                prefs.collapsed = !prefs.collapsed
                relayoutControls()
                knobView?.invalidate()
            },
            onExit = { prefs.enabled = false; stopSelf() },
            onEditRequest = { enterEdit() },
            onKeyboardToggle = { toggleKeyboard() })
        knobView = view
        val dm = resources.displayMetrics
        val knobW = ((ControllerLayout.KNOB + 3 * ControllerLayout.BASE_ACTION_W + 4 * 8)
            * dm.density).toInt() + (8 * dm.density).toInt()
        val lp = WindowManager.LayoutParams(
            knobW, (ControllerLayout.KNOB * dm.density).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = (prefs.knobX * dm.widthPixels).toInt()
        lp.y = (prefs.knobY * dm.heightPixels).toInt()
        knobLp = lp
        try { wm.addView(view, lp) } catch (_: Exception) {}
    }

    /** Keyboard: jendela knob sementara focusable agar IME bisa tampil. */
    private fun toggleKeyboard() {
        val view = knobView ?: return
        val lp = knobLp ?: return
        val wantFocusable = (lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0
        if (wantFocusable) {
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        try { wm.updateViewLayout(view, lp) } catch (_: Exception) {}
        view.toggleKeyboard()
    }

    private fun enterEdit() {
        val v = controlsView ?: return
        if (prefs.collapsed) {
            prefs.collapsed = false
            relayoutControls()
        }
        v.enterEditMode()
    }

    companion object {
        const val ACTION_APPLY = "com.onisonge.exestart.controller.APPLY"
        const val ACTION_EDIT = "com.onisonge.exestart.controller.EDIT"
        const val ACTION_STOP = "com.onisonge.exestart.controller.STOP"

        /** Status untuk settings UI — service bisa mati saat app foreground. */
        @Volatile
        var running: Boolean = false
            private set

        /** Start bila permission overlay granted. Return false bila perlu izin / startService ditolak. */
        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            return try {
                running = true
                context.startService(Intent(context, VirtualControllerService::class.java))
                true
            } catch (_: Exception) {
                running = false
                false
            }
        }

        fun stop(context: Context) {
            running = false
            try { context.stopService(Intent(context, VirtualControllerService::class.java)) } catch (_: Exception) {}
        }

        fun sendAction(context: Context, action: String) {
            if (!running) return
            context.startService(Intent(context, VirtualControllerService::class.java).setAction(action))
        }
    }
}
