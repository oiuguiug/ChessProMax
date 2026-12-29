package com.alpha.chesspromax

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class EngineInfo(
    val id: String, val name: String, val author: String, val free: Boolean,
    val sizeMB: Int, val url: String, val sha256: String,
    val nnueUrl: String = "", val nnueName: String = "", val binaryName: String = ""
)

fun ensureNnue(ctx: Context) {
    for (name in listOf("nn-small.nnue")) {
        val dst = File(ctx.filesDir, name)
        if (!dst.exists()) {
            try { ctx.assets.open(name).use { i -> dst.outputStream().use { i.copyTo(it) } } } catch (_: Exception) {}
        }
    }
}

object EngineCatalog {
    fun load(ctx: Context): List<EngineInfo> {
        val out = ArrayList<EngineInfo>()
        try {
            val txt = ctx.assets.open("engines/catalog.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(txt)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(EngineInfo(
                    o.optString("id"), o.optString("name"), o.optString("author", ""),
                    o.optBoolean("free", true), o.optInt("sizeMB", 10),
                    o.optString("url", ""), o.optString("sha256", ""),
                    o.optString("nnueUrl", ""), o.optString("nnueName", ""),
                    o.optString("binaryName", "")
                ))
            }
        } catch (_: Exception) {}
        if (out.isEmpty()) {
            out.add(EngineInfo("stockfish19", "Stockfish 19 (مدمج NNUE)", "Stockfish", true, 5, "", "", "", "", "libstockfish.so"))
        }
        return out
    }
}

class UciEngine(private val ctx: Context, val info: EngineInfo) {
    private var proc: java.lang.Process? = null
    private var writer: OutputStreamWriter? = null
    private var reader: BufferedReader? = null
    private val supported = HashSet<String>()
    @Volatile var ready = false
    @Volatile var lastEval = 0

    fun executable(): File? {
        val nd = File(ctx.applicationInfo.nativeLibraryDir, "libstockfish.so")
        if (nd.exists() && nd.canExecute()) return nd
        val dir = File(ctx.filesDir, "engines/${info.id}")
        val named = info.binaryName.takeIf { it.isNotEmpty() }?.let { File(dir, it) }
        if (named != null && named.exists() && named.canExecute()) return named
        return dir.listFiles()?.filter { it.isFile && it.canExecute() }?.maxByOrNull { it.length() }
    }

    fun start(): Boolean {
        val exe = executable() ?: return false
        return try {
            val p = ProcessBuilder(exe.absolutePath).redirectErrorStream(true).start()
            proc = p
            writer = OutputStreamWriter(p.outputStream)
            reader = BufferedReader(InputStreamReader(p.inputStream))
            send("uci"); readOptions()
            if (hasOpt("UCI_LimitStrength")) { send("setoption name UCI_LimitStrength value true"); send("setoption name UCI_Elo value 3000") }
            if (hasOpt("Skill Level")) send("setoption name Skill Level value 20")
            if (hasOpt("MultiPV")) send("setoption name MultiPV value 3")
            if (hasOpt("Threads")) send("setoption name Threads value 2")
            if (hasOpt("Hash")) send("setoption name Hash value 128")
            val big = File(ctx.filesDir, "nn-main.nnue")
            val small = File(ctx.filesDir, "nn-small.nnue")
            if (hasOpt("EvalFile") && big.exists()) send("setoption name EvalFile value ${big.absolutePath}")
            if (hasOpt("EvalFileSmall") && small.exists()) send("setoption name EvalFileSmall value ${small.absolutePath}")
            send("isready"); waitFor("readyok", 8000)
            ready = true; true
        } catch (_: Exception) { stop(); false }
    }

