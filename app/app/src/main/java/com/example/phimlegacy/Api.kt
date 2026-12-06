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
    // Luồng RIÊNG cho API phim (danh sách/tìm kiếm/chi tiết): trước đây dùng chung 4 luồng với việc kiểm tra kênh TV
    // nên khi TV đang kiểm tra kênh thì tìm kiếm phim phải xếp hàng chờ rất lâu
    private val ioApi = Executors.newFixedThreadPool(8)
    private val pageCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, PageResult>>()
    private val ui = Handler(Looper.getMainLooper())

    fun post(r: () -> Unit) {
        ui.post { r() }
    }

    fun background(r: () -> Unit) {
        io.execute { r() }
    }

    fun backgroundApi(r: () -> Unit) {
        ioApi.execute { r() }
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

    /** Lỗi chắc chắn là kênh hỏng (404/410): không cần thử lại */
    private class DefinitiveFail(msg: String) : Exception(msg)

    // Mỗi máy chủ chỉ cho tối đa 2 lượt kiểm tra cùng lúc: nhiều máy chủ IPTV giới hạn số kết nối
    // và sẽ từ chối bớt nếu mình bắn cả chục yêu cầu một lúc (trước đây gây báo đỏ nhầm)
    private val hostLocks = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.Semaphore>()

    private fun resolveUrl(base: String, loc: String): String =
        try {
            URL(URL(base), loc).toString()
        } catch (e: Exception) {
            loc
        }

    /** Đọc những byte đầu của url (tự theo redirect kể cả http<->https). Không gửi header Range vì nhiều máy chủ trả lỗi 416. */
    private fun peekOnce(url: String, limit: Int, timeoutMs: Int, depth: Int = 0): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", "*/*")
            val code = conn.responseCode
            if (code in 300..399) {
                if (depth >= 6) throw java.io.IOException("Quá nhiều lần chuyển hướng")
                val loc = conn.getHeaderField("Location") ?: throw java.io.IOException("Chuyển hướng thiếu địa chỉ")
                return peekOnce(resolveUrl(url, loc), limit, timeoutMs, depth + 1)
            }
            if (code == 404 || code == 410) throw DefinitiveFail("HTTP $code")
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            val buf = ByteArray(limit)
            var n = 0
            val ins = conn.inputStream
            try {
                while (n < limit) {
                    val r = ins.read(buf, n, limit - n)
                    if (r < 0) break
                    n += r
                    // Luồng nhị phân (TS/mp4/flv...) chỉ cần vài trăm byte đầu; playlist văn bản thì đọc thêm
                    val b0 = buf[0].toInt() and 0xFF
                    val textLike = b0 == 0x23 || b0 == 0xEF || b0 <= 0x20 || b0 == 0x3C || b0 == 0x7B
                    if (n >= 188 && !textLike) break
                }
            } catch (e: java.net.SocketTimeoutException) {
                // Server giữ kết nối mở sau khi gửi xong playlist: có dữ liệu rồi thì vẫn dùng được
                if (n == 0) throw e
            }
            return buf.copyOf(n)
        } finally {
            conn.disconnect()
        }
    }

    private fun evaluate(url: String, timeoutMs: Int): Boolean {
        val body = peekOnce(url, 4096, timeoutMs)
        if (body.isEmpty()) throw java.io.IOException("Không có dữ liệu")
        val t = String(body, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (t.startsWith("#EXT")) {
            if (t.contains("#EXT-X-STREAM-INF")) {
                val lines = t.lines().map { it.trim() }
                val i = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF") }
                val sub = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                if (sub != null) {
                    try {
                        peekOnce(resolveUrl(url, sub), 2048, timeoutMs)
                    } catch (e: DefinitiveFail) {
                        return false
                    } catch (e: Exception) {
                        // Playlist chính còn sống, bản con chỉ lỗi thoáng qua: vẫn coi là xem được
                    }
                }
            }
            return true
        }
        // Trang HTML/JSON báo lỗi ("quá nhiều kết nối", đăng nhập...) không phải luồng video; thử lại sau
        if (t.startsWith("<") || t.startsWith("{")) throw java.io.IOException("Không phải luồng video")
        return true
    }

    /**
     * Kiểm tra một kênh có xem được không (chạy trên luồng nền).
     * Chỉ kết luận "hỏng" khi lỗi chắc chắn (404/410) hoặc đã thử lại 2 lần (8 giây rồi 14 giây) vẫn lỗi,
     * để tránh báo đỏ nhầm vì mạng chậm hoặc máy chủ giới hạn kết nối.
     */
    fun probeChannel(rawUrl: String): Boolean {
        val url = rawUrl.substringBefore('|').trim() // bỏ phần "|User-Agent=..." kiểu Kodi nếu có
        val host = try {
            URL(url).host
        } catch (e: Exception) {
            return false
        }
        val lock = hostLocks.getOrPut(host) { java.util.concurrent.Semaphore(2) }
        lock.acquire()
        try {
            val timeouts = intArrayOf(8000, 14000)
            for ((i, t) in timeouts.withIndex()) {
                try {
                    return evaluate(url, t)
                } catch (e: DefinitiveFail) {
                    return false
                } catch (e: Exception) {
                    if (e.message?.contains("ICY") == true) return true // radio/shoutcast trả "ICY 200 OK"
                    if (i == timeouts.size - 1) return false
                    Thread.sleep(1500)
                }
            }
            return false
        } finally {
            lock.release()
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

    /** Như filmsSync nhưng nhớ kết quả 10 phút (bộ lọc kết hợp quét nhiều trang, lọc lại lần sau gần như tức thì) */
    fun filmsCached(path: String, page: Int): PageResult {
        val key = Settings.apiBase + "|" + path + "|" + page
        val hit = pageCache[key]
        if (hit != null && System.currentTimeMillis() - hit.first < 10 * 60 * 1000L) return hit.second
        val r = try {
            filmsSync(path, page)
        } catch (e: ApiException) {
            // 404 = tiêu chí/trang này không có phim (hoặc quá trang cuối): coi như rỗng, không phải lỗi
            if (e.message?.contains("(404)") == true) PageResult(emptyList(), 1) else throw e
        }
        pageCache[key] = System.currentTimeMillis() to r
        return r
    }

    /** Danh sách phim theo path (đã có thể kèm ?keyword=...), phân trang */
    fun films(path: String, page: Int, cb: (PageResult?, String?) -> Unit) {
        backgroundApi {
            try {
                val r = filmsSync(path, page)
                post { cb(r, null) }
            } catch (e: ApiException) {
                val m = e.message
                // 404 = danh sách này không có phim (hoặc quá trang cuối): trả về rỗng để hiện "không có phim" thay vì báo lỗi
                if (m != null && m.contains("(404)")) post { cb(PageResult(emptyList(), 1), null) }
                else post { cb(null, m) }
            } catch (e: Exception) {
                post { cb(null, "Lỗi tải dữ liệu") }
            }
        }
    }

    fun detail(slug: String, cb: (FilmDetail?, String?) -> Unit) {
        backgroundApi {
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
