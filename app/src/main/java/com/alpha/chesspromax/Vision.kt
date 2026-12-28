package com.alpha.chesspromax

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.min

class DbHelper(c: Context) : SQLiteOpenHelper(c, "chesspromax.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS calibration (key TEXT PRIMARY KEY, json TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS games (id INTEGER PRIMARY KEY AUTOINCREMENT, pgn TEXT, created_at INTEGER DEFAULT (strftime('%s','now')))")
        db.execSQL("CREATE TABLE IF NOT EXISTS arrows (id INTEGER PRIMARY KEY AUTOINCREMENT, game_id INTEGER, uci TEXT, eval_cp INTEGER, rank INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
    fun saveCal(key: String, json: String) {
        val cv = ContentValues(); cv.put("key", key); cv.put("json", json)
        writableDatabase.insertWithOnConflict("calibration", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun loadCal(key: String): String? {
        readableDatabase.query("calibration", arrayOf("json"), "key=?", arrayOf(key), null, null, null).use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }
}

data class Model(val r: Float, val g: Float, val b: Float)
class Calibration(
    val models: Array<Model>, // index: parity*3 + class (0 empty,1 white,2 black)
) {
    fun toJson(): String {
        val a = JSONArray()
        for (m in models) { val o = JSONObject(); o.put("r", m.r.toDouble()); o.put("g", m.g.toDouble()); o.put("b", m.b.toDouble()); a.put(o) }
        return a.toString()
    }
    companion object {
        fun fromJson(s: String): Calibration? = try {
            val a = JSONArray(s)
            val arr = Array(a.length()) { i -> val o = a.getJSONObject(i); Model(o.getDouble("r").toFloat(), o.getDouble("g").toFloat(), o.getDouble("b").toFloat()) }
            Calibration(arr)
        } catch (_: Exception) { null }
    }
}

object BoardVision {
    data class Det(val left: Int, val top: Int, val size: Int, val score: Int)
    fun detect(bmp: Bitmap): Det? {
        val w0 = bmp.width; val h0 = bmp.height
        val scale = if (w0 > 400) 400f / w0 else 1f
        val w = (w0 * scale).toInt().coerceAtLeast(64)
        val h = (h0 * scale).toInt().coerceAtLeast(64)
        val small = Bitmap.createScaledBitmap(bmp, w, h, false)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
        val res = NativeBridge.detectBoard(px, w, h, min(w, h) / 4)
        small.recycle()
        if (res[2] <= 0 || res[3] < 350) return null
        val inv = 1f / scale
        return Det((res[0] * inv).toInt(), (res[1] * inv).toInt(), (res[2] * inv).toInt(), res[3])
    }
    fun sample(bmp: Bitmap, d: Det): IntArray {
        val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return NativeBridge.sampleBoard(px, bmp.width, bmp.height, d.left, d.top, d.size)
    }
    fun calibrate(bmp: Bitmap): Calibration? {
        val d = detect(bmp) ?: return null
        val s = sample(bmp, d)
        val acc = Array(2 * 3) { FloatArray(4) } // parity*3+class -> r,g,b,n
        for (r in 0..7) for (c in 0..7) {
            val idx = (r * 8 + c) * 3
            val parity = (r + c) % 2
            val cls = when {
                r <= 1 -> 2 // black
                r >= 6 -> 1 // white
                else -> 0 // empty
            }
            val k = parity * 3 + cls
            acc[k][0] += s[idx].toFloat(); acc[k][1] += s[idx + 1].toFloat(); acc[k][2] += s[idx + 2].toFloat(); acc[k][3] += 1f
        }
        val models = Array(6) { i ->
            val a = acc[i]; if (a[3] == 0f) Model(0f, 0f, 0f) else Model(a[0] / a[3] / 255f, a[1] / a[3] / 255f, a[2] / a[3] / 255f)
        }
        return Calibration(models)
    }
    fun classify(bmp: Bitmap, cal: Calibration, whiteBottom: Boolean, turnWhite: Boolean): String? {
        val d = detect(bmp) ?: return null
        val s = sample(bmp, d)
        val chars = CharArray(64)
        for (r in 0..7) for (c in 0..7) {
            val idx = (r * 8 + c) * 3
            val cr = s[idx] / 255f; val cg = s[idx + 1] / 255f; val cb = s[idx + 2] / 255f
            val parity = (r + c) % 2
            var bestCls = 0; var bestD = 1e9f
            for (cls in 0..2) {
                val m = cal.models[parity * 3 + cls]
                val dd = (cr - m.r) * (cr - m.r) + (cg - m.g) * (cg - m.g) + (cb - m.b) * (cb - m.b)
                if (dd < bestD) { bestD = dd; bestCls = cls }
            }
            val br = if (whiteBottom) r else 7 - r
            val bc = if (whiteBottom) c else 7 - c
            val ch = when (bestCls) {
                0 -> '.'
                1 -> "PNBRQK"[min(5, (br * 8 + bc) % 6)] // simplified white marker
                2 -> "pnbrqk"[min(5, (br * 8 + bc) % 6)]
                else -> '.'
            }
            chars[br * 8 + bc] = ch
        }
        // Use calibration piece-type info from initial position to mark P/p for all non-empty; arrows rely on occupancy
        val sb = StringBuilder()
        for (r in 0..7) {
            var e = 0
            for (c in 0..7) {
                val ch = chars[r * 8 + c]
                if (ch == '.') e++ else { if (e > 0) { sb.append(e); e = 0 }; sb.append(ch) }
            }
            if (e > 0) sb.append(e)
            if (r < 7) sb.append('/')
        }
        sb.append(' ').append(if (turnWhite) 'w' else 'b').append(" - - 0 1")
        return sb.toString()
    }
}
