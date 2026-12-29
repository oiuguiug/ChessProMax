package com.alpha.chesspromax

import android.content.Context
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

object LuaRules {
    private var scale = 1.0
    fun init(ctx: Context) {
        try {
            val f = File(ctx.filesDir, "rules.lua")
            if (!f.exists()) ctx.assets.open("lua/rules.lua").use { i -> f.outputStream().use { i.copyTo(it) } }
            val txt = f.readText()
            val m = Regex("return\\s+([0-9.]+)").find(txt)
            if (m != null) scale = m.groupValues[1].toDoubleOrNull() ?: 1.0
        } catch (_: Exception) {}
    }
    fun pieceValue(c: Char): Int = when (c) {
        'P' -> 10; 'N', 'B' -> 30; 'R' -> 50; 'Q' -> 90
        'p' -> -10; 'n', 'b' -> -30; 'r' -> -50; 'q' -> -90
        else -> 0
    }
    fun mustCapture(): Boolean = true
    fun evalMultiplier(): Double = scale
}

class ChessGame {
    val b = CharArray(64)
    var white = true
    val hist = ArrayList<String>()
    val san = ArrayList<String>()
    var sel = -1
    var hf = -1; var ht = -1
    var hf2 = -1; var ht2 = -1
    var hf3 = -1; var ht3 = -1
    var evalCp = 0

