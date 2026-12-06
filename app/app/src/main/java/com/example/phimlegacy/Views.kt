package com.example.phimlegacy

import android.content.Context
import android.content.res.Configuration
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

/** ImageView tỉ lệ poster 2:3 */
class RatioImage(ctx: Context) : ImageView(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * 1.5f).toInt())
    }
}

class PosterCell(ctx: Context) : LinearLayout(ctx) {
    private val img = RatioImage(ctx)
    private val title = ctx.label("", 12f, Colors.TEXT)
    private val badge = ctx.label("", 10f, Colors.BG, true)
    private val watched = ctx.label("Đã xem", 10f, Colors.TEXT, true)

    init {
        orientation = LinearLayout.VERTICAL
        setPadding(ctx.dp(5), ctx.dp(5), ctx.dp(5), ctx.dp(5))

        val frame = FrameLayout(ctx)
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        img.background = roundRect(Colors.SURFACE, ctx.dp(8).toFloat())
        img.clipToOutline = true
        frame.addView(img, FrameLayout.LayoutParams(MATCH, WRAP))

        badge.background = roundRect(Colors.ACCENT, ctx.dp(6).toFloat())
        badge.setPadding(ctx.dp(6), ctx.dp(2), ctx.dp(6), ctx.dp(2))
        badge.maxLines = 1
        val bl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END)
        bl.setMargins(0, ctx.dp(5), ctx.dp(5), 0)
        frame.addView(badge, bl)

        watched.background = roundRect(0xB3000000.toInt(), ctx.dp(6).toFloat())
        watched.setPadding(ctx.dp(6), ctx.dp(2), ctx.dp(6), ctx.dp(2))
        watched.maxLines = 1
        watched.ellipsize = android.text.TextUtils.TruncateAt.END
        val wl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START)
        wl.setMargins(ctx.dp(5), 0, 0, ctx.dp(5))
        frame.addView(watched, wl)

        addView(frame, LinearLayout.LayoutParams(MATCH, WRAP))
        title.maxLines = 2
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setPadding(0, ctx.dp(4), 0, 0)
        addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    fun set(f: Film) {
        title.text = f.name
        val b = if (f.current.isNotEmpty()) f.current else f.quality
        badge.text = b
        badge.visibility = if (b.isEmpty()) View.GONE else View.VISIBLE
        if (Settings.hasWatched(f.slug)) {
            // Hiện tập + thời điểm xem dở nếu có, ví dụ "Tập 3 • 12:30"
            val lp = Settings.lastProgress(f.slug)
            watched.text = if (lp != null && lp.pos > 0) {
                (if (lp.epName.isNotEmpty()) lp.epName + " • " else "") + fmtTime(lp.pos)
            } else "Đã xem"
            watched.visibility = View.VISIBLE
        } else {
            watched.visibility = View.GONE
        }
        ImageLoader.load(f.thumb, img)
    }
}

class PosterAdapter(
    private val items: List<Film>,
    private val carousel: Boolean,
    private val onSelect: (Film) -> Unit
) : RecyclerView.Adapter<PosterAdapter.VH>() {

    class VH(val cell: PosterCell) : RecyclerView.ViewHolder(cell)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val c = PosterCell(parent.context)
        c.layoutParams = if (carousel) RecyclerView.LayoutParams(parent.context.dp(116), WRAP)
        else RecyclerView.LayoutParams(MATCH, WRAP)
        return VH(c)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val f = items[position]
        holder.cell.set(f)
        holder.cell.setOnClickListener { onSelect(f) }
    }
}

/** Lưới poster có kéo-để-tải-lại, tự tải thêm khi cuộn, và dòng trạng thái */
class FilmGridView(ctx: Context) : FrameLayout(ctx) {
    val films = ArrayList<Film>()
    var onSelect: ((Film) -> Unit)? = null
    var onRefresh: (() -> Unit)? = null
    var onLoadMore: (() -> Unit)? = null

    private val swipe = SwipeRefreshLayout(ctx)
    private val rv = RecyclerView(ctx)
    private val status = ctx.label("", 14f, Colors.SUB)
    private val adapter = PosterAdapter(films, false) { f -> onSelect?.invoke(f) }
    private val lm = GridLayoutManager(ctx, spanFor())

    init {
        rv.layoutManager = lm
        rv.adapter = adapter
        rv.setPadding(ctx.dp(6), ctx.dp(4), ctx.dp(6), ctx.dp(12))
        rv.clipToPadding = false
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && lm.findLastVisibleItemPosition() >= adapter.itemCount - 6) onLoadMore?.invoke()
            }
        })
        swipe.setColorSchemeColors(Colors.ACCENT)
        swipe.setProgressBackgroundColorSchemeColor(Colors.SURFACE)
        swipe.setOnRefreshListener { onRefresh?.invoke() }
        swipe.addView(rv, MATCH, MATCH)
        addView(swipe, MATCH, MATCH)

        status.gravity = Gravity.CENTER
        status.setPadding(ctx.dp(24), 0, ctx.dp(24), 0)
        status.visibility = View.GONE
        addView(status, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
    }

    private fun spanFor(): Int {
        val dm = resources.displayMetrics
        val w = dm.widthPixels / dm.density
        return Math.max(3, (w / 116f).toInt())
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        lm.spanCount = spanFor()
    }

    fun setRefreshing(b: Boolean) {
        swipe.isRefreshing = b
    }

    fun showStatus(text: String?) {
        if (text.isNullOrEmpty()) {
            status.visibility = View.GONE
        } else {
            status.text = text
            status.visibility = View.VISIBLE
        }
    }

    fun notifyChanged() {
        adapter.notifyDataSetChanged()
    }
}
