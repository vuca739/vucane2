package com.example.phimlegacy

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class FollowPage(ctx: Context) : TabPage(ctx) {
    private val grid = FilmGridView(ctx)
    private val segFollow: TextView
    private val segWatched: TextView
    private var mode = 0

    init {
        setBackgroundColor(Colors.BG)
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL

        val seg = LinearLayout(ctx)
        seg.orientation = LinearLayout.HORIZONTAL
        seg.background = roundRect(Colors.SURFACE, ctx.dp(12).toFloat())
        seg.setPadding(ctx.dp(3), ctx.dp(3), ctx.dp(3), ctx.dp(3))
        segFollow = makeSeg(ctx, "Đang theo dõi", 0)
        segWatched = makeSeg(ctx, "Đã xem", 1)
        seg.addView(segFollow, LinearLayout.LayoutParams(0, WRAP, 1f))
        seg.addView(segWatched, LinearLayout.LayoutParams(0, WRAP, 1f))
        val sl = LinearLayout.LayoutParams(MATCH, WRAP)
        sl.setMargins(ctx.dp(12), ctx.dp(12), ctx.dp(12), ctx.dp(6))
        col.addView(seg, sl)

        grid.onSelect = { f -> DetailActivity.start(ctx, f.slug, f.name) }
        grid.onRefresh = {
            refresh()
            grid.setRefreshing(false)
        }
        col.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))
        addView(col, MATCH, MATCH)
        refresh()
    }

    private fun makeSeg(ctx: Context, text: String, m: Int): TextView {
        val t = ctx.label(text, 13.5f, Colors.TEXT, true)
        t.gravity = Gravity.CENTER
        t.setPadding(0, ctx.dp(8), 0, ctx.dp(8))
        t.setOnClickListener {
            mode = m
            refresh()
        }
        return t
    }

    private fun refresh() {
        for ((i, t) in listOf(segFollow, segWatched).withIndex()) {
            val on = i == mode
            t.background = if (on) roundRect(Colors.ACCENT, context.dp(10).toFloat()) else null
            t.setTextColor(if (on) Colors.BG else Colors.TEXT)
        }
        grid.films.clear()
        grid.films.addAll(if (mode == 0) Settings.follows() else Settings.history())
        grid.showResume = (mode == 1)
        grid.notifyChanged()
        grid.showStatus(if (grid.films.isEmpty()) "Chưa có phim nào" else null)
    }

    override fun onShow() {
        refresh()
    }
}
