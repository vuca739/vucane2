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
    private var prepared = false
    private var page = 0
    private var totalPages = 1
    private var loading = false
    private var token = 0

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
         * API chỉ lọc được từng tiêu chí riêng, nên app lấy từng danh sách rồi giao nhau (xem prepareMulti).
         */
        fun startMulti(ctx: Context, title: String, paths: List<String>, langFilter: String?) {
            val i = Intent(ctx, ListActivity::class.java)
            i.putExtra("title", title)
            i.putExtra("paths", paths.toTypedArray())
            i.putExtra("empty", "Không có phim nào khớp tất cả bộ lọc")
            i.putExtra("lang", langFilter)
            ctx.startActivity(i)
        }

        private const val SCAN_PAGES = 25
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        path = intent.getStringExtra("path") ?: ""
        emptyText = intent.getStringExtra("empty") ?: "Chưa có phim nào"
        langFilter = intent.getStringExtra("lang")
        val ps = intent.getStringArrayExtra("paths")
        paths = if (ps != null && ps.isNotEmpty()) ps.toList() else listOf(path)
        if (paths.size == 1) path = paths[0]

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
        if (paths.size > 1 && !prepared) prepareMulti() else loadNext()
    }

    /**
     * Nhiều tiêu chí: lấy trang 1 của mọi tiêu chí, chọn tiêu chí ít trang nhất làm danh sách chính
     * (duyệt đủ mọi trang), các tiêu chí còn lại quét tối đa SCAN_PAGES trang để lấy tập slug cần giao.
     */
    private fun prepareMulti() {
        val my = token
        loading = true
        grid.setRefreshing(true)
        Api.background {
            try {
                val firsts = paths.map { Api.filmsSync(it, 1) }
                var primary = 0
                for (i in firsts.indices) if (firsts[i].totalPages < firsts[primary].totalPages) primary = i
                val sets = ArrayList<HashSet<String>>()
                var truncated = false
                val threads = ArrayList<Thread>()
                for (i in paths.indices) {
                    if (i == primary) continue
                    val set = HashSet<String>()
                    for (f in firsts[i].films) set.add(f.slug)
                    sets.add(set)
                    val total = firsts[i].totalPages
                    if (total > SCAN_PAGES) truncated = true
                    val th = Thread {
                        for (pg in 2..Math.min(total, SCAN_PAGES)) {
                            if (my != token) return@Thread
                            try {
                                val r = Api.filmsSync(paths[i], pg)
                                synchronized(set) { for (f in r.films) set.add(f.slug) }
                            } catch (e: Exception) {
                            }
                        }
                    }
                    th.start()
                    threads.add(th)
                }
                for (t in threads) t.join()
                Api.post {
                    if (my != token) return@post
                    loading = false
                    path = paths[primary]
                    matcher = { f -> sets.all { s -> synchronized(s) { s.contains(f.slug) } } }
                    prepared = true
                    if (truncated) {
                        android.widget.Toast.makeText(this, "Bộ lọc kết hợp quét tối đa $SCAN_PAGES trang mỗi tiêu chí nên có thể thiếu vài phim cũ", android.widget.Toast.LENGTH_LONG).show()
                    }
                    loadNext()
                }
            } catch (e: Exception) {
                Api.post {
                    if (my != token) return@post
                    loading = false
                    grid.setRefreshing(false)
                    grid.showStatus((e.message ?: "Lỗi tải dữ liệu") + "\nKéo xuống để thử lại")
                }
            }
        }
    }

    private fun loadNext(hops: Int = 0) {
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
            if (items.isEmpty() && filtering && page < totalPages && hops < 12) {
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
