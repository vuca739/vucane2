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
import android.widget.ScrollView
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
    private val years: List<Pair<String, String>> = run {
        val now = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        (now downTo 2000).map { it.toString() to it.toString() }
    }

    // Trạng thái bộ lọc kết hợp (giữ lại giữa các lần mở hộp thoại)
    private val selGenres = LinkedHashSet<String>()
    private var selCountry: String? = null
    private var selYear: String? = null
    private var selLang: String? = null
    private lateinit var searchBox: EditText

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
        searchBox = search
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
                    if (hasFilters()) runFilter() // đang chọn bộ lọc thì gộp luôn với từ khoá
                    else ListActivity.start(ctx, "Tìm: $kw", "films/search?keyword=" + URLEncoder.encode(kw, "UTF-8"), "Không tìm thấy phim", null)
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
        val filterBtn = ctx.label("⚙ Bộ lọc", 13f, Colors.BG, true)
        filterBtn.background = roundRect(Colors.ACCENT, ctx.dp(16).toFloat())
        filterBtn.setPadding(ctx.dp(14), ctx.dp(7), ctx.dp(14), ctx.dp(7))
        val fbl = LinearLayout.LayoutParams(WRAP, WRAP)
        fbl.rightMargin = ctx.dp(8)
        filterBtn.layoutParams = fbl
        filterBtn.setOnClickListener { showFilterDialog() }
        chips.addView(filterBtn)
        chips.addView(chip(ctx, "Thể loại") { pick("Thể loại", genres) { n, s -> ListActivity.start(ctx, n, "films/the-loai/$s", "Chưa có phim nào", null) } })
        chips.addView(chip(ctx, "Quốc gia") { pick("Quốc gia", countries) { n, s -> ListActivity.start(ctx, n, "films/quoc-gia/$s", "Chưa có phim nào", null) } })
        chips.addView(chip(ctx, "Năm") { pick("Năm phát hành", years) { n, y -> ListActivity.start(ctx, "Năm $n", "films/nam-phat-hanh/$y", "Chưa có phim nào", null) } })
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

    private fun hasFilters(): Boolean =
        selGenres.isNotEmpty() || selCountry != null || selYear != null || selLang != null

    /** Gom mọi tiêu chí đã chọn (+ từ khoá ở ô tìm kiếm) thành một lần lọc kết hợp */
    private fun runFilter() {
        val ctx = context
        val kw = searchBox.text.toString().trim()
        val paths = ArrayList<String>()
        val names = ArrayList<String>()
        if (kw.isNotEmpty()) {
            paths.add("films/search?keyword=" + URLEncoder.encode(kw, "UTF-8"))
            names.add("\"$kw\"")
        }
        for (g in selGenres) {
            paths.add("films/the-loai/$g")
            names.add(genres.first { it.second == g }.first)
        }
        selCountry?.let { c -> paths.add("films/quoc-gia/$c"); names.add(countries.first { it.second == c }.first) }
        selYear?.let { y -> paths.add("films/nam-phat-hanh/$y"); names.add(y) }
        val lang = selLang?.let { l -> languages.first { it.second == l }.first }
        if (lang != null) names.add(lang)
        val title = names.joinToString(" • ").ifEmpty { "Bộ lọc" }
        when {
            paths.isEmpty() -> ListActivity.start(ctx, title, "films/phim-moi-cap-nhat", "Chưa có phim nào", lang)
            paths.size == 1 -> ListActivity.start(ctx, title, paths[0], "Không có phim nào khớp", lang)
            else -> {
                // Lọc bằng trang lọc của web (nhanh): chỉ khi không có từ khoá và tối đa 1 thể loại (web chỉ nhận 1 mục mỗi nhóm)
                val web = ArrayList<Pair<String, String>>()
                if (kw.isEmpty() && selGenres.size <= 1) {
                    selGenres.firstOrNull()?.let { g -> web.add("Thể loại" to genres.first { it.second == g }.first) }
                    selCountry?.let { c -> web.add("Quốc gia" to countries.first { it.second == c }.first) }
                    selYear?.let { y -> web.add("Năm" to y) }
                }
                ListActivity.startMulti(ctx, title, paths, lang, if (web.size >= 2) web else null)
            }
        }
    }

    private fun showFilterDialog() {
        val c = context
        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(c.dp(16), c.dp(12), c.dp(16), c.dp(4))

        fun section(title: String, hint: String): FlowLayout {
            val head = c.label(title, 13f, Colors.ACCENT, true)
            head.setPadding(0, c.dp(12), 0, c.dp(2))
            col.addView(head)
            if (hint.isNotEmpty()) col.addView(c.label(hint, 11f, Colors.SUB))
            val flow = FlowLayout(c)
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = c.dp(6)
            col.addView(flow, lp)
            return flow
        }

        fun styleChip(t: TextView, on: Boolean) {
            t.background = if (on) roundRect(Colors.ACCENT, c.dp(14).toFloat()) else roundRect(Colors.SURFACE2, c.dp(14).toFloat())
            t.setTextColor(if (on) Colors.BG else Colors.TEXT)
        }

        // Một nhóm chip: multi = chọn nhiều, ngược lại bấm lại để bỏ chọn
        fun group(flow: FlowLayout, items: List<Pair<String, String>>, multi: Boolean,
                  isOn: (String) -> Boolean, toggle: (String) -> Unit) {
            val views = ArrayList<Pair<String, TextView>>()
            for ((name, slug) in items) {
                val t = c.label(name, 13f, Colors.TEXT)
                t.setPadding(c.dp(12), c.dp(6), c.dp(12), c.dp(6))
                styleChip(t, isOn(slug))
                t.setOnClickListener {
                    toggle(slug)
                    for ((sl, v) in views) styleChip(v, isOn(sl))
                }
                views.add(slug to t)
                flow.addView(t)
            }
        }

        group(section("Thể loại", "Chọn nhiều thể loại: phim phải có tất cả"), genres, true,
            { selGenres.contains(it) }, { if (!selGenres.remove(it)) selGenres.add(it) })
        group(section("Quốc gia", ""), countries, false,
            { selCountry == it }, { selCountry = if (selCountry == it) null else it })
        group(section("Năm phát hành", ""), years, false,
            { selYear == it }, { selYear = if (selYear == it) null else it })
        group(section("Ngôn ngữ", ""), languages, false,
            { selLang == it }, { selLang = if (selLang == it) null else it })
        col.addView(c.label("Từ khoá ở ô tìm kiếm phía trên (nếu có) cũng được gộp vào bộ lọc.", 11f, Colors.SUB).also {
            it.setPadding(0, c.dp(14), 0, c.dp(8))
        })

        val sv = ScrollView(c)
        sv.setBackgroundColor(Colors.SURFACE)
        sv.addView(col, MATCH, WRAP)
        AlertDialog.Builder(c)
            .setTitle("Bộ lọc kết hợp")
            .setView(sv)
            .setPositiveButton("Lọc") { _, _ -> runFilter() }
            .setNeutralButton("Xóa lọc") { _, _ ->
                selGenres.clear(); selCountry = null; selYear = null; selLang = null
            }
            .setNegativeButton("Hủy", null)
            .show()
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
