package com.example.phimlegacy

import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.net.URLEncoder

class HomePage(ctx: Context) : TabPage(ctx) {

    private class Row(val title: String, val path: String) {
        val films = ArrayList<Film>()
        lateinit var adapter: PosterAdapter
    }

    private val genres = listOf(
        "Hành động" to "hanh-dong", "Tình cảm" to "tinh-cam", "Hài hước" to "hai-huoc",
        "Cổ trang" to "co-trang", "Tâm lý" to "tam-ly", "Hình sự" to "hinh-su",
        "Kinh dị" to "kinh-di", "Viễn tưởng" to "vien-tuong", "Phiêu lưu" to "phieu-luu",
        "Hoạt hình" to "hoat-hinh", "Chiến tranh" to "chien-tranh", "Bí ẩn" to "bi-an"
    )
    private val countries = listOf(
        "Việt Nam" to "viet-nam", "Hàn Quốc" to "han-quoc", "Trung Quốc" to "trung-quoc",
        "Âu Mỹ" to "au-my", "Nhật Bản" to "nhat-ban", "Thái Lan" to "thai-lan",
        "Ấn Độ" to "an-do", "Hồng Kông" to "hong-kong", "Đài Loan" to "dai-loan"
    )
    private val languages = listOf("Vietsub" to "vietsub", "Thuyết minh" to "thuyet-minh", "Lồng tiếng" to "long-tieng")

    private val rows = listOf(
        Row("Mới cập nhật", "films/phim-moi-cap-nhat"),
        Row("Phim lẻ", "films/danh-sach/phim-le"),
        Row("Phim bộ", "films/danh-sach/phim-bo"),
        Row("TV Shows", "films/danh-sach/tv-shows"),
        Row("Hoạt hình", "films/the-loai/hoat-hinh")
    )

    private val swipe = SwipeRefreshLayout(ctx)
    private val list = RecyclerView(ctx)
    private val statusLabel = ctx.label("", 14f, Colors.SUB)
    private lateinit var rowsAdapter: RowsAdapter
    private var loadedBase: String? = null

