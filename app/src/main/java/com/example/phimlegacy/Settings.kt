package com.example.phimlegacy

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

object Settings {
    const val DEFAULT_API = "https://phim.nguonc.com/api"
    const val DEFAULT_M3U = "https://raw.githubusercontent.com/khanh71/All-In-One-IPTV/main/http-iptv.m3u"

    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.applicationContext.getSharedPreferences("phimlegacy", Context.MODE_PRIVATE)
    }

    var apiBase: String
        get() {
            val v = sp.getString("apiBase", null)?.trim().orEmpty()
            return if (v.isEmpty()) DEFAULT_API else v
        }
        set(value) {
            sp.edit().putString("apiBase", value.trim()).apply()
        }

    var m3uUrl: String
        get() {
            val v = sp.getString("m3u", "")?.trim().orEmpty()
            return if (v.isEmpty()) DEFAULT_M3U else v
        }
        set(value) {
            sp.edit().putString("m3u", value.trim()).apply()
        }

    var jpgProxy: Boolean
        get() = sp.getBoolean("jpg", false)
        set(value) {
            sp.edit().putBoolean("jpg", value).apply()
        }

    private fun loadFilms(key: String): MutableList<Film> {
        val out = ArrayList<Film>()
        try {
            val a = JSONArray(sp.getString(key, "[]"))
            for (i in 0 until a.length()) out.add(Film.fromJson(a.getJSONObject(i)))
        } catch (e: Exception) {
        }
        return out
    }

    private fun saveFilms(key: String, list: List<Film>) {
        val a = JSONArray()
        for (f in list) a.put(f.toJson())
        sp.edit().putString(key, a.toString()).apply()
    }

    fun follows(): List<Film> = loadFilms("follows")

    fun isFollowing(slug: String): Boolean = follows().any { it.slug == slug }

    /** @return true nếu sau khi bấm là "đang theo dõi" */
    fun toggleFollow(f: Film): Boolean {
        val l = loadFilms("follows")
        val idx = l.indexOfFirst { it.slug == f.slug }
        return if (idx >= 0) {
            l.removeAt(idx)
            saveFilms("follows", l)
            false
        } else {
            l.add(0, f)
            saveFilms("follows", l)
            true
        }
    }

    private fun watchedSet(): MutableSet<String> {
        val s = sp.getStringSet("watched", null)
        return if (s == null) HashSet() else HashSet(s)
    }

    fun isWatched(filmSlug: String, epSlug: String): Boolean = watchedSet().contains("$filmSlug|$epSlug")

    fun hasWatched(filmSlug: String): Boolean {
        val prefix = "$filmSlug|"
        return watchedSet().any { it.startsWith(prefix) }
    }

    fun markWatched(f: Film, epSlug: String) {
        val s = watchedSet()
        s.add("${f.slug}|$epSlug")
        sp.edit().putStringSet("watched", s).apply()
        val h = loadFilms("history")
        h.removeAll { it.slug == f.slug }
        h.add(0, f)
        saveFilms("history", h.take(200))
    }

    fun history(): List<Film> = loadFilms("history")

    // ---------- Tiến trình xem (vị trí đang xem dở của từng tập) ----------

    /** pos/dur tính bằng mili giây; ts = thời điểm cập nhật; name = tên tập */
    data class Progress(val pos: Long, val dur: Long, val ts: Long, val epSlug: String, val epName: String) {
        val fraction: Float get() = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    }

    private var progressCache: JSONObject? = null

    private fun progressJson(): JSONObject {
        progressCache?.let { return it }
        val o = try {
            JSONObject(sp.getString("progress", "{}") ?: "{}")
        } catch (e: Exception) {
            JSONObject()
        }
        progressCache = o
        return o
    }

    private fun saveProgressJson() {
        val o = progressJson()
        // Giữ tối đa 1500 mục mới nhất
        if (o.length() > 1500) {
            val keys = ArrayList<String>()
            val it = o.keys()
            while (it.hasNext()) keys.add(it.next())
            keys.sortBy { o.optJSONObject(it)?.optLong("t") ?: 0L }
            for (k in keys.take(o.length() - 1500)) o.remove(k)
        }
        sp.edit().putString("progress", o.toString()).apply()
    }

    private fun parseProgress(key: String, j: JSONObject?): Progress? {
        if (j == null) return null
        val ep = key.substringAfter('|', "")
        return Progress(j.optLong("p"), j.optLong("d"), j.optLong("t"), ep, j.optString("n"))
    }

    fun getProgress(filmSlug: String, epSlug: String): Progress? {
        val k = "$filmSlug|$epSlug"
        return parseProgress(k, progressJson().optJSONObject(k))
    }

    /** Tập xem gần nhất của một phim */
    fun lastProgress(filmSlug: String): Progress? {
        val o = progressJson()
        val prefix = "$filmSlug|"
        var best: Progress? = null
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            if (!k.startsWith(prefix)) continue
            val p = parseProgress(k, o.optJSONObject(k)) ?: continue
            if (best == null || p.ts > best.ts) best = p
        }
        return best
    }

    fun saveProgress(filmSlug: String, epSlug: String, epName: String, pos: Long, dur: Long) {
        if (filmSlug.isEmpty() || epSlug.isEmpty() || dur <= 0) return
        val j = JSONObject()
        j.put("p", pos)
        j.put("d", dur)
        j.put("t", System.currentTimeMillis())
        j.put("n", epName)
        progressJson().put("$filmSlug|$epSlug", j)
        saveProgressJson()
    }

    // ---------- Nhập / xuất log cá nhân ----------

    /** Có dữ liệu cá nhân nào để sao lưu không (tránh ghi đè log cũ bằng log rỗng) */
    fun hasData(): Boolean = follows().isNotEmpty() || history().isNotEmpty() || progressJson().length() > 0

    fun exportLog(): String {
        val o = JSONObject()
        o.put("app", "phimlegacy")
        o.put("version", 1)
        o.put("exportedAt", System.currentTimeMillis())
        val f = JSONArray()
        for (x in follows()) f.put(x.toJson())
        o.put("follows", f)
        val h = JSONArray()
        for (x in history()) h.put(x.toJson())
        o.put("history", h)
        val w = JSONArray()
        for (x in watchedSet()) w.put(x)
        o.put("watched", w)
        o.put("progress", JSONObject(progressJson().toString()))
        return o.toString(2)
    }

    /**
     * @param replace true = xoá dữ liệu cũ rồi nạp; false = gộp (giữ cả hai, tiến trình lấy bản mới hơn)
     * @return mô tả kết quả, ném Exception nếu file không hợp lệ
     */
    fun importLog(text: String, replace: Boolean): String {
        val o = JSONObject(text)
        if (o.optString("app") != "phimlegacy") throw IllegalArgumentException("Không phải file log của Phim Legacy")

        fun films(key: String): List<Film> {
            val out = ArrayList<Film>()
            val a = o.optJSONArray(key) ?: return out
            for (i in 0 until a.length()) {
                val j = a.optJSONObject(i) ?: continue
                val f = Film.fromJson(j)
                if (f.slug.isNotEmpty()) out.add(f)
            }
            return out
        }

        fun mergeFilms(key: String, incoming: List<Film>, limit: Int) {
            val cur = if (replace) ArrayList<Film>() else ArrayList(loadFilms(key))
            val have = HashSet<String>()
            for (f in cur) have.add(f.slug)
            for (f in incoming) if (have.add(f.slug)) cur.add(f)
            saveFilms(key, cur.take(limit))
        }

        val inFollows = films("follows")
        val inHistory = films("history")
        mergeFilms("follows", inFollows, Int.MAX_VALUE)
        mergeFilms("history", inHistory, 200)

        val w: MutableSet<String> = if (replace) HashSet<String>() else watchedSet()
        val wa = o.optJSONArray("watched")
        if (wa != null) for (i in 0 until wa.length()) w.add(wa.optString(i))
        sp.edit().putStringSet("watched", w).apply()

        val cur = if (replace) JSONObject() else progressJson()
        val pr = o.optJSONObject("progress")
        var n = 0
        if (pr != null) {
            val it = pr.keys()
            while (it.hasNext()) {
                val k = it.next()
                val nj = pr.optJSONObject(k) ?: continue
                val old = cur.optJSONObject(k)
                if (old == null || nj.optLong("t") >= old.optLong("t")) cur.put(k, nj)
                n++
            }
        }
        progressCache = cur
        saveProgressJson()
        return "Đã nhập: ${inFollows.size} yêu thích, ${inHistory.size} lịch sử, $n tiến trình xem"
    }

    // ---------- Kết quả kiểm tra kênh TV (lưu để lần sau vào app có sẵn) ----------

    /** url -> (xem được?, thời điểm kiểm tra) */
    fun tvStatus(): Map<String, Pair<Boolean, Long>> {
        val out = HashMap<String, Pair<Boolean, Long>>()
        try {
            val o = JSONObject(sp.getString("tvstatus", "{}") ?: "{}")
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                val a = o.optJSONArray(k) ?: continue
                out[k] = Pair(a.optInt(0) == 1, a.optLong(1))
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun saveTvStatus(m: Map<String, Pair<Boolean, Long>>) {
        val o = JSONObject()
        for ((k, v) in m) o.put(k, JSONArray().put(if (v.first) 1 else 0).put(v.second))
        sp.edit().putString("tvstatus", o.toString()).apply()
    }

    /** Ghi kết quả thực tế khi xem kênh (phát được = xanh, lỗi = đỏ) */
    @Synchronized
    fun setTvResult(url: String, ok: Boolean) {
        val m = HashMap(tvStatus())
        m[url] = Pair(ok, System.currentTimeMillis())
        saveTvStatus(m)
    }

    /** Kênh TV vừa xem (mới nhất đứng đầu, tối đa 20) */
    fun tvRecent(): List<Channel> {
        val out = ArrayList<Channel>()
        try {
            val a = JSONArray(sp.getString("tvrecent", "[]") ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Channel(o.optString("n"), o.optString("u"), o.optString("l"), o.optString("g")))
            }
        } catch (e: Exception) {
        }
        return out
    }

    @Synchronized
    fun addTvRecent(c: Channel) {
        if (c.url.isEmpty()) return
        val l = ArrayList<Channel>(tvRecent())
        l.removeAll { it.url == c.url }
        l.add(0, c)
        while (l.size > 20) l.removeAt(l.size - 1)
        val a = JSONArray()
        for (x in l) a.put(JSONObject().put("n", x.name).put("u", x.url).put("l", x.logo).put("g", x.group))
        sp.edit().putString("tvrecent", a.toString()).apply()
    }

    @Synchronized
    fun clearTvRecent() {
        sp.edit().remove("tvrecent").apply()
    }

    var tvHideBad: Boolean
        get() = sp.getBoolean("tvHideBad", false)
        set(value) {
            sp.edit().putBoolean("tvHideBad", value).apply()
        }
}
