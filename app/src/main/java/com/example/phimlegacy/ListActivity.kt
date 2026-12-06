package com.example.phimlegacy

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity

class ListActivity : AppCompatActivity() {
    private lateinit var grid: FilmGridView
    private var path = ""
    private var emptyText = "Chưa có phim nào"
    private var langFilter: String? = null
    private var paths: List<String> = emptyList()
    private var matcher: ((Film) -> Boolean)? = null
    private var page = 0
    private var totalPages = 1
    private var loading = false
    private var token = 0

    // Chế độ lọc kết hợp bằng trang lọc của web
    private var webSel: List<Pair<String, String>>? = null
    private var webMode = false
    private var webQuery: String? = null
    private var webPage = 0
    private var webDone = false
    private val webSeen = HashSet<String>()
    private var dbg = "" // ghi chú chẩn đoán, hiện kèm khi không có kết quả

    companion object {
        fun start(ctx: Context, title: String, path: String, emptyText: String, langFilter: String?) {
            val i = Intent(ctx, ListActivity::class.java)
            i.putExtra("title", title)
            i.putExtra("path", path)
            i.putExtra("empty", emptyText)
            i.putExtra("lang", langFilter)
            ctx.startActivity(i)
        }

        /**
         * Lọc kết hợp nhiều tiêu chí (thể loại + quốc gia + năm + từ khoá ...).
         * API chỉ lọc được từng tiêu chí riêng, nên app lấy từng danh sách rồi giao nhau (xem startScan).
         */
        fun startMulti(ctx: Context, title: String, paths: List<String>, langFilter: String?, web: List<Pair<String, String>>? = null) {
            val i = Intent(ctx, ListActivity::class.java)
            if (web != null) i.putExtra("web", web.map { it.first + "|" + it.second }.toTypedArray())
            i.putExtra("title", title)
            i.putExtra("paths", paths.toTypedArray())
            i.putExtra("empty", "Không có phim nào khớp tất cả bộ lọc")
            i.putExtra("lang", langFilter)
            ctx.startActivity(i)
        }

        private const val MAX_PAGES = 400
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        path = intent.getStringExtra("path") ?: ""
        emptyText = intent.getStringExtra("empty") ?: "Chưa có phim nào"
        langFilter = intent.getStringExtra("lang")
        val ps = intent.getStringArrayExtra("paths")
        paths = if (ps != null && ps.isNotEmpty()) ps.toList() else listOf(path)
        if (paths.size == 1) path = paths[0]
        webSel = intent.getStringArrayExtra("web")?.mapNotNull {
            val k = it.indexOf('|')
            if (k > 0) it.substring(0, k) to it.substring(k + 1) else null
        }?.takeIf { it.isNotEmpty() }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Colors.BG)
        root.addView(topBar(intent.getStringExtra("title") ?: "") { finish() })
        grid = FilmGridView(this)
        grid.onSelect = { f -> DetailActivity.start(this, f.slug, f.name) }
        grid.onRefresh = { refresh() }
        grid.onLoadMore = { loadNext() }
        root.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))
        setContentView(root)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (::grid.isInitialized) grid.notifyChanged()
    }

    private fun refresh() {
        token += 1
        page = 0
        totalPages = 1
        loading = false
        grid.films.clear()
        grid.notifyChanged()
        grid.showStatus(null)
        webMode = false
        webQuery = null
        webPage = 0
        webDone = false
        webSeen.clear()
        if (paths.size > 1) { if (webSel != null) startWeb() else startScan() } else loadNext()
    }

    /** Lọc kết hợp bằng trang lọc của web: lấy mã tiêu chí từ web rồi tải từng trang kết quả */
    private fun startWeb() {
        val my = token
        loading = true
        grid.setRefreshing(true)
        grid.showStatus("Đang lọc…")
        val sel = webSel ?: return
        Api.backgroundApi {
            var why = ""
            val q = try {
                Api.webQuery(sel).also { if (it == null) why = "không ghép được mã tiêu chí cho: " + sel.joinToString { s -> s.second } }
            } catch (e: Exception) {
                why = e.message ?: "lỗi tải trang lọc"
                null
            }
            Api.post {
                if (my != token) return@post
                if (q == null) {
                    // Không ghép được mã tiêu chí (ví dụ "Âu Mỹ") hoặc web đổi giao diện: quay lại cách quét danh sách
                    loading = false
                    webMode = false
                    dbg = "\n\n[chẩn đoán] Cách web lỗi: $why → đã quét danh sách"
                    startScan()
                } else {
                    webQuery = q
                    webMode = true
                    dbg = "\n\n[chẩn đoán] web: $q"
                    loading = false
                    loadWeb(0)
                }
            }
        }
    }

    private fun loadWeb(hops: Int) {
        if (loading || webDone) return
        val q = webQuery ?: return
        val sel = webSel ?: return
        loading = true
        val my = token
        grid.setRefreshing(true)
        val next = webPage + 1
        val lf = langFilter
        Api.backgroundApi {
            var slugs: List<String> = emptyList()
            var films: List<Film> = emptyList()
            var total = 0
            var err: String? = null
            try {
                val r = Api.webListSync(q, next)
                slugs = r.first
                total = r.second
                if (slugs.isNotEmpty()) films = Api.verifyFilms(slugs, sel)
            } catch (e: ApiException) {
                if (e.message?.contains("(404)") != true) err = e.message ?: "Lỗi tải dữ liệu"
            } catch (e: Exception) {
                err = e.message ?: "Lỗi tải dữ liệu"
            }
            Api.post {
                if (my != token) return@post
                loading = false
                grid.setRefreshing(false)
                val errMsg: String? = err
                if (errMsg != null) {
                    if (grid.films.isEmpty()) grid.showStatus(errMsg + "\nKéo xuống để thử lại")
                    return@post
                }
                webPage = next
                dbg = "\n\n[chẩn đoán] web: $q • trang $next • ${Api.lastWebInfo} • khớp ${films.size}"
                val newSlugs = slugs.filter { webSeen.add(it) }
                // Hết danh sách: trang rỗng, đã tới trang cuối, hoặc web trả lại đúng các phim đã có (trang vượt quá cuối)
                if (slugs.isEmpty() || newSlugs.isEmpty() || (total > 0 && next >= total)) webDone = true
                val have = HashSet<String>()
                for (f in grid.films) have.add(f.slug)
                var added = 0
                for (f in films) {
                    if (lf != null && !f.language.contains(lf, ignoreCase = true)) continue
                    if (have.add(f.slug)) { grid.films.add(f); added++ }
                }
                grid.notifyChanged()
                if (added == 0 && !webDone && hops < 40) {
                    loadWeb(hops + 1) // trang này không có phim khớp: lấy tiếp để màn hình không bị trống
                } else if (grid.films.isEmpty()) {
                    grid.showStatus(emptyText + dbg)
                } else {
                    grid.showStatus(null)
                }
            }
        }
    }

    /**
     * Nhiều tiêu chí: API chỉ lọc được từng tiêu chí riêng nên app quét MỌI trang của từng tiêu chí
     * (song song 6 luồng, các trang xen kẽ nhau) rồi giao các tập phim lại.
     * Kết quả hiện dần ngay khi quét (không chờ quét xong) và được nhớ 10 phút nên lọc lại rất nhanh.
     */
    private fun startScan() {
        val my = token
        loading = true
        grid.setRefreshing(true)
        grid.showStatus("Đang quét bộ lọc…")
        val lf = langFilter
        val ps = paths
        Api.stat404.set(0)
        Api.lastScanError = ""
        val n = ps.size
        Thread {
            val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
            try {
                // 1) Trang 1 của mọi tiêu chí (song song) để biết tổng số trang
                val firsts = arrayOfNulls<PageResult>(n)
                val errs = arrayOfNulls<Exception>(n)
                val fs = ArrayList<java.util.concurrent.Future<*>>()
                for (i in 0 until n) fs.add(pool.submit {
                    try { firsts[i] = Api.filmsCached(ps[i], 1) } catch (e: Exception) { errs[i] = e }
                })
                for (f in fs) f.get()
                for (i in 0 until n) if (firsts[i] == null) throw (errs[i] ?: ApiException("Lỗi tải dữ liệu"))

                val totals = IntArray(n) { Math.min(firsts[it]!!.totalPages, MAX_PAGES) }
                var primary = 0
                for (i in 0 until n) if (totals[i] < totals[primary]) primary = i
                val sets = Array(n) { java.util.concurrent.ConcurrentHashMap.newKeySet<String>() }
                val primPages = arrayOfNulls<List<Film>>(totals[primary])
                for (i in 0 until n) for (f in firsts[i]!!.films) sets[i].add(f.slug)
                primPages[0] = firsts[primary]!!.films
                val truncated = (0 until n).any { firsts[it]!!.totalPages > MAX_PAGES }

                // 2) Hàng đợi trang xen kẽ giữa các tiêu chí: trang 2 của mọi tiêu chí, rồi trang 3, ...
                val queue = java.util.concurrent.ConcurrentLinkedQueue<IntArray>()
                var maxT = 1
                for (i in 0 until n) if (totals[i] > maxT) maxT = totals[i]
                for (pg in 2..maxT) for (i in 0 until n) if (pg <= totals[i]) queue.add(intArrayOf(i, pg))
                val totalPages = totals.sum()
                val done = java.util.concurrent.atomic.AtomicInteger(n)
                val failed = java.util.concurrent.atomic.AtomicInteger(0)

                val workers = ArrayList<java.util.concurrent.Future<*>>()
                for (w in 0 until 4) workers.add(pool.submit {
                    while (my == token) {
                        val t = queue.poll() ?: break
                        var ok = false
                        // Thử lại tối đa 4 lần, nghỉ dần (máy chủ hay trả 429 "gọi quá nhanh" khi quét nhiều trang)
                        for (attempt in 0 until 4) {
                            try {
                                val r = Api.filmsCached(ps[t[0]], t[1])
                                for (f in r.films) sets[t[0]].add(f.slug)
                                if (t[0] == primary) primPages[t[1] - 1] = r.films
                                ok = true
                                break
                            } catch (e: Exception) {
                                try { Thread.sleep(600L * (attempt + 1)) } catch (ie: InterruptedException) { break }
                            }
                        }
                        if (!ok) failed.incrementAndGet()
                        done.incrementAndGet()
                    }
                })

                fun compute(isFinal: Boolean): List<Film> {
                    val out = ArrayList<Film>()
                    val seen = HashSet<String>()
                    for (pg in primPages) {
                        if (pg == null) { if (isFinal) continue else break } // đang quét: chỉ lấy phần đã liền mạch
                        for (f in pg) {
                            if (lf != null && !f.language.contains(lf, ignoreCase = true)) continue
                            var all = true
                            for (s in sets) if (!s.contains(f.slug)) { all = false; break }
                            if (all && seen.add(f.slug)) out.add(f)
                        }
                    }
                    return out
                }

                fun push(isFinal: Boolean) {
                    val list = compute(isFinal)
                    val d = done.get()
                    Api.post {
                        if (my != token) return@post
                        grid.films.clear()
                        grid.films.addAll(list)
                        grid.notifyChanged()
                        if (isFinal) {
                            loading = false
                            grid.setRefreshing(false)
                            grid.showStatus(if (list.isEmpty()) emptyText + dbg else null)
                            val sizes = (0 until n).joinToString("+") { sets[it].size.toString() }
                            android.widget.Toast.makeText(
                                this,
                                "Quét xong: ${list.size} phim khớp • ${done.get() - failed.get()}/$totalPages trang" +
                                    (if (failed.get() > 0) " (lỗi ${failed.get()} trang, kéo xuống để quét lại)" else "") +
                                    (if (truncated) " • danh sách quá dài, có thể thiếu" else "") +
                                    (if (Api.stat404.get() > 0) " • ${Api.stat404.get()} trang trả 404" else "") +
                                    (if (Api.lastScanError.isNotEmpty()) " • lỗi cuối: ${Api.lastScanError}" else "") +
                                    "\nSố phim từng tiêu chí: $sizes",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        } else if (list.isEmpty()) {
                            grid.showStatus("Đang quét bộ lọc… $d/$totalPages trang")
                        } else {
                            grid.showStatus(null)
                        }
                    }
                }

                // 3) Cập nhật kết quả mỗi ~0,8 giây trong lúc quét
                while (my == token) {
                    var finished = true
                    for (w in workers) if (!w.isDone) { finished = false; break }
                    if (finished) break
                    Thread.sleep(800)
                    if (my == token) push(false)
                }
                for (w in workers) w.get()
                if (my == token) push(true)
            } catch (e: Exception) {
                Api.post {
                    if (my != token) return@post
                    loading = false
                    grid.setRefreshing(false)
                    grid.showStatus((e.message ?: "Lỗi tải dữ liệu") + "\nKéo xuống để thử lại")
                }
            } finally {
                pool.shutdownNow()
            }
        }.start()
    }

    private fun loadNext(hops: Int = 0) {
        if (paths.size > 1) { // nhiều tiêu chí: do startWeb/loadWeb hoặc startScan lo
            if (webMode) loadWeb(0)
            return
        }
        if (loading || page >= totalPages) return
        loading = true
        val my = token
        grid.setRefreshing(true)
        val next = page + 1
        Api.films(path, next) { res, err ->
            if (my != token) return@films
            loading = false
            grid.setRefreshing(false)
            if (res == null) {
                if (grid.films.isEmpty()) grid.showStatus((err ?: "Lỗi tải dữ liệu") + "\nKéo xuống để thử lại")
                return@films
            }
            page = next
            totalPages = res.totalPages
            val lf = langFilter
            val mt = matcher
            val items = res.films.filter {
                (lf == null || it.language.contains(lf, ignoreCase = true)) && (mt == null || mt(it))
            }
            val have = HashSet<String>()
            for (f in grid.films) have.add(f.slug)
            for (f in items) if (have.add(f.slug)) grid.films.add(f)
            grid.notifyChanged()
            val filtering = lf != null || mt != null
            if (items.isEmpty() && filtering && page < totalPages && hops < 40) {
                // Trang này không có phim khớp bộ lọc: tự lấy trang kế để màn hình không bị trống
                loadNext(hops + 1)
            } else if (grid.films.isEmpty()) {
                grid.showStatus(emptyText)
            } else {
                grid.showStatus(null)
            }
        }
    }
}