    init {
        setBackgroundColor(Colors.BG)
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL

        // Ô tìm kiếm
        val search = EditText(ctx)
        search.hint = "Tìm phim"
        search.setHintTextColor(Colors.SUB)
        search.setTextColor(Colors.TEXT)
        search.textSize = 15f
        search.setSingleLine(true)
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.background = roundRect(Colors.SURFACE, ctx.dp(12).toFloat())
        search.setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(14), ctx.dp(10))
        search.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val kw = v.text.toString().trim()
                if (kw.isNotEmpty()) {
                    hideKeyboard(v)
                    ListActivity.start(ctx, "Tìm: $kw", "films/search?keyword=" + URLEncoder.encode(kw, "UTF-8"), "Không tìm thấy phim", null)
                }
                true
            } else false
        }
        val sl = LinearLayout.LayoutParams(MATCH, WRAP)
        sl.setMargins(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(6))
        col.addView(search, sl)

        // Chip lọc
        val chips = LinearLayout(ctx)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.setPadding(ctx.dp(12), 0, ctx.dp(12), ctx.dp(6))
        chips.addView(chip(ctx, "Thể loại") { pick("Thể loại", genres) { n, s -> ListActivity.start(ctx, n, "films/the-loai/$s", "Chưa có phim nào", null) } })
        chips.addView(chip(ctx, "Quốc gia") { pick("Quốc gia", countries) { n, s -> ListActivity.start(ctx, n, "films/quoc-gia/$s", "Chưa có phim nào", null) } })
        chips.addView(chip(ctx, "Ngôn ngữ") { pick("Ngôn ngữ", languages) { n, _ -> ListActivity.start(ctx, n, "films/phim-moi-cap-nhat", "Chưa có phim nào", n) } })
        val hs = HorizontalScrollView(ctx)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(chips)
        col.addView(hs, LinearLayout.LayoutParams(MATCH, WRAP))

        // Danh sách các hàng carousel
        rowsAdapter = RowsAdapter()
        for (r in rows) {
            r.adapter = PosterAdapter(r.films, true) { f -> DetailActivity.start(ctx, f.slug, f.name) }
        }
        list.layoutManager = LinearLayoutManager(ctx)
        list.adapter = rowsAdapter
        swipe.setColorSchemeColors(Colors.ACCENT)
        swipe.setProgressBackgroundColorSchemeColor(Colors.SURFACE)
        swipe.setOnRefreshListener { load() }
        swipe.addView(list, MATCH, MATCH)
        col.addView(swipe, LinearLayout.LayoutParams(MATCH, 0, 1f))
        addView(col, MATCH, MATCH)

        statusLabel.gravity = Gravity.CENTER
        statusLabel.setPadding(ctx.dp(24), 0, ctx.dp(24), 0)
        statusLabel.visibility = View.GONE
        addView(statusLabel, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
    }

    private fun chip(ctx: Context, text: String, onClick: () -> Unit): TextView {
        val t = ctx.label("$text ▾", 13f, Colors.TEXT)
        t.background = roundRect(Colors.SURFACE2, ctx.dp(16).toFloat())
        t.setPadding(ctx.dp(14), ctx.dp(7), ctx.dp(14), ctx.dp(7))
        val lp = LinearLayout.LayoutParams(WRAP, WRAP)
        lp.rightMargin = ctx.dp(8)
        t.layoutParams = lp
        t.setOnClickListener { onClick() }
        return t
    }

    private fun pick(title: String, items: List<Pair<String, String>>, onPick: (String, String) -> Unit) {
        val names = items.map { it.first }.toTypedArray()
        AlertDialog.Builder(context)
            .setTitle(title)
            .setItems(names) { _, which -> onPick(items[which].first, items[which].second) }
            .setNegativeButton("Hủy", null)
            .show()
    }

    override fun onShow() {
        if (loadedBase != Settings.apiBase) load()
        else for (r in rows) r.adapter.notifyDataSetChanged() // cập nhật nhãn "Đã xem"
    }

    private fun load() {
        loadedBase = Settings.apiBase
        statusLabel.visibility = View.GONE
        swipe.isRefreshing = true
        var pending = rows.size
        var ok = 0
        var lastErr: String? = null
        for (r in rows) {
            Api.films(r.path, 1) { res, err ->
                pending -= 1
                if (res != null) {
                    ok += 1
                    r.films.clear()
                    r.films.addAll(res.films)
                    r.adapter.notifyDataSetChanged()
                } else {
                    lastErr = err
                }
                if (pending == 0) {
                    swipe.isRefreshing = false
                    if (ok == 0) {
                        statusLabel.text = (lastErr ?: "Lỗi tải dữ liệu") + "\nKiểm tra địa chỉ API trong Cài đặt, kéo xuống để thử lại"
                        statusLabel.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    private inner class RowsAdapter : RecyclerView.Adapter<RowsAdapter.VH>() {
        inner class VH(val box: LinearLayout, val title: TextView, val more: TextView, val inner: RecyclerView) :
            RecyclerView.ViewHolder(box)

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val c = parent.context
            val box = LinearLayout(c)
            box.orientation = LinearLayout.VERTICAL
            box.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
            val head = LinearLayout(c)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = Gravity.CENTER_VERTICAL
            head.setPadding(c.dp(14), c.dp(10), c.dp(14), c.dp(2))
            val t = c.label("", 17f, Colors.TEXT, true)
            head.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
            val more = c.label("Xem thêm ›", 13f, Colors.ACCENT)
            head.addView(more, LinearLayout.LayoutParams(WRAP, WRAP))
            box.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
            val inner = RecyclerView(c)
            inner.layoutManager = LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false)
            inner.setPadding(c.dp(9), 0, c.dp(9), 0)
            inner.clipToPadding = false
            box.addView(inner, LinearLayout.LayoutParams(MATCH, WRAP))
            return VH(box, t, more, inner)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val r = rows[position]
            holder.title.text = r.title
            holder.inner.adapter = r.adapter
            holder.more.setOnClickListener { ListActivity.start(holder.box.context, r.title, r.path, "Chưa có phim nào", null) }
        }
    }
}
