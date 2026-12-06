package com.example.phimlegacy

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class DetailActivity : AppCompatActivity() {
    private var slug = ""
    private var detail: FilmDetail? = null
    private var serverIndex = 0

    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var poster: ImageView
    private lateinit var titleView: TextView
    private lateinit var metaView: TextView
    private lateinit var descView: TextView
    private lateinit var favBtn: TextView
    private lateinit var resumeBtn: TextView
    private lateinit var serverRow: LinearLayout
    private lateinit var serverScroll: HorizontalScrollView
    private lateinit var epLabel: TextView
    private lateinit var grid: GridLayout
    private var descExpanded = false

    companion object {
        fun start(ctx: Context, slug: String, name: String) {
            val i = Intent(ctx, DetailActivity::class.java)
            i.putExtra("slug", slug)
            i.putExtra("name", name)
            ctx.startActivity(i)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        slug = intent.getStringExtra("slug") ?: ""
        val name = intent.getStringExtra("name") ?: ""

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Colors.BG)
        root.addView(topBar(name) { finish() })

        val scroll = ScrollView(this)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(14), dp(6), dp(14), dp(24))
        scroll.addView(content, MATCH, WRAP)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // Thông tin
        val info = LinearLayout(this)
        info.orientation = LinearLayout.HORIZONTAL
        poster = ImageView(this)
        poster.scaleType = ImageView.ScaleType.CENTER_CROP
        poster.background = roundRect(Colors.SURFACE, dp(10).toFloat())
        poster.clipToOutline = true
        info.addView(poster, LinearLayout.LayoutParams(dp(110), dp(165)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), 0, 0, 0)
        titleView = label(name, 19f, Colors.TEXT, true)
        metaView = label("", 12.5f, Colors.SUB)
        metaView.setPadding(0, dp(6), 0, 0)
        col.addView(titleView, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(metaView, LinearLayout.LayoutParams(MATCH, WRAP))
        info.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        content.addView(info, LinearLayout.LayoutParams(MATCH, WRAP))

        favBtn = label("☆ Theo dõi", 14f, Colors.BG, true)
        favBtn.gravity = Gravity.CENTER
        favBtn.setPadding(dp(16), dp(10), dp(16), dp(10))
        favBtn.setOnClickListener { toggleFav() }
        val fl = LinearLayout.LayoutParams(MATCH, WRAP)
        fl.topMargin = dp(14)
        content.addView(favBtn, fl)

        resumeBtn = label("", 14f, Colors.TEXT, true)
        resumeBtn.gravity = Gravity.CENTER
        resumeBtn.setPadding(dp(16), dp(10), dp(16), dp(10))
        resumeBtn.background = roundRect(Colors.SURFACE2, dp(12).toFloat(), Colors.ACCENT, dp(1))
        resumeBtn.visibility = View.GONE
        val rl = LinearLayout.LayoutParams(MATCH, WRAP)
        rl.topMargin = dp(8)
        content.addView(resumeBtn, rl)

        descView = label("", 13.5f, Colors.TEXT)
        descView.setLineSpacing(0f, 1.15f)
        descView.maxLines = 5
        descView.setOnClickListener {
            descExpanded = !descExpanded
            descView.maxLines = if (descExpanded) 100 else 5
        }
        val dl = LinearLayout.LayoutParams(MATCH, WRAP)
        dl.topMargin = dp(14)
        content.addView(descView, dl)

        serverRow = LinearLayout(this)
        serverRow.orientation = LinearLayout.HORIZONTAL
        serverScroll = HorizontalScrollView(this)
        serverScroll.isHorizontalScrollBarEnabled = false
        serverScroll.addView(serverRow)
        val sl = LinearLayout.LayoutParams(MATCH, WRAP)
        sl.topMargin = dp(16)
        content.addView(serverScroll, sl)
        serverScroll.visibility = View.GONE

        epLabel = label("Danh sách tập", 16f, Colors.TEXT, true)
        val el = LinearLayout.LayoutParams(MATCH, WRAP)
        el.topMargin = dp(16)
        content.addView(epLabel, el)
        epLabel.visibility = View.GONE

        grid = GridLayout(this)
        grid.columnCount = 4
        val gl = LinearLayout.LayoutParams(MATCH, WRAP)
        gl.topMargin = dp(8)
        content.addView(grid, gl)

        status = label("Đang tải…", 14f, Colors.SUB)
        status.gravity = Gravity.CENTER
        status.setPadding(0, dp(30), 0, 0)
        content.addView(status, LinearLayout.LayoutParams(MATCH, WRAP))

        setContentView(root)
        load()
    }

    override fun onResume() {
        super.onResume()
        if (detail != null) renderEpisodes()
    }

    private fun load() {
        status.text = "Đang tải…"
        status.visibility = View.VISIBLE
        Api.detail(slug) { d, err ->
            if (isFinishing) return@detail
            if (d == null) {
                status.text = (err ?: "Không đọc được chi tiết phim") + "\nChạm để thử lại"
                status.setOnClickListener { load() }
                return@detail
            }
            detail = d
            status.visibility = View.GONE
            titleView.text = d.film.name
            metaView.text = d.meta
            descView.text = d.desc
            ImageLoader.load(d.poster.ifEmpty { d.film.thumb }, poster)
            updateFav()
            renderServers()
            renderEpisodes()
        }
    }

    private fun updateFav() {
        val d = detail ?: return
        val on = Settings.isFollowing(d.film.slug)
        favBtn.text = if (on) "★ Đang theo dõi" else "☆ Theo dõi"
        favBtn.setTextColor(if (on) Colors.ACCENT else Colors.BG)
        favBtn.background = if (on) roundRect(Colors.SURFACE2, dp(12).toFloat(), Colors.ACCENT, dp(1))
        else roundRect(Colors.ACCENT, dp(12).toFloat())
    }

    private fun toggleFav() {
        val d = detail ?: return
        Settings.toggleFollow(d.film)
        updateFav()
    }

    private fun renderServers() {
        val d = detail ?: return
        serverRow.removeAllViews()
        if (d.servers.size <= 1) {
            serverScroll.visibility = View.GONE
            return
        }
        serverScroll.visibility = View.VISIBLE
        d.servers.forEachIndexed { i, s ->
            val t = label(s.name, 13f, if (i == serverIndex) Colors.BG else Colors.TEXT, true)
            t.background = roundRect(if (i == serverIndex) Colors.ACCENT else Colors.SURFACE2, dp(16).toFloat())
            t.setPadding(dp(14), dp(7), dp(14), dp(7))
            val lp = LinearLayout.LayoutParams(WRAP, WRAP)
            lp.rightMargin = dp(8)
            t.layoutParams = lp
            t.setOnClickListener {
                serverIndex = i
                renderServers()
                renderEpisodes()
            }
            serverRow.addView(t)
        }
    }

    private fun renderEpisodes() {
        val d = detail ?: return
        grid.removeAllViews()
        val eps = d.servers.getOrNull(serverIndex)?.episodes ?: emptyList()
        if (eps.isEmpty()) {
            epLabel.visibility = View.GONE
            resumeBtn.visibility = View.GONE
            status.text = "Không có link phát"
            status.setOnClickListener(null)
            status.visibility = View.VISIBLE
            return
        }
        status.visibility = View.GONE
        epLabel.visibility = View.VISIBLE
        val landscape = resources.displayMetrics.widthPixels > resources.displayMetrics.heightPixels
        grid.columnCount = if (landscape) 8 else 4
        eps.forEachIndexed { i, ep ->
            val watched = Settings.isWatched(d.film.slug, ep.slug)
            val pr = Settings.getProgress(d.film.slug, ep.slug)
            val partial = pr != null && pr.pos > 0
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER_HORIZONTAL
            cell.background = roundRect(if (watched) Colors.SURFACE else Colors.SURFACE2, dp(10).toFloat(),
                if (watched) Colors.ACCENT else 0, if (watched) dp(1) else 0)
            cell.setPadding(dp(4), dp(9), dp(4), dp(7))
            val t = label(ep.name, 13f, if (watched) Colors.ACCENT else Colors.TEXT, watched)
            t.gravity = Gravity.CENTER
            t.maxLines = 1
            cell.addView(t, LinearLayout.LayoutParams(MATCH, WRAP))
            if (partial) {
                val time = label(fmtTime(pr!!.pos), 10f, Colors.SUB)
                time.gravity = Gravity.CENTER
                cell.addView(time, LinearLayout.LayoutParams(MATCH, WRAP))
                // Thanh tiến trình mảnh: phần đã xem / phần còn lại
                val bar = LinearLayout(this)
                bar.orientation = LinearLayout.HORIZONTAL
                bar.setBackgroundColor(0x33FFFFFF)
                val done = View(this)
                done.setBackgroundColor(Colors.ACCENT)
                val f = pr.fraction.coerceIn(0.02f, 1f)
                bar.addView(done, LinearLayout.LayoutParams(0, MATCH, f))
                bar.addView(View(this), LinearLayout.LayoutParams(0, MATCH, 1f - f))
                val bl = LinearLayout.LayoutParams(MATCH, dp(3))
                bl.topMargin = dp(4)
                bl.leftMargin = dp(6)
                bl.rightMargin = dp(6)
                cell.addView(bar, bl)
            }
            val lp = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f))
            lp.width = 0
            lp.setMargins(dp(3), dp(3), dp(3), dp(3))
            cell.setOnClickListener {
                EpisodePlayer.start(this, d.film, eps, i)
            }
            grid.addView(cell, lp)
        }

        // Nút "Tiếp tục xem" cho tập xem gần nhất
        val last = Settings.lastProgress(d.film.slug)
        val lastIdx = if (last == null) -1 else eps.indexOfFirst { it.slug == last.epSlug }
        if (last != null && lastIdx >= 0 && last.pos > 0) {
            resumeBtn.text = "▶ Tiếp tục: " + eps[lastIdx].name + " • " + fmtTime(last.pos) + " / " + fmtTime(last.dur)
            resumeBtn.setTextColor(Colors.ACCENT)
            resumeBtn.setOnClickListener { EpisodePlayer.start(this, d.film, eps, lastIdx) }
            resumeBtn.visibility = View.VISIBLE
        } else {
            resumeBtn.visibility = View.GONE
        }
    }
}