    private fun readOptions() {
        try {
            while (true) {
                val line = reader?.readLine() ?: break
                if (line.startsWith("option name ")) supported.add(line.substringAfter("option name ").substringBefore(" type "))
                if (line.trim() == "uciok") break
            }
        } catch (_: Exception) {}
    }
    private fun hasOpt(name: String) = supported.contains(name)
    private fun send(s: String) { val w = writer ?: return; w.write(s); w.write("\n"); w.flush() }
    private fun waitFor(token: String, ms: Long): Boolean {
        val r = reader ?: return false
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (r.ready()) { if (r.readLine()?.trim() == token) return true } else Thread.sleep(20)
        }
        return false
    }

    fun analyze(fen: String, depth: Int, elo: Int, multiPv: Int): List<Pair<String, Int>> {
        if (!ready) return emptyList()
        if (hasOpt("UCI_LimitStrength")) send("setoption name UCI_Elo value $elo")
        if (hasOpt("MultiPV")) send("setoption name MultiPV value $multiPv")
        send("position fen $fen"); send("go depth $depth")
        val r = reader ?: return emptyList()
        val pvs = sortedMapOf<Int, Pair<String, Int>>()
        val end = System.currentTimeMillis() + 20000
        while (System.currentTimeMillis() < end) {
            if (!r.ready()) { Thread.sleep(20); continue }
            val line = r.readLine() ?: break
            if (line.contains(" multipv ") && line.contains(" pv ")) {
                try {
                    val mp = line.substringAfter(" multipv ").substringBefore(" ").toInt()
                    val scorePart = line.substringAfter(" score ").substringBefore(" pv ")
                    val cp = when {
                        scorePart.startsWith("cp ") -> scorePart.split(" ")[1].toInt()
                        scorePart.startsWith("mate ") -> 10000 * (if (scorePart.contains("-")) -1 else 1)
                        else -> 0
                    }
                    val mv = line.substringAfter(" pv ").substringBefore(" ")
                    if (mv.length >= 4) pvs[mp] = Pair(mv, cp)
                } catch (_: Exception) {}
            }
            if (line.startsWith("bestmove")) {
                val bm = line.split(" ").getOrNull(1)
                if (pvs.isEmpty() && bm != null && bm != "(none)") pvs[1] = Pair(bm, 0)
                break
            }
        }
        val res = pvs.entries.sortedBy { it.key }.map { it.value }.take(multiPv)
        if (res.isNotEmpty()) lastEval = res[0].second
        return res
    }

    fun stop() {
        ready = false
        try { send("quit") } catch (_: Exception) {}
        try { writer?.close() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { proc?.destroy() } catch (_: Exception) {}
        proc = null; writer = null; reader = null
    }
}

object EngineManager {
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile var active: EngineInfo? = null
    @Volatile private var engine: UciEngine? = null
    @Volatile var lastEval = 0
    @Volatile var lastLines: List<Pair<String, Int>> = emptyList()
    private var ctx: Context? = null

    fun init(c: Context) { ctx = c.applicationContext; ensureNnue(c) }

    fun setActive(info: EngineInfo, onDone: (Boolean) -> Unit = {}) {
        exec.execute {
            engine?.stop()
            val e = UciEngine(ctx!!, info)
            val ok = e.start()
            engine = if (ok) e else null
            if (ok) active = info
            main.post { onDone(ok) }
        }
    }

    fun analyze(fen: String, depth: Int, elo: Int, multiPv: Int, cb: (List<Pair<String, Int>>) -> Unit) {
        // 1) جرب السحابة أولاً (Lichess Cloud Eval)
        exec.execute {
            val cloud = CloudEval.fetch(fen, multiPv)
            if (cloud != null && cloud.pvs.isNotEmpty()) {
                lastLines = cloud.pvs
                lastEval = cloud.pvs[0].second
                main.post { cb(cloud.pvs) }
                return@execute
            }
            // 2) لا يوجد إنترنت: استخدم Stockfish 19 المدمج
            val e = engine
            if (e == null) { main.post { cb(emptyList()) }; return@execute }
            val res = e.analyze(fen, depth, elo, multiPv)
            lastLines = res
            if (res.isNotEmpty()) lastEval = res[0].second
            main.post { cb(res) }
        }
    }

    fun downloadBigNnue(done: (Boolean) -> Unit) {
        exec.execute {
            val ok = try {
                val dst = File(ctx!!.filesDir, "nn-main.nnue")
                if (dst.exists() && dst.length() > 50_000_000L) true
                else {
                    val url = URL("https://tests.stockfishchess.org/api/nn/nn-c288c895ea92.nnue")
                    val c = url.openConnection() as HttpURLConnection
                    c.connectTimeout = 15000; c.readTimeout = 60000
                    c.instanceFollowRedirects = true
                    c.inputStream.use { i -> dst.outputStream().use { o ->
                        val buf = ByteArray(1 shl 16); var n: Int
                        while (i.read(buf).also { n = it } > 0) o.write(buf, 0, n)
                    } }
                    dst.length() > 50_000_000L
                }
            } catch (_: Exception) { false }
            main.post { done(ok) }
        }
    }

    fun downloadEngine(info: EngineInfo, progress: (Int) -> Unit, done: (Boolean) -> Unit) {
        if (info.url.isEmpty()) {
            setActive(info) { ok -> done(ok) }
            return
        }
        exec.execute {
            val ok = try {
                val dir = File(ctx!!.filesDir, "engines/${info.id}").apply { mkdirs() }
                val dst = File(dir, info.binaryName.ifEmpty { "engine" })
                val c = URL(info.url).openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 60000
                c.instanceFollowRedirects = true
                c.inputStream.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
                dst.setExecutable(true)
                true
            } catch (_: Exception) { false }
            main.post { done(ok) }
        }
    }
}