    init { reset() }
    fun reset() {
        val s = "rnbqkbnrpppppppp................................PPPPPPPPRNBQKBNR"
        for (i in 0..63) b[i] = s[i]
        white = true; hist.clear(); san.clear(); sel = -1
        hf = -1; ht = -1; hf2 = -1; ht2 = -1; hf3 = -1; ht3 = -1; evalCp = 0
    }
    fun pieceAt(s: Int) = b[s]
    fun isW(c: Char) = c in 'A'..'Z'
    fun isB(c: Char) = c in 'a'..'z'
    private fun inB(r: Int, c: Int) = r in 0..7 && c in 0..7
    private fun enemy(t: Char, p: Char) = if (isW(p)) isB(t) else isW(t)
    private fun ser(): String {
        val sb = StringBuilder(65)
        for (c in b) sb.append(c)
        sb.append(if (white) 'w' else 'b')
        return sb.toString()
    }
    private fun deser(s: String) {
        for (i in 0..63) b[i] = s[i]
        white = s[64] == 'w'; sel = -1; hf = -1; ht = -1; hf2 = -1; ht2 = -1; hf3 = -1; ht3 = -1
    }
    fun pushH() { hist.add(ser()) }
    fun undo(): Boolean {
        if (hist.isEmpty()) return false
        deser(hist.removeAt(hist.size - 1))
        if (san.isNotEmpty()) san.removeAt(san.size - 1)
        return true
    }
    fun moves(sq: Int): List<Int> {
        val p = b[sq]; if (p == '.') return emptyList()
        if (white && !isW(p)) return emptyList()
        if (!white && !isB(p)) return emptyList()
        val m = ArrayList<Int>(); val r = sq / 8; val c = sq % 8
        when (p.uppercaseChar()) {
            'P' -> {
                val d = if (white) -1 else 1; val sr = if (white) 6 else 1
                if (inB(r + d, c) && b[(r + d) * 8 + c] == '.') {
                    m.add((r + d) * 8 + c)
                    if (r == sr && inB(r + 2 * d, c) && b[(r + 2 * d) * 8 + c] == '.') m.add((r + 2 * d) * 8 + c)
                }
                for (dc in intArrayOf(-1, 1)) {
                    val nr = r + d; val nc = c + dc
                    if (inB(nr, nc)) { val t = b[nr * 8 + nc]; if (t != '.' && enemy(t, p)) m.add(nr * 8 + nc) }
                }
            }
            'N' -> {
                val js = arrayOf(intArrayOf(-2,-1),intArrayOf(-2,1),intArrayOf(-1,-2),intArrayOf(-1,2),intArrayOf(1,-2),intArrayOf(1,2),intArrayOf(2,-1),intArrayOf(2,1))
                for (j in js) {
                    val nr = r + j[0]; val nc = c + j[1]
                    if (inB(nr, nc)) {
                        val t = b[nr * 8 + nc]
                        if (t == '.' || enemy(t, p)) m.add(nr * 8 + nc)
                    }
                }
            }
            'B' -> slide(r, c, p, m, intArrayOf(-1,-1,-1,1,1,-1,1,1))
            'R' -> slide(r, c, p, m, intArrayOf(-1,0,1,0,0,-1,0,1))
            'Q' -> slide(r, c, p, m, intArrayOf(-1,-1,-1,1,1,-1,1,1,-1,0,1,0,0,-1,0,1))
            'K' -> for (dr in -1..1) for (dc in -1..1) {
                if (dr == 0 && dc == 0) continue
                val nr = r + dr; val nc = c + dc
                if (inB(nr, nc)) {
                    val t = b[nr * 8 + nc]
                    if (t == '.' || enemy(t, p)) m.add(nr * 8 + nc)
                }
            }
        }
        return m
    }
    private fun slide(r: Int, c: Int, p: Char, m: MutableList<Int>, d: IntArray) {
        var i = 0
        while (i < d.size) {
            val dr = d[i]; val dc = d[i + 1]; var nr = r + dr; var nc = c + dc
            while (inB(nr, nc)) {
                val idx = nr * 8 + nc; val t = b[idx]
                if (t == '.') m.add(idx) else { if (enemy(t, p)) m.add(idx); break }
                nr += dr; nc += dc
            }
            i += 2
        }
    }
    fun sqName(s: Int) = "${'a' + (s % 8)}${8 - s / 8}"
    fun uci(u: String): Pair<Int, Int>? {
        if (u.length < 4) return null
        val fc = u[0] - 'a'; val fr = 8 - (u[1] - '0'); val tc = u[2] - 'a'; val tr = 8 - (u[3] - '0')
        if (!inB(fr, fc) || !inB(tr, tc)) return null
        return Pair(fr * 8 + fc, tr * 8 + tc)
    }
    fun move(f: Int, t: Int): Boolean {
        if (t !in moves(f)) return false
        pushH()
        val p = b[f]; val cap = b[t]
        val glyph = when (p.uppercaseChar()) { 'N'->"♘"; 'B'->"♗"; 'R'->"♖"; 'Q'->"♕"; 'K'->"♔"; else->"" }
        san.add(if (p.uppercaseChar() == 'P' && cap != '.') "${'a' + (f % 8)}x${sqName(t)}" else "$glyph${sqName(t)}")
        b[t] = p; b[f] = '.'
        if (p == 'P' && t / 8 == 0) b[t] = 'Q'
        if (p == 'p' && t / 8 == 7) b[t] = 'q'
        white = !white; sel = -1; hf = -1; ht = -1; hf2 = -1; ht2 = -1; hf3 = -1; ht3 = -1
        return true
    }
    fun fen(): String {
        val sb = StringBuilder()
        for (r in 0..7) {
            var e = 0
            for (c in 0..7) {
                val p = b[r * 8 + c]
                if (p == '.') e++ else { if (e > 0) { sb.append(e); e = 0 }; sb.append(p) }
            }
            if (e > 0) sb.append(e)
            if (r < 7) sb.append('/')
        }
        sb.append(' ').append(if (white) 'w' else 'b').append(" - - 0 1")
        return sb.toString()
    }
    fun setMultiHints(moves: List<String>) {
        hf = -1; ht = -1; hf2 = -1; ht2 = -1; hf3 = -1; ht3 = -1
        if (moves.size > 0) uci(moves[0])?.let { hf = it.first; ht = it.second }
        if (moves.size > 1) uci(moves[1])?.let { hf2 = it.first; ht2 = it.second }
        if (moves.size > 2) uci(moves[2])?.let { hf3 = it.first; ht3 = it.second }
    }
    fun best(): Pair<Int, Int>? {
        val all = ArrayList<Pair<Int, Int>>()
        for (sq in 0..63) {
            val p = b[sq]; if (p == '.') continue
            if (white && !isW(p)) continue
            if (!white && !isB(p)) continue
            for (t in moves(sq)) all.add(Pair(sq, t))
        }
        if (all.isEmpty()) return null
        all.sortByDescending { val tg = b[it.second]; when (tg.uppercaseChar()) { 'Q'->90; 'R'->50; 'B','N'->30; 'P'->10; else->0 } }
        return all[0]
    }
    fun evalEngines(): Int {
        val f = fen()
        var s = NativeBridge.evalBoardLocal(f)
        try { s = (s + NativeBridge.rustEval(f)) / 2 } catch (_: Throwable) {}
        evalCp = (s * LuaRules.evalMultiplier()).toInt()
        return evalCp
    }
}

