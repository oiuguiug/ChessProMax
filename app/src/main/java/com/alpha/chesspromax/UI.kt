package com.alpha.chesspromax

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.hardware.display.*
import android.media.*
import android.media.projection.*
import android.os.*
import android.provider.Settings
import android.util.AttributeSet
import android.view.*
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.*
import java.io.File
import kotlin.math.*

class ChessBoardView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    var game: ChessGame? = null
    var onMove: (() -> Unit)? = null
    private val lp = Paint().apply { color = Color.rgb(235,210,185) }
    private val dp = Paint().apply { color = Color.rgb(115,75,140) }
    private val hp = Paint().apply { color = Color.argb(140,255,230,80); style = Paint.Style.FILL }
    private val sp = Paint().apply { color = Color.argb(160,80,255,140); style = Paint.Style.FILL }
    private val pw = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; setShadowLayer(4f,2f,2f,Color.BLACK) }
    private val pb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(25,25,30); textAlign = Paint.Align.CENTER; setShadowLayer(4f,2f,2f,Color.LTGRAY) }
    private var sq = 0f; private var bl = 0f; private var bt = 0f; private var leg = emptyList<Int>()
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w,h,ow,oh); val s = min(w,h); sq = s/8f; bl = (w-s)/2f; bt = (h-s)/2f
        pw.textSize = sq*0.72f; pb.textSize = sq*0.72f
    }
    override fun onDraw(cv: Canvas) {
        val g = game ?: return
        for (r in 0..7) for (c in 0..7) {
            val l = bl+c*sq; val t = bt+r*sq; val i = r*8+c
            cv.drawRect(l,t,l+sq,t+sq, if ((r+c)%2==0) lp else dp)
            if (i==g.sel) cv.drawRect(l,t,l+sq,t+sq,sp) else if (i in leg) cv.drawCircle(l+sq/2f,t+sq/2f,sq*0.15f,hp)
            val p = g.pieceAt(i)
            if (p != '.') {
                val gl = when(p.uppercaseChar()){ 'K'->"♚";'Q'->"♛";'R'->"♜";'B'->"♝";'N'->"♞";'P'->"♟";else->"" }
                val pt = if(g.isW(p)) pw else pb
                cv.drawText(gl, l+sq/2f, t+sq/2f-(pt.descent()+pt.ascent())/2f, pt)
            }
        }
        if (g.hf>=0 && g.ht>=0) arrow(cv,g.hf,g.ht,Color.argb(230,40,255,120))
        if (g.hf2>=0 && g.ht2>=0) arrow(cv,g.hf2,g.ht2,Color.argb(200,60,150,255))
        if (g.hf3>=0 && g.ht3>=0) arrow(cv,g.hf3,g.ht3,Color.argb(180,255,165,0))
        if (g.hf>=0 && g.ht>=0) pill(cv,g.hf,g.ht,"أفضل نقلة")
    }
    private fun arrow(cv: Canvas, f: Int, t: Int, col: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; strokeWidth = sq*0.11f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
        val fx = bl+(f%8)*sq+sq/2f; val fy = bt+(f/8)*sq+sq/2f; val tx = bl+(t%8)*sq+sq/2f; val ty = bt+(t/8)*sq+sq/2f
        val dx = tx-fx; val dy = ty-fy; val len = hypot(dx.toDouble(),dy.toDouble()).toFloat().coerceAtLeast(1f)
        val ux = dx/len; val uy = dy/len; val hh = sq*0.34f; val px = tx-ux*hh*0.4f; val py = ty-uy*hh*0.4f
        cv.drawLine(fx,fy,px,py,p); val nx = -uy; val ny = ux
        val path = Path().apply { moveTo(tx,ty); lineTo(px+nx*hh*0.5f,py+ny*hh*0.5f); lineTo(px-nx*hh*0.5f,py-ny*hh*0.5f); close() }
        cv.drawPath(path, Paint(p).apply { style = Paint.Style.FILL })
    }
    private fun pill(cv: Canvas, f: Int, t: Int, text: String) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(124,92,255) }
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = sq*0.22f; textAlign = Paint.Align.CENTER }
        val mx = bl+((f%8+t%8)/2f+0.5f)*sq; val my = bt+((f/8+t/8)/2f+0.5f)*sq
        val r = sq*0.42f
        cv.drawRoundRect(mx-r, my-sq*0.16f, mx+r, my+sq*0.16f, r, r, p)
        cv.drawText(text, mx, my+tp.textSize*0.35f, tp)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_DOWN) return true
        val g = game ?: return true
        val c = ((e.x-bl)/sq).toInt(); val r = ((e.y-bt)/sq).toInt()
        if (r !in 0..7 || c !in 0..7) return true
        val i = r*8+c
        if (g.sel == -1) { if (g.moves(i).isNotEmpty()) { g.sel = i; leg = g.moves(i); invalidate() } }
        else if (i == g.sel) { g.sel = -1; leg = emptyList(); invalidate() }
        else if (g.move(g.sel, i)) { leg = emptyList(); invalidate(); onMove?.invoke() }
        else if (g.moves(i).isNotEmpty()) { g.sel = i; leg = g.moves(i); invalidate() }
        return true
    }
    fun refresh() { val g = game; leg = if (g != null && g.sel != -1) g.moves(g.sel) else emptyList(); invalidate() }
}

