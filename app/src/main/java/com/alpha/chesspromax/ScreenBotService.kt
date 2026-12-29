package com.alpha.chesspromax

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.math.abs

class ScreenBotService : Service() {
    private var proj: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var ir: ImageReader? = null
    private var ov: OverlayArrowsView? = null
    private var controls: LinearLayout? = null
    private var wm: WindowManager? = null
    private val h = Handler(Looper.getMainLooper())
    private var sw = 0; private var sh = 0; private var dn = 1f
    private var lastFrame: Bitmap? = null
    private var cal: FloatArray? = null
    private var prevStates: IntArray? = null
    private var lastDet: BoardVision.Det? = null
    private var game = ChessGame()
    private var lastToastAt = 0L
    private var busy = false
    private val loop = object : Runnable { override fun run() { grab(); h.postDelayed(this, 800) } }

    private val projCallback = object : MediaProjection.Callback() {
        override fun onStop() { stopSelf() }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        EngineManager.init(this)
        LuaRules.init(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics; sw = dm.widthPixels; sh = dm.heightPixels; dn = dm.density
        if (Settings.canDrawOverlays(this)) {
            tryAddOverlay()
        }
    }

    private fun tryAddOverlay() {
        if (ov != null) return
        try {
            ov = OverlayArrowsView(this)
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START }
            wm?.addView(ov, p)
            controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val bCal = Button(this).apply { text = "معايرة"; setOnClickListener { calibrate() } }
            val bRst = Button(this).apply { text = "تصفير"; setOnClickListener { resetTracking() } }
            val bStop = Button(this).apply { text = "إيقاف"; setOnClickListener { stopSelf() } }
            controls?.addView(bCal); controls?.addView(bRst); controls?.addView(bStop)
            val cp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.END; x = 24; y = 140 }
            wm?.addView(controls, cp)
        } catch (_: Throwable) { ov = null }
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        if (i == null) { stopSelf(); return START_NOT_STICKY }
        return try {
            startFg()
            val rc = i.getIntExtra("rc", 0)
            val d = i.getParcelableExtra<Intent>("d")
            if (d == null) { stopSelf(); return START_NOT_STICKY }
            if (proj == null) {
                val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val mp = mpm.getMediaProjection(rc, d)
                if (mp == null) { stopSelf(); return START_NOT_STICKY }
                proj = mp
                mp.registerCallback(projCallback, h)
                ir = ImageReader.newInstance(sw, sh, PixelFormat.RGBA_8888, 2)
                vd = mp.createVirtualDisplay("SB", sw, sh, dn.toInt(),
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ir?.surface, null, h)
                h.post(loop)
            }
            START_NOT_STICKY
        } catch (t: Throwable) {
            toastOnce("فشل بدء قارئ الشاشة")
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun startFg() {
        val id = "sb"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(id, "ChessProMax", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, id)
            .setContentTitle("ChessProMax Screen Reader")
            .setContentText("تتبع الرقعة ورسم الأسهم")
            .setSmallIcon(android.R.drawable.ic_menu_compass).build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(79, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(79, n)
    }

    private fun toastOnce(msg: String) {
        val now = System.currentTimeMillis()
        if (now - lastToastAt > 3000) { lastToastAt = now; Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    private fun grab() {
        val img = ir?.acquireLatestImage() ?: return
        try {
            val pl = img.planes[0]
            val pad = pl.rowStride - pl.pixelStride * sw
            val bm = Bitmap.createBitmap(sw + pad / pl.pixelStride, sh, Bitmap.Config.ARGB_8888)
            bm.copyPixelsFromBuffer(pl.buffer)
            val crop = Bitmap.createBitmap(bm, 0, 0, sw, sh)
            bm.recycle()
            lastFrame?.recycle(); lastFrame = crop
            if (ov == null && Settings.canDrawOverlays(this)) tryAddOverlay()
            process(crop)
        } catch (_: Throwable) {} finally { img.close() }
    }

    private fun calibrate() {
        val f = lastFrame ?: run { toastOnce("لا توجد لقطة"); return }
        val d = BoardVision.detect(f) ?: run { toastOnce("لم تُكتشف الرقعة"); return }
        val c = BoardVision.buildCalibration(f, d) ?: BoardVision.buildGenericCalibration(f, d) ?: run { toastOnce("المعايرة فشلت"); return }
        cal = c
        prevStates = BoardVision.classify(f, d, c)
        lastDet = d
        game = ChessGame()
        toastOnce("تمت المعايرة — ابدأ اللعب")
    }

    private fun resetTracking() {
        prevStates = null; cal = null; lastDet = null; game = ChessGame()
        ov?.update(null, emptyList(), "")
        toastOnce("تم تصفير التتبع")
    }

    private fun process(bmp: Bitmap) {
        if (busy) return
        val det = BoardVision.detect(bmp) ?: return
        // إذا تغيّر حجم/موضع الرقعة (تبديل تطبيق) أعد المعايرة تلقائياً
        val ld = lastDet
        if (ld != null && (abs(det.left - ld.left) > 24 || abs(det.top - ld.top) > 24 || abs(det.size - ld.size) > 24)) {
            cal = null; prevStates = null
        }
        lastDet = det
        var c = cal
        if (c == null) {
            c = BoardVision.buildGenericCalibration(bmp, det)
                ?: if (BoardVision.looksInitial(bmp, det)) BoardVision.buildCalibration(bmp, det) else null
            if (c != null) {
                cal = c
                prevStates = BoardVision.classify(bmp, det, c)
                game = ChessGame()
                toastOnce("معايرة تلقائية — جاهز")
            }
        }
        if (c == null) return
        val cur = BoardVision.classify(bmp, det, c) ?: return
        val prev = prevStates
        if (prev == null) { prevStates = cur; return }
        val changed = ArrayList<Int>()
        for (i in 0 until 64) if (prev[i] != cur[i]) changed.add(i)
        if (changed.size >= 2) {
            val mv = game.applyScreenStates(prev, cur)
            prevStates = cur
            if (mv != null) requestBestMove(det)
        } else prevStates = cur
    }

    private fun requestBestMove(det: BoardVision.Det) {
        if (EngineManager.active == null) {
            val sf = EngineCatalog.load(this).firstOrNull { it.id == "stockfish19" }
            if (sf != null) EngineManager.setActive(sf) { requestBestMove(det) }
            return
        }
        busy = true
        val fen = game.fen()
        EngineManager.analyze(fen, 18, 3000, 3) { res ->
            busy = false
            val rect = BoardVision.rectF(det)
            val arrs = ArrayList<OverlayArrowsView.Arr>()
            res.forEachIndexed { idx, p ->
                val u = p.first
                if (u.length >= 4) {
                    val fc = u[0] - 'a'; val fr = u[1] - '0'
                    val tc = u[2] - 'a'; val tr = u[3] - '0'
                    arrs.add(OverlayArrowsView.Arr((8 - fr) * 8 + fc, (8 - tr) * 8 + tc, 0, idx))
                }
            }
            val ev = res.firstOrNull()?.second?.div(100.0) ?: 0.0
            ov?.update(rect, arrs, "Eval: %.2f".format(ev))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        h.removeCallbacksAndMessages(null)
        try { proj?.unregisterCallback(projCallback) } catch (_: Throwable) {}
        try { vd?.release() } catch (_: Throwable) {}
        try { ir?.close() } catch (_: Throwable) {}
        try { proj?.stop() } catch (_: Throwable) {}
        try { ov?.let { wm?.removeView(it) } } catch (_: Throwable) {}
        try { controls?.let { wm?.removeView(it) } } catch (_: Throwable) {}
        lastFrame?.recycle()
    }

    companion object {
        fun start(c: Context, rc: Int, d: Intent) {
            val i = Intent(c, ScreenBotService::class.java).putExtra("rc", rc).putExtra("d", d)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        }
    }
}