fun ChessGame.fromFen(fen: String) {
    val rows = fen.trim().split(" ")[0].split("/")
    var idx = 0
    for (r in 0..7) {
        var c = 0
        for (ch in rows[r]) {
            if (ch.isDigit()) {
                val n = ch - '0'
                for (i in 0 until n) if (idx < 64) b[idx++] = '.'
                c += n
            } else {
                if (idx < 64) b[idx++] = ch
                c++
            }
        }
        while (c < 8 && idx < 64) { b[idx++] = '.'; c++ }
    }
    white = fen.contains(" w")
    sel = -1; hf = -1; ht = -1; hf2 = -1; ht2 = -1; hf3 = -1; ht3 = -1
}

fun ChessGame.applyScreenStates(prev: IntArray, cur: IntArray): Pair<Int, Int>? {
    val changed = ArrayList<Int>()
    for (i in 0 until 64) if (prev[i] != cur[i]) changed.add(i)
    if (changed.size < 2) return null
    fun tryDir(): Pair<Int, Int>? {
        for (a in changed) {
            if (prev[a] == 0) continue
            if (cur[a] != 0 && cur[a] == prev[a]) continue
            for (b in changed) {
                if (a == b) continue
                if (cur[b] == 0) continue
                if (moves(a).contains(b)) {
                    if (move(a, b)) return Pair(a, b)
                }
            }
        }
        return null
    }
    val first = tryDir()
    if (first != null) return first
    white = !white
    val second = tryDir()
    if (second != null) return second
    white = !white
    return null
}
class CheckersGame {
    val b = CharArray(64)
    var red = true
    var sel = -1
    var must = -1
    var hf = -1; var ht = -1
    init { reset() }
    fun reset() {
        for (i in 0..63) b[i] = '.'
        for (r in 0..2) for (c in 0..7) if ((r + c) % 2 == 1) b[r * 8 + c] = 'r'
        for (r in 5..7) for (c in 0..7) if ((r + c) % 2 == 1) b[r * 8 + c] = 'b'
        red = true; sel = -1; must = -1; hf = -1; ht = -1; computeMust()
    }
    fun pieceAt(s: Int) = b[s]
    fun isRed(p: Char) = p == 'r' || p == 'R'
    fun isBlack(p: Char) = p == 'b' || p == 'B'
    fun isKing(p: Char) = p == 'R' || p == 'B'
    private fun inB(r: Int, c: Int) = r in 0..7 && c in 0..7
    private fun enemy(p: Char, q: Char) = if (isRed(p)) isBlack(q) else isRed(q)
    private fun dirs(p: Char): List<Pair<Int, Int>> {
        val res = ArrayList<Pair<Int, Int>>()
        if (isRed(p)) {
            res.add(Pair(-1, -1)); res.add(Pair(-1, 1))
            if (isKing(p)) { res.add(Pair(1, -1)); res.add(Pair(1, 1)) }
        } else {
            res.add(Pair(1, -1)); res.add(Pair(1, 1))
            if (isKing(p)) { res.add(Pair(-1, -1)); res.add(Pair(-1, 1)) }
        }
        return res
    }
    fun moves(sq: Int): List<Int> {
        val p = b[sq]; if (p == '.') return emptyList()
        if (red && !isRed(p)) return emptyList()
        if (!red && !isBlack(p)) return emptyList()
        if (LuaRules.mustCapture() && must != -1 && must != sq) return emptyList()
        val m = ArrayList<Int>(); val r = sq / 8; val c = sq % 8; var jump = false
        for ((dr, dc) in dirs(p)) {
            val nr = r + dr; val nc = c + dc; if (!inB(nr, nc)) continue
            val mid = nr * 8 + nc; val mr = r + 2 * dr; val mc = c + 2 * dc
            if (inB(mr, mc)) {
                val d = mr * 8 + mc
                if (b[mid] != '.' && enemy(p, b[mid]) && b[d] == '.') { m.add(d); jump = true }
            }
        }
        if (!jump) for ((dr, dc) in dirs(p)) {
            val nr = r + dr; val nc = c + dc
            if (inB(nr, nc) && b[nr * 8 + nc] == '.') m.add(nr * 8 + nc)
        }
        return m
    }
    fun computeMust() {
        must = -1
        for (sq in 0..63) {
            val p = b[sq]; if (p == '.') continue
            if (red && !isRed(p)) continue
            if (!red && !isBlack(p)) continue
            val r = sq / 8; val c = sq % 8
            for ((dr, dc) in dirs(p)) {
                val nr = r + dr; val nc = c + dc; if (!inB(nr, nc)) continue
                val mid = nr * 8 + nc; val mr = r + 2 * dr; val mc = c + 2 * dc
                if (inB(mr, mc) && b[mid] != '.' && enemy(p, b[mid]) && b[mr * 8 + mc] == '.') { must = sq; return }
            }
        }
    }
    fun apply(f: Int, t: Int): Boolean {
        if (t !in moves(f)) return false
        val p = b[f]; val fr = f / 8; val fc = f % 8; val tr = t / 8; val tc = t % 8
        val jump = abs(tr - fr) == 2 && abs(tc - fc) == 2
        if (jump) b[(fr + (tr - fr) / 2) * 8 + (fc + (tc - fc) / 2)] = '.'
        b[t] = p; b[f] = '.'
        if (p == 'r' && tr == 7) b[t] = 'R'
        if (p == 'b' && tr == 0) b[t] = 'B'
        var further = false
        if (jump) {
            val r = t / 8; val c = t % 8
            for ((dr, dc) in dirs(b[t])) {
                val nr = r + dr; val nc = c + dc; if (!inB(nr, nc)) continue
                val mid = nr * 8 + nc; val mr = r + 2 * dr; val mc = c + 2 * dc
                if (inB(mr, mc) && b[mid] != '.' && enemy(b[t], b[mid]) && b[mr * 8 + mc] == '.') { further = true; break }
            }
        }
        if (further) { sel = t; must = t } else { red = !red; sel = -1; hf = -1; ht = -1; computeMust() }
        return true
    }
    fun best(): Pair<Int, Int>? {
        val all = ArrayList<Pair<Int, Int>>()
        for (sq in 0..63) {
            val p = b[sq]; if (p == '.') continue
            if (red && !isRed(p)) continue
            if (!red && !isBlack(p)) continue
            for (t in moves(sq)) all.add(Pair(sq, t))
        }
        if (all.isEmpty()) return null
        return all.maxByOrNull { val (f, t) = it; if (abs(t / 8 - f / 8) == 2) 100 else LuaRules.pieceValue(b[f]) }
    }
}