class OverlayArrowsView(c: Context) : View(c) {
    data class Arr(val f: Int, val t: Int, val col: Int, val rank: Int)
    private var list: List<Arr> = emptyList()
    private var rect: RectF? = null
    private var evalText = ""
    fun update(r: RectF?, a: List<Arr>, eval: String) { rect = r; list = a; evalText = eval; invalidate() }
    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        val r = rect
        if (r != null) {
            val sq = r.width() / 8f
            val colors = intArrayOf(Color.argb(235, 40, 255, 120), Color.argb(220, 60, 150, 255), Color.argb(200, 255, 165, 0))
            for (a in list) {
                val col = colors[min(a.rank, 2)]
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; strokeWidth = sq * 0.12f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
                val fx = r.left + (a.f % 8 + 0.5f) * sq; val fy = r.top + (a.f / 8 + 0.5f) * sq
                val tx = r.left + (a.t % 8 + 0.5f) * sq; val ty = r.top + (a.t / 8 + 0.5f) * sq
                val dx = tx - fx; val dy = ty - fy; val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                val ux = dx / len; val uy = dy / len; val hl = sq * 0.34f
                val px = tx - ux * hl * 0.4f; val py = ty - uy * hl * 0.4f
                cv.drawLine(fx, fy, px, py, p)
                val nx = -uy; val ny = ux
                val path = Path().apply { moveTo(tx, ty); lineTo(px + nx * hl * 0.5f, py + ny * hl * 0.5f); lineTo(px - nx * hl * 0.5f, py - ny * hl * 0.5f); close() }
                cv.drawPath(path, Paint(p).apply { style = Paint.Style.FILL })
            }
            if (list.isNotEmpty()) {
                val a = list[0]
                val mx = r.left + ((a.f % 8 + a.t % 8) / 2f + 0.5f) * sq
                val my = r.top + ((a.f / 8 + a.t / 8) / 2f + 0.5f) * sq
                val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(124, 92, 255) }
                cv.drawRoundRect(mx - sq * 0.55f, my - sq * 0.18f, mx + sq * 0.55f, my + sq * 0.18f, sq * 0.2f, sq * 0.2f, pill)
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = sq * 0.22f; textAlign = Paint.Align.CENTER }
                cv.drawText("Best move", mx, my + tp.textSize * 0.35f, tp)
            }
        }
        if (evalText.isNotEmpty()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 28f }
            cv.drawText(evalText, 16f, 40f, tp)
        }
    }
}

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
    @Volatile private var busy = false
    @Volatile private var calibrated: Calibration? = null
    private var calKey = ""
    private var db: DbHelper? = null
    private val loop = object : Runnable { override fun run() { grab(); h.postDelayed(this, 1100) } }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        EngineManager.init(this)
        LuaRules.init(this)
        db = DbHelper(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics; sw = dm.widthPixels; sh = dm.heightPixels; dn = dm.density
        ov = OverlayArrowsView(this)
        val p = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }
        wm?.addView(ov, p)
        controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.argb(180, 20, 12, 42)) }
        val bCal = Button(this).apply { text = "معايرة"; textSize = 12f; setOnClickListener { calibrateFromFrame() } }
        val bStop = Button(this).apply { text = "إيقاف"; textSize = 12f; setOnClickListener { stopSelf() } }
        controls?.addView(bCal); controls?.addView(bStop)
        val cp = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.END; x = 20; y = 120
        }
        wm?.addView(controls, cp)
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        fg()
        val rc = i?.getIntExtra("rc", 0) ?: 0
        val d = i?.getParcelableExtra<Intent>("d")
        if (d != null && proj == null) {
            proj = (getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).getMediaProjection(rc, d)
            ir = ImageReader.newInstance(sw, sh, PixelFormat.RGBA_8888, 2)
            vd = proj?.createVirtualDisplay("SB", sw, sh, dn.toInt(), DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ir?.surface, null, h)
            h.post(loop)
        }
        return START_STICKY
    }

    private fun fg() {
        val id = "sb"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(id, "ChessProMax", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, id).setContentTitle("ChessProMax Screen Reader")
            .setContentText("قراءة الرقعة ورسم الأسهم").setSmallIcon(android.R.drawable.ic_menu_compass).build()
        startForeground(79, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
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
            lastFrame?.recycle()
            lastFrame = crop
            processFrame(crop)
        } catch (_: Exception) {} finally { img.close() }
    }

    private fun calibrateFromFrame() {
        val f = lastFrame ?: run { toast("لا توجد لقطة بعد"); return }
        val cal = BoardVision.calibrate(f) ?: run { toast("لم يتم اكتشاف رقعة"); return }
        calKey = (ChessAccessibilityService.lastPackage.ifEmpty { "generic" }) + "_" + (if (true) "w" else "b")
        calibrated = cal
        db?.saveCal(calKey, cal.toJson())
        toast("تمت المعايرة")
    }

    private fun processFrame(bmp: Bitmap) {
        if (busy) return
        val prefs = getSharedPreferences("prefs", MODE_PRIVATE)
        if (prefs.getBoolean("hide", false)) { ov?.update(null, emptyList(), ""); return }
        val cal = calibrated ?: db?.loadCal((ChessAccessibilityService.lastPackage.ifEmpty { "generic" }) + "_w")?.let { Calibration.fromJson(it) }
        if (cal == null) { toast("اضغط معايرة على الوضعية الابتدائية"); return }
        val det = BoardVision.detect(bmp) ?: return
        val turnText = ChessAccessibilityService.lastTurnText.lowercase()
        val turnWhite = !(turnText.contains("black") || turnText.contains("أسود"))
        val fen = BoardVision.classify(bmp, cal, true, turnWhite) ?: return
        if (EngineManager.active == null) { toast("حمّل محركاً من الإعدادات"); return }
        busy = true
        val depth = prefs.getInt("depth", 20)
        val elo = prefs.getInt("elo", 2500)
        val multi = if (prefs.getBoolean("multi", true)) 3 else 1
        EngineManager.analyze(fen, depth, elo, multi) { res ->
            busy = false
            if (res.isEmpty()) return@analyze
            val rect = RectF(det.left.toFloat(), det.top.toFloat(), (det.left + det.size).toFloat(), (det.top + det.size).toFloat())
            val arrs = ArrayList<OverlayArrowsView.Arr>()
            res.forEachIndexed { idx, p ->
                val mv = p.first
                if (mv.length >= 4) {
                    val f = (8 - (mv[1] - '0')) * 8 + (mv[0] - 'a')
                    val t = (8 - (mv[3] - '0')) * 8 + (mv[2] - 'a')
                    arrs.add(OverlayArrowsView.Arr(f, t, 0, idx))
                }
            }
            val ev = "%.2f".format(res[0].second / 100.0)
            ov?.update(rect, arrs, "Eval: $ev")
        }
    }

    private fun toast(t: String) {
        h.post { Toast.makeText(this, t, Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroy() {
        super.onDestroy()
        h.removeCallbacksAndMessages(null)
        try { vd?.release() } catch (_: Exception) {}
        try { ir?.close() } catch (_: Exception) {}
        try { proj?.stop() } catch (_: Exception) {}
        ov?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        controls?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        lastFrame?.recycle()
    }
    companion object {
        fun start(c: Context, rc: Int, d: Intent) {
            val i = Intent(c, ScreenBotService::class.java).putExtra("rc", rc).putExtra("d", d)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        }
    }
}

class MainActivity : Activity() {
    private lateinit var bv: ChessBoardView
    private lateinit var status: TextView
    private lateinit var moveList: TextView
    private val game = ChessGame()
    private val checkers = CheckersGame()
    private var chessMode = true
    private val RQ = 1001
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_main)
        EngineManager.init(this)
        LuaRules.init(this)
        bv = ChessBoardView(this)
        findViewById<FrameLayout>(R.id.boardContainer).addView(bv, FrameLayout.LayoutParams(-1, -1))
        status = findViewById(R.id.engineStatus)
        moveList = findViewById(R.id.moveList)
        bv.game = game
        bv.onMove = { updateUi(); bestMove() }
        findViewById<Button>(R.id.btnNew).setOnClickListener { game.reset(); bv.refresh(); updateUi() }
        findViewById<Button>(R.id.btnUndo).setOnClickListener { if (game.undo()) { bv.refresh(); updateUi() } }
        findViewById<Button>(R.id.btnBest).setOnClickListener { bestMove() }
        findViewById<Button>(R.id.btnMode).setOnClickListener {
            chessMode = !chessMode
            updateUi()
            bv.refresh()
        }
        findViewById<Button>(R.id.btnCalibrate).setOnClickListener {
            Toast.makeText(this, "فعّل قارئ الشاشة ثم اضغط معايرة فوق التطبيق الهدف", Toast.LENGTH_LONG).show()
        }
        findViewById<Button>(R.id.btnScreenBot).setOnClickListener { startBot() }
        findViewById<Button>(R.id.btnSettings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        updateUi()
        if (EngineManager.active == null) {
            val cat = EngineCatalog.load(this)
            val sf = cat.firstOrNull { it.id == "stockfish19" }
            if (sf != null) EngineManager.setActive(sf) { updateUi() }
        }
    }
    private fun updateUi() {
        val a = EngineManager.active
        status.text = "${a?.name ?: "اختر محركاً"} | Elo 2500 | عمق ${getSharedPreferences("prefs", MODE_PRIVATE).getInt("depth", 20)} | MultiPV 3"
        moveList.text = game.san.joinToString(" ")
    }
    private fun bestMove() {
        val fen = game.fen()
        EngineManager.analyze(fen, 20, 2500, 3) { res ->
            if (res.isEmpty()) {
                val bm = game.best()
                if (bm != null) game.setMultiHints(listOf("${'a'+(bm.first%8)}${8-bm.first/8}${'a'+(bm.second%8)}${8-bm.second/8}"))
            } else game.setMultiHints(res.map { it.first })
            bv.refresh()
            updateUi()
        }
    }
    private fun startBot() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); return
        }
        val m = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(m.createScreenCaptureIntent(), RQ)
    }
    override fun onActivityResult(rq: Int, rc: Int, d: Intent?) {
        super.onActivityResult(rq, rc, d)
        if (rq == RQ && rc == RESULT_OK && d != null) ScreenBotService.start(this, rc, d)
    }
    override fun onDestroy() { super.onDestroy() }
}

class SettingsActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_settings)
        EngineManager.init(this)
        val prefs = getSharedPreferences("prefs", MODE_PRIVATE)
        val list = findViewById<LinearLayout>(R.id.engineList)
        val catalog = EngineCatalog.load(this)
        for (info in catalog) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(8, 8, 8, 8) }
            val name = TextView(this).apply { text = info.name; setTextColor(Color.WHITE); layoutParams = LinearLayout.LayoutParams(0, -2, 2f) }
            val size = TextView(this).apply { text = "${info.sizeMB} MB"; setTextColor(Color.LTGRAY); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            val badge = TextView(this).apply { text = if (info.free) getString(R.string.free) else getString(R.string.pro); setTextColor(if (info.free) Color.GREEN else Color.YELLOW); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            val btn = Button(this).apply { text = getString(R.string.download); textSize = 11f }
            btn.setOnClickListener {
                EngineManager.downloadEngine(info, {}, { ok ->
                    runOnUiThread {
                        Toast.makeText(this, if (ok) "تم تنزيل ${info.name}" else "فشل تنزيل ${info.name}", Toast.LENGTH_SHORT).show()
                        if (ok) EngineManager.setActive(info) { runOnUiThread { Toast.makeText(this, "تم تفعيل ${info.name}", Toast.LENGTH_SHORT).show() } }
                    }
                })
            }
            row.addView(name); row.addView(size); row.addView(badge); row.addView(btn)
            list.addView(row)
        }
        val depthSeek = findViewById<SeekBar>(R.id.depthSeek)
        val depthLabel = findViewById<TextView>(R.id.depthLabel)
        depthSeek.progress = prefs.getInt("depth", 20) - 1
        depthLabel.text = "العمق: ${depthSeek.progress + 1}"
        depthSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { depthLabel.text = "العمق: ${p + 1}"; prefs.edit().putInt("depth", p + 1).apply() }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val eloSeek = findViewById<SeekBar>(R.id.eloSeek)
        val eloLabel = findViewById<TextView>(R.id.eloLabel)
        eloLabel.text = "إيلو: ${500 + eloSeek.progress * 100}"
        eloSeek.progress = ((prefs.getInt("elo", 2500) - 500) / 100)
        eloLabel.text = "إيلو: ${500 + eloSeek.progress * 100}"
        eloSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { eloLabel.text = "إيلو: ${500 + p * 100}"; prefs.edit().putInt("elo", 500 + p * 100).apply() }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        findViewById<Switch>(R.id.swArrows).apply { isChecked = prefs.getBoolean("arrows", true); setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("arrows", v).apply() } }
        findViewById<Switch>(R.id.swMulti).apply { isChecked = prefs.getBoolean("multi", true); setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("multi", v).apply() } }
        findViewById<Switch>(R.id.swEvalBar).apply { isChecked = prefs.getBoolean("evalbar", true); setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("evalbar", v).apply() } }
        findViewById<Switch>(R.id.swHide).apply { isChecked = prefs.getBoolean("hide", false); setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("hide", v).apply() } }
        findViewById<Switch>(R.id.swAuto).apply { isChecked = prefs.getBoolean("auto", false); setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("auto", v).apply() } }
        findViewById<Button>(R.id.btnResetCal).setOnClickListener { deleteFile("calibration.json"); Toast.makeText(this, "تمت إعادة الضبط", Toast.LENGTH_SHORT).show() }
        findViewById<Button>(R.id.btnDeleteEngines).setOnClickListener { File(filesDir, "engines").deleteRecursively(); Toast.makeText(this, "تم حذف المحركات", Toast.LENGTH_SHORT).show() }
        val web = findViewById<WebView>(R.id.webView)
        web.settings.javaScriptEnabled = true
        web.addJavascriptInterface(object {
            @JavascriptInterface fun getState(): String {
                val a = EngineManager.active
                val ev = EngineManager.lastEval / 100.0
                val sb = StringBuilder()
                sb.append("{\"engine\":\"${a?.name ?: ""}\",\"eval\":${"%.2f".format(ev)},\"lines\":[")
                EngineManager.lastLines.forEachIndexed { i, p ->
                    if (i > 0) sb.append(",")
                    sb.append("\"${p.first} (${"%.2f".format(p.second / 100.0)})\"")
                }
                sb.append("]}")
                return sb.toString()
            }
        }, "AndroidBridge")
        web.loadUrl("file:///android_asset/web/index.html")
    }
}
