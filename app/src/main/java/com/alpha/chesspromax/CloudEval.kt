package com.alpha.chesspromax

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object CloudEval {
    data class Res(val pvs: List<Pair<String, Int>>, val depth: Int)
    fun fetch(fen: String, multiPv: Int = 3): Res? {
        return try {
            val enc = URLEncoder.encode(fen, "UTF-8")
            val url = URL("https://lichess.org/api/cloud-eval?fen=$enc&multiPv=$multiPv")
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 4000
            c.readTimeout = 6000
            c.setRequestProperty("User-Agent", "ChessProMax/2.0")
            if (c.responseCode != 200) return null
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val o = JSONObject(body)
            val arr = o.optJSONArray("pvs") ?: return null
            val pvs = ArrayList<Pair<String, Int>>()
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                val line = p.optString("line", "")
                val moves = line.split(" ").filter { it.length >= 4 }
                if (moves.isNotEmpty()) pvs.add(Pair(moves[0], p.optInt("cp", 0)))
            }
            if (pvs.isEmpty()) null else Res(pvs.take(multiPv), o.optInt("depth", 0))
        } catch (_: Exception) { null }
    }
}
