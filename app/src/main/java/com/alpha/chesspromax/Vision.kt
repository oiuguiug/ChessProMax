package com.alpha.chesspromax

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

class DbHelper(c: Context) : SQLiteOpenHelper(c, "chesspromax.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS calibration (key TEXT PRIMARY KEY, json TEXT)")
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

object BoardVision {
    data class Det(val left: Int, val top: Int, val size: Int, val score: Int)

    fun detect(bmp: Bitmap): Det? {
        val w0 = bmp.width; val h0 = bmp.height
        val scale = if (w0 > 480) 480f / w0 else 1f
        val w = (w0 * scale).toInt().coerceAtLeast(64)
        val h = (h0 * scale).toInt().coerceAtLeast(64)
        val small = Bitmap.createScaledBitmap(bmp, w, h, false)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
        val res = try { NativeBridge.detectBoard(px, w, h, min(w, h) / 4) } catch (_: Throwable) { intArrayOf(0,0,0,0,0) }
        small.recycle()
        if (res[2] <= 0 || res[3] < 220) return null
        val inv = 1f / scale
        val l = (res[0] * inv).toInt().coerceIn(0, w0 - 8)
        val t = (res[1] * inv).toInt().coerceIn(0, h0 - 8)
        val s = (res[2] * inv).toInt().coerceAtMost(min(w0 - l, h0 - t))
        if (s < 64) return null
        return Det(l, t, s, res[3])
    }

    fun sample(bmp: Bitmap, d: Det): IntArray {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return try { NativeBridge.sampleBoard(px, bmp.width, bmp.height, d.left, d.top, d.size) } catch (_: Throwable) { IntArray(192) }
    }

    // معايرة من الوضعية الابتدائية: 0 فراغ، 1 أبيض، 2 أسود
    fun buildCalibration(bmp: Bitmap, d: Det): FloatArray? {
        val s = sample(bmp, d)
        val acc = Array(6) { FloatArray(4) } // parity*3+cls -> r,g,b,n
        for (r in 0..7) for (c in 0..7) {
            val i = (r * 8 + c) * 3
            val parity = (r + c) % 2
            val cls = when { r <= 1 -> 2; r >= 6 -> 1; else -> 0 }
            val k = parity * 3 + cls
            acc[k][0] += s[i].toFloat(); acc[k][1] += s[i + 1].toFloat(); acc[k][2] += s[i + 2].toFloat(); acc[k][3] += 1f
        }
        val out = FloatArray(18)
        var valid = 0
        for (k in 0 until 6) {
            if (acc[k][3] > 0f) {
                out[k*3] = acc[k][0] / acc[k][3] / 255f
                out[k*3+1] = acc[k][1] / acc[k][3] / 255f
                out[k*3+2] = acc[k][2] / acc[k][3] / 255f
                valid++
            } else {
                out[k*3] = -1f
            }
        }
        if (valid < 4) return null
        return out
    }

    // يحوّل عينات الرقعة إلى 64 حالة (0/1/2) حسب أقرب نموذج معايرة
    fun classify(bmp: Bitmap, d: Det, cal: FloatArray): IntArray? {
        val s = sample(bmp, d)
        val out = IntArray(64)
        var occupied = 0
        for (r in 0..7) for (c in 0..7) {
            val i = (r * 8 + c) * 3
            val cr = s[i] / 255f; val cg = s[i + 1] / 255f; val cb = s[i + 2] / 255f
            val parity = (r + c) % 2
            var bestCls = 0; var bestDist = 1e9f
            for (cls in 0..2) {
                val k = parity * 3 + cls
                val mr = cal[k*3]; if (mr < 0f) continue
                val mg = cal[k*3+1]; val mb = cal[k*3+2]
                val dd = (cr-mr)*(cr-mr) + (cg-mg)*(cg-mg) + (cb-mb)*(cb-mb)
                if (dd < bestDist) { bestDist = dd; bestCls = cls }
            }
            out[r * 8 + c] = bestCls
            if (bestCls != 0) occupied++
        }
        if (occupied < 6) return null
        return out
    }

    fun rectF(d: Det) = RectF(d.left.toFloat(), d.top.toFloat(), (d.left + d.size).toFloat(), (d.top + d.size).toFloat())
}
