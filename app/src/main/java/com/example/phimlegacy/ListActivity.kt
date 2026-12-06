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
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        path = intent.getStringExtra("path") ?: ""
        emptyText = intent.getStringExtra("empty") ?: "Chưa có phim nào"
        langFilter = intent.getStringExtra("lang")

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
        loadNext()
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
            val items = if (lf == null) res.films else res.films.filter { it.language.contains(lf, ignoreCase = true) }
            val have = HashSet<String>()
            for (f in grid.films) have.add(f.slug)
            for (f in items) if (have.add(f.slug)) grid.films.add(f)
            grid.notifyChanged()
            if (grid.films.isEmpty()) {
                if (lf != null && page < totalPages && hops < 6) {
                    loadNext(hops + 1)
                } else {
                    grid.showStatus(emptyText)
                }
            } else {
                grid.showStatus(null)
            }
        }
    }
}
