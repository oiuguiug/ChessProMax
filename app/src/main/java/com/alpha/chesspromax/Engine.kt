package com.alpha.chesspromax

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

data class EngineInfo(
    val id: String, val name: String, val author: String, val free: Boolean,
    val sizeMB: Int, val url: String, val sha256: String,
    val nnueUrl: String = "", val nnueName: String = "", val binaryName: String = ""
)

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
            out.add(EngineInfo("stockfish19", "Stockfish 19", "Stockfish", true, 5, "", "", "", "", "stockfish"))
            out.add(EngineInfo("rodent4", "Rodent IV", "Pawel Koziol", true, 4, "", ""))
            out.add(EngineInfo("patricia", "Patricia 5.1", "Adam Kulju", true, 5, "", ""))
            out.add(EngineInfo("maia", "Maia", "CSS Lab", true, 25, "", ""))
            out.add(EngineInfo("plentychess", "PlentyChess", "Yoshie", false, 32, "", ""))
            out.add(EngineInfo("alexandria", "Alexandria", "PGG106", false, 21, "", ""))
            out.add(EngineInfo("stormphrax", "Stormphrax", "Ciekce", false, 37, "", ""))
            out.add(EngineInfo("berserk", "Berserk", "Jay Honnold", false, 19, "", ""))
            out.add(EngineInfo("caissa", "Caissa", "Witek902", false, 45, "", ""))
            out.add(EngineInfo("halogen", "Halogen", "Kieren", false, 10, "", ""))
            out.add(EngineInfo("clover", "Clover", "Luca Metehau", false, 8, "", ""))
            out.add(EngineInfo("rubichess", "RubiChess", "Andreas Matthies", false, 22, "", ""))
            out.add(EngineInfo("koivisto", "Koivisto", "Lars Aur", false, 9, "", ""))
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
    @Volatile var lastDepth = 0
    @Volatile var lastPv = ""

    fun executable(): File? {
        if (info.id == "stockfish19") {
            val nd = File(ctx.applicationInfo.nativeLibraryDir, "libstockfish.so")
            if (nd.exists() && nd.canExecute()) return nd
        }
        val dir = File(ctx.filesDir, "engines/${info.id}")
        val named = info.binaryName.takeIf { it.isNotEmpty() }?.let { File(dir, it) }
        if (named != null && named.exists() && named.canExecute()) return named
        val list = dir.listFiles()?.filter { it.isFile && it.canExecute() } ?: emptyList()
        return list.maxByOrNull { it.length() }
    }

    fun start(): Boolean {
        val exe = executable() ?: return false
        val goProxy = File(ctx.applicationInfo.nativeLibraryDir, "libgouci.so")
        val useProxy = goProxy.exists() && info.id != "maia"
        val cmd = ArrayList<String>()
        if (useProxy) { cmd.add(goProxy.absolutePath); cmd.add(exe.absolutePath) } else cmd.add(exe.absolutePath)
        if (info.id == "maia") {
            val w = File(ctx.filesDir, "engines/${info.id}/weights.pb.gz")
            if (w.exists()) { cmd.add("--weights"); cmd.add(w.absolutePath) }
        }
        return try {
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            val p = pb.start()
            proc = p
            writer = OutputStreamWriter(p.outputStream)
            reader = BufferedReader(InputStreamReader(p.inputStream))
            send("uci")
            waitFor("uciok", 5000)
            parseOptions()
            if (hasOpt("UCI_LimitStrength")) { send("setoption name UCI_LimitStrength value true"); send("setoption name UCI_Elo value 2500") }
            if (hasOpt("Skill Level")) send("setoption name Skill Level value 20")
            if (hasOpt("MultiPV")) send("setoption name MultiPV value 3")
            if (hasOpt("Threads")) send("setoption name Threads value 2")
            if (hasOpt("Hash")) send("setoption name Hash value 128")
            if (hasOpt("EvalFileSmall")) {
                val f = File(ctx.filesDir, "nn-small.nnue")
                if (f.exists()) send("setoption name EvalFileSmall value ${f.absolutePath}")
            }
            if (hasOpt("EvalFile")) {
                val f = File(ctx.filesDir, "nn-main.nnue")
                if (f.exists()) send("setoption name EvalFile value ${f.absolutePath}")
            }
            send("isready")
            waitFor("readyok", 8000)
            ready = true
            true
        } catch (_: Exception) { stop(); false }
    }

    private fun parseOptions() {
        try {
            val sb = StringBuilder()
            while (true) {
                val line = reader?.readLine() ?: break
                if (line.startsWith("option name ")) {
                    val name = line.substringAfter("option name ").substringBefore(" type ")
                    supported.add(name)
                }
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
        send("position fen $fen")
        send("go depth $depth")
        val r = reader ?: return emptyList()
        val pvs = sortedMapOf<Int, Pair<String, Int>>()
        val end = System.currentTimeMillis() + 30000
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
                    val move = line.substringAfter(" pv ").substringBefore(" ")
                    if (move.length >= 4) pvs[mp] = Pair(move, cp)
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
        try { reader?.close() }
cat > app/src/main/java/com/alpha/chesspromax/Engine.kt <<'K'
package com.alpha.chesspromax

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

data class EngineInfo(
    val id: String, val name: String, val author: String, val free: Boolean,
    val sizeMB: Int, val url: String, val sha256: String,
    val nnueUrl: String = "", val nnueName: String = "", val binaryName: String = ""
)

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
            out.add(EngineInfo("stockfish19", "Stockfish 19", "Stockfish", true, 5, "", "", "", "", "stockfish"))
            out.add(EngineInfo("rodent4", "Rodent IV", "Pawel Koziol", true, 4, "", ""))
            out.add(EngineInfo("patricia", "Patricia 5.1", "Adam Kulju", true, 5, "", ""))
            out.add(EngineInfo("maia", "Maia", "CSS Lab", true, 25, "", ""))
            out.add(EngineInfo("plentychess", "PlentyChess", "Yoshie", false, 32, "", ""))
            out.add(EngineInfo("alexandria", "Alexandria", "PGG106", false, 21, "", ""))
            out.add(EngineInfo("stormphrax", "Stormphrax", "Ciekce", false, 37, "", ""))
            out.add(EngineInfo("berserk", "Berserk", "Jay Honnold", false, 19, "", ""))
            out.add(EngineInfo("caissa", "Caissa", "Witek902", false, 45, "", ""))
            out.add(EngineInfo("halogen", "Halogen", "Kieren", false, 10, "", ""))
            out.add(EngineInfo("clover", "Clover", "Luca Metehau", false, 8, "", ""))
            out.add(EngineInfo("rubichess", "RubiChess", "Andreas Matthies", false, 22, "", ""))
            out.add(EngineInfo("koivisto", "Koivisto", "Lars Aur", false, 9, "", ""))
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
    @Volatile var lastDepth = 0
    @Volatile var lastPv = ""

    fun executable(): File? {
        if (info.id == "stockfish19") {
            val nd = File(ctx.applicationInfo.nativeLibraryDir, "libstockfish.so")
            if (nd.exists() && nd.canExecute()) return nd
        }
        val dir = File(ctx.filesDir, "engines/${info.id}")
        val named = info.binaryName.takeIf { it.isNotEmpty() }?.let { File(dir, it) }
        if (named != null && named.exists() && named.canExecute()) return named
        val list = dir.listFiles()?.filter { it.isFile && it.canExecute() } ?: emptyList()
        return list.maxByOrNull { it.length() }
    }

    fun start(): Boolean {
        val exe = executable() ?: return false
        val goProxy = File(ctx.applicationInfo.nativeLibraryDir, "libgouci.so")
        val useProxy = goProxy.exists() && info.id != "maia"
        val cmd = ArrayList<String>()
        if (useProxy) { cmd.add(goProxy.absolutePath); cmd.add(exe.absolutePath) } else cmd.add(exe.absolutePath)
        if (info.id == "maia") {
            val w = File(ctx.filesDir, "engines/${info.id}/weights.pb.gz")
            if (w.exists()) { cmd.add("--weights"); cmd.add(w.absolutePath) }
        }
        return try {
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            val p = pb.start()
            proc = p
            writer = OutputStreamWriter(p.outputStream)
            reader = BufferedReader(InputStreamReader(p.inputStream))
            send("uci")
            waitFor("uciok", 5000)
            parseOptions()
            if (hasOpt("UCI_LimitStrength")) { send("setoption name UCI_LimitStrength value true"); send("setoption name UCI_Elo value 2500") }
            if (hasOpt("Skill Level")) send("setoption name Skill Level value 20")
            if (hasOpt("MultiPV")) send("setoption name MultiPV value 3")
            if (hasOpt("Threads")) send("setoption name Threads value 2")
            if (hasOpt("Hash")) send("setoption name Hash value 128")
            if (hasOpt("EvalFileSmall")) {
                val f = File(ctx.filesDir, "nn-small.nnue")
                if (f.exists()) send("setoption name EvalFileSmall value ${f.absolutePath}")
            }
            if (hasOpt("EvalFile")) {
                val f = File(ctx.filesDir, "nn-main.nnue")
                if (f.exists()) send("setoption name EvalFile value ${f.absolutePath}")
            }
            send("isready")
            waitFor("readyok", 8000)
            ready = true
            true
        } catch (_: Exception) { stop(); false }
    }

    private fun parseOptions() {
        try {
            val sb = StringBuilder()
            while (true) {
                val line = reader?.readLine() ?: break
                if (line.startsWith("option name ")) {
                    val name = line.substringAfter("option name ").substringBefore(" type ")
                    supported.add(name)
                }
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
        send("position fen $fen")
        send("go depth $depth")
        val r = reader ?: return emptyList()
        val pvs = sortedMapOf<Int, Pair<String, Int>>()
        val end = System.currentTimeMillis() + 30000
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
                    val move = line.substringAfter(" pv ").substringBefore(" ")
                    if (move.length >= 4) pvs[mp] = Pair(move, cp)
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
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile var active: EngineInfo? = null
    @Volatile private var engine: UciEngine? = null
    @Volatile var lastEval = 0
    @Volatile var lastLines: List<Pair<String, Int>> = emptyList()
    private var ctx: Context? = null

    fun init(c: Context) { ctx = c.applicationContext }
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
        val e = engine ?: run { cb(emptyList()); return }
        exec.execute {
            val res = e.analyze(fen, depth, elo, multiPv)
            lastLines = res
            if (res.isNotEmpty()) lastEval = res[0].second
            main.post { cb(res) }
        }
    }
    fun downloadEngine(info: EngineInfo, progress: (Int) -> Unit, done: (Boolean) -> Unit) {
        exec.execute {
            val c = ctx!!
            val dir = File(c.filesDir, "engines/${info.id}").apply { mkdirs() }
            val zip = File(dir, "engine.zip")
            val ok = try {
                download(info.url, zip) { progress(it) }
                if (info.sha256.isNotEmpty()) {
                    val hex = NativeBridge.sha256Hex(zip.readBytes())
                    if (!hex.equals(info.sha256, true)) throw IOException("sha mismatch")
                }
                unzip(zip, dir)
                zip.delete()
                dir.listFiles()?.forEach { if (it.isFile) it.setExecutable(true) }
                if (info.nnueUrl.isNotEmpty()) {
                    val nn = File(dir, info.nnueName.ifEmpty { "nn.nnue" })
                    download(info.nnueUrl, nn) {}
                    nn.setReadable(true)
                }
                true
            } catch (_: Exception) { false }
            main.post { done(ok) }
        }
    }
    fun downloadNNUEMain(cb: (Boolean) -> Unit) {
        exec.execute {
            val c = ctx!!
            val ok = try {
                download("https://github.com/official-stockfish/networks/raw/master/nn-c288c895ea92.nnue",
                    File(c.filesDir, "nn-main.nnue")) {}
                true
            } catch (_: Exception) { false }
            main.post { cb(ok) }
        }
    }
    private fun download(url: String, out: File, progress: (Int) -> Unit) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        conn.inputStream.use { i -> out.outputStream().use { o ->
            val buf = ByteArray(64 * 1024); var total = 0; var n: Int
            while (i.read(buf).also { n = it } > 0) { o.write(buf, 0, n); total += n; if (total % (512 * 1024) < 65536) progress(total) }
        } }
    }
    private fun unzip(zip: File, dir: File) {
        ZipInputStream(zip.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val f = File(dir, e.name)
                if (!f.canonicalPath.startsWith(dir.canonicalPath)) continue
                if (e.isDirectory) f.mkdirs() else {
                    f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) }
                }
            }
        }
    }
}
