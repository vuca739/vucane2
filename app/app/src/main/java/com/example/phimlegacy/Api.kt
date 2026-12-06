package com.example.phimlegacy

import android.os.Handler
import android.os.Looper
import android.text.Html
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.net.URI
import java.util.concurrent.Executors

class ApiException(msg: String) : Exception(msg)

object Api {
    const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private val io = Executors.newFixedThreadPool(4)
    private val ui = Handler(Looper.getMainLooper())

    fun post(r: () -> Unit) {
        ui.post { r() }
    }

    fun background(r: () -> Unit) {
        io.execute { r() }
    }

    /** GET văn bản thuần. Ném ApiException khi lỗi. */
    fun httpGet(url: String, referer: String? = null): String {
        val conn: HttpURLConnection
        try {
            conn = URL(url).openConnection() as HttpURLConnection
        } catch (e: MalformedURLException) {
            throw ApiException("URL không hợp lệ")
        } catch (e: ClassCastException) {
            throw ApiException("URL không hợp lệ")
        }
        try {
            conn.connectTimeout = 20000
            conn.readTimeout = 25000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", "application/json, text/plain, */*")
            if (referer != null) conn.setRequestProperty("Referer", referer)
            val code = conn.responseCode
            if (code == 429) throw ApiException("Gọi API quá nhanh (429), đợi chút rồi thử lại")
            if (code !in 200..299) throw ApiException("API trả về lỗi ($code)")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException(e.message ?: "Lỗi tải dữ liệu")
        } finally {
            conn.disconnect()
        }
    }

    /** Đọc tối đa [limit] byte đầu của url (có tự theo redirect kể cả http<->https). Trả (mã HTTP, nội dung) */
    private fun peek(url: String, limit: Int, depth: Int = 0): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 7000
            conn.readTimeout = 7000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Range", "bytes=0-${limit - 1}")
            conn.setRequestProperty("Accept", "*/*")
            val code = conn.responseCode
            if (code in 300..399 && depth < 5) {
                val loc = conn.getHeaderField("Location") ?: return Pair(code, "")
                return peek(URI(url).resolve(loc).toString(), limit, depth + 1)
            }
            if (code !in 200..299) return Pair(code, "")
            val buf = ByteArray(limit)
            var n = 0
            conn.inputStream.use { ins ->
                while (n < limit) {
                    val r = ins.read(buf, n, limit - n)
                    if (r < 0) break
                    n += r
                }
            }
            return Pair(code, String(buf, 0, n, Charsets.ISO_8859_1))
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Kiểm tra nhanh một kênh có xem được không (chạy trên luồng nền, ném lỗi = không xem được).
     * - Playlist HLS: phải bắt đầu bằng #EXTM3U; nếu là master playlist thì thử thêm 1 bản con.
     * - Luồng khác (ts/mp4/...): server trả 2xx và có dữ liệu.
     */
    fun probeChannel(url: String): Boolean {
        return try {
            val (_, body) = peek(url, 4096)
            if (body.isEmpty()) return false
            if (body.trimStart().startsWith("#EXTM3U")) {
                if (body.contains("#EXT-X-STREAM-INF")) {
                    val lines = body.lines().map { it.trim() }
                    val i = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF") }
                    val sub = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                    if (sub != null) {
                        val subUrl = URI(url).resolve(sub).toString()
                        val (_, b2) = peek(subUrl, 2048)
                        return b2.trimStart().startsWith("#EXTM3U")
                    }
                }
                true
            } else {
                // Trang HTML báo lỗi/đăng nhập không phải luồng video
                !(body.trimStart().startsWith("<") || body.contains("<html", true))
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun getJson(path: String): JSONObject {
        val base = Settings.apiBase.trimEnd('/')
        val url = base + "/" + path.trimStart('/')
        val text = httpGet(url)
        val j = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw ApiException("Dữ liệu không hợp lệ")
        }
        if (j.str("status").equals("error", true)) throw ApiException("API trả về lỗi")
        return j
    }

    private fun absUrl(u: String): String {
        if (u.isEmpty()) return u
        if (u.startsWith("//")) return "https:$u"
        if (u.startsWith("/")) return "https://phim.nguonc.com$u"
        return u
    }

    private fun parseFilm(o: JSONObject): Film {
        var thumb = o.str("thumb_url")
        if (thumb.isEmpty()) thumb = o.str("poster_url")
        return Film(
            slug = o.str("slug"),
            name = o.str("name"),
            original = o.str("original_name"),
            thumb = absUrl(thumb),
            quality = o.str("quality"),
            current = o.str("current_episode"),
            language = o.str("language")
        )
    }

    /** Đọc đồng bộ một trang danh sách phim (gọi trên luồng nền). Ném ApiException khi lỗi. */
    fun filmsSync(path: String, page: Int): PageResult {
        val sep = if (path.contains("?")) "&" else "?"
        val j = getJson("$path${sep}page=$page")
        val arr: JSONArray = j.optJSONArray("items")
            ?: j.optJSONObject("data")?.optJSONArray("items")
            ?: j.optJSONArray("data")
            ?: JSONArray()
        val list = ArrayList<Film>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val f = parseFilm(o)
            if (f.slug.isNotEmpty()) list.add(f)
        }
        val pg = j.optJSONObject("paginate") ?: j.optJSONObject("pagination")
        val total = pg?.optInt("total_page", 1) ?: 1
        return PageResult(list, if (total < 1) 1 else total)
    }

    /** Danh sách phim theo path (đã có thể kèm ?keyword=...), phân trang */
    fun films(path: String, page: Int, cb: (PageResult?, String?) -> Unit) {
        background {
            try {
                val r = filmsSync(path, page)
                post { cb(r, null) }
            } catch (e: ApiException) {
                val m = e.message
                post { cb(null, m) }
            } catch (e: Exception) {
                post { cb(null, "Lỗi tải dữ liệu") }
            }
        }
    }

    fun detail(slug: String, cb: (FilmDetail?, String?) -> Unit) {
        background {
            try {
                val j = getJson("film/$slug")
                val m = j.optJSONObject("movie") ?: throw ApiException("Không đọc được chi tiết phim")
                val film = parseFilm(m)
                val poster = absUrl(m.str("poster_url").ifEmpty { m.str("thumb_url") })

                val descRaw = m.str("description")
                val desc = if (descRaw.isEmpty()) "" else Html.fromHtml(descRaw, Html.FROM_HTML_MODE_LEGACY).toString().trim()

                val lines = ArrayList<String>()
                val head = ArrayList<String>()
                if (film.original.isNotEmpty()) head.add(film.original)
                if (film.quality.isNotEmpty()) head.add(film.quality)
                if (film.language.isNotEmpty()) head.add(film.language)
                if (m.str("time").isNotEmpty()) head.add(m.str("time"))
                if (film.current.isNotEmpty()) head.add(film.current)
                if (head.isNotEmpty()) lines.add(head.joinToString(" • "))
                if (m.str("director").isNotEmpty()) lines.add("Đạo diễn: " + m.str("director"))
                if (m.str("casts").isNotEmpty()) lines.add("Diễn viên: " + m.str("casts"))
                val cat = m.optJSONObject("category")
                if (cat != null) {
                    val keys = cat.keys()
                    while (keys.hasNext()) {
                        val g = cat.optJSONObject(keys.next()) ?: continue
                        val gname = g.optJSONObject("group")?.str("name").orEmpty()
                        val items = g.optJSONArray("list")
                        val names = ArrayList<String>()
                        if (items != null) {
                            for (i in 0 until items.length()) {
                                val n = items.optJSONObject(i)?.str("name").orEmpty()
                                if (n.isNotEmpty()) names.add(n)
                            }
                        }
                        if (names.isNotEmpty()) lines.add((if (gname.isEmpty()) "" else "$gname: ") + names.joinToString(", "))
                    }
                }

                val servers = ArrayList<Server>()
                val eps = m.optJSONArray("episodes")
                if (eps != null) {
                    for (i in 0 until eps.length()) {
                        val s = eps.optJSONObject(i) ?: continue
                        val items = s.optJSONArray("items") ?: continue
                        val list = ArrayList<Episode>()
                        for (k in 0 until items.length()) {
                            val e = items.optJSONObject(k) ?: continue
                            list.add(Episode(e.str("name"), e.str("slug"), e.str("embed"), e.str("m3u8")))
                        }
                        var sn = s.str("server_name")
                        if (sn.isEmpty()) sn = "Server ${servers.size + 1}"
                        servers.add(Server(sn, list))
                    }
                }
                val detail = FilmDetail(film, poster, desc, lines.joinToString("\n"), servers)
                post { cb(detail, null) }
            } catch (e: ApiException) {
                val m = e.message
                post { cb(null, m) }
            } catch (e: Exception) {
                post { cb(null, "Không đọc được chi tiết phim") }
            }
        }
    }
}
