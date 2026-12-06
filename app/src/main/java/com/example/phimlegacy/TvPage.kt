package com.example.phimlegacy

import android.content.Context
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
import java.util.concurrent.Executors

class TvPage(ctx: Context) : TabPage(ctx) {
    private sealed class Item {
        class Header(val title: String) : Item()
        class Chan(val channel: Channel) : Item()
    }

    private companion object {
        const val UNKNOWN = 0
        const val CHECKING = 1
        const val OK = 2
        const val BAD = 3
        val GREEN = 0xFF3DDC84.toInt()
        val RED = 0xFFFF5252.toInt()
        val AMBER = 0xFFFFC107.toInt()
        val GREY = 0xFF5A607A.toInt()
    }

    private val allItems = ArrayList<Item>()   // toàn bộ (kèm tiêu đề nhóm)
    private val items = ArrayList<Item>()      // đang hiển thị (sau khi lọc "chỉ kênh sống")
    private val status = HashMap<String, Int>() // url -> trạng thái kiểm tra

    private val swipe = SwipeRefreshLayout(ctx)
    private val rv = RecyclerView(ctx)
    private val lm = GridLayoutManager(ctx, spanFor())
    private val msg = ctx.label("", 14f, Colors.SUB)
    private val summary = ctx.label("", 12.5f, Colors.SUB)
    private val checkBtn = ctx.label("Kiểm tra kênh", 13f, Colors.BG, true)
    private val liveOnlyBtn = ctx.label("Chỉ kênh sống", 13f, Colors.TEXT, true)
    private var loadedUrl: String? = null
    private var liveOnly = false
    private var checking = false
    private var checkToken = 0
    private val adapter = ChannelAdapter()
    private val checker = Executors.newFixedThreadPool(8)

    init {
        setBackgroundColor(Colors.BG)
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL

        // Thanh trên: thống kê + nút kiểm tra
        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(4))
        summary.maxLines = 2
        bar.addView(summary, LinearLayout.LayoutParams(0, WRAP, 1f))
        styleButton(liveOnlyBtn, false)
        liveOnlyBtn.setOnClickListener {
            liveOnly = !liveOnly
            styleButton(liveOnlyBtn, liveOnly)
            rebuildVisible()
        }
        val lp1 = LinearLayout.LayoutParams(WRAP, WRAP)
        lp1.rightMargin = ctx.dp(8)
        bar.addView(liveOnlyBtn, lp1)
        styleButton(checkBtn, true)
        checkBtn.setOnClickListener { if (checking) stopCheck() else startCheck() }
        bar.addView(checkBtn, LinearLayout.LayoutParams(WRAP, WRAP))
        col.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        lm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (items[position] is Item.Header) lm.spanCount else 1
        }
        rv.layoutManager = lm
        rv.adapter = adapter
        rv.setPadding(ctx.dp(8), 0, ctx.dp(8), ctx.dp(12))
        rv.clipToPadding = false
        swipe.setColorSchemeColors(Colors.ACCENT)
        swipe.setProgressBackgroundColorSchemeColor(Colors.SURFACE)
        swipe.setOnRefreshListener { reload() }
        swipe.addView(rv, MATCH, MATCH)
        col.addView(swipe, LinearLayout.LayoutParams(MATCH, 0, 1f))
        addView(col, MATCH, MATCH)

        msg.gravity = Gravity.CENTER
        msg.setPadding(ctx.dp(24), 0, ctx.dp(24), 0)
        msg.visibility = View.GONE
        addView(msg, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
        updateSummary()
    }

    /** 2 cột trên điện thoại dọc, 3–4 cột khi xoay ngang/máy tính bảng */
    private fun spanFor(): Int {
        val dm = resources.displayMetrics
        val w = dm.widthPixels / dm.density
        return (w / 170f).toInt().coerceIn(2, 4)
    }

    private fun styleButton(t: TextView, on: Boolean) {
        val c = t.context
        t.setPadding(c.dp(12), c.dp(7), c.dp(12), c.dp(7))
        if (t === checkBtn) {
            t.background = roundRect(if (checking) RED else Colors.ACCENT, c.dp(16).toFloat())
            t.setTextColor(if (checking) Colors.TEXT else Colors.BG)
        } else {
            t.background = if (on) roundRect(Colors.SURFACE2, c.dp(16).toFloat(), Colors.ACCENT, c.dp(1))
            else roundRect(Colors.SURFACE2, c.dp(16).toFloat())
            t.setTextColor(if (on) Colors.ACCENT else Colors.TEXT)
        }
    }

    override fun onShow() {
        if (loadedUrl != Settings.m3uUrl) reload()
    }

    private fun setMsg(t: String?) {
        if (t.isNullOrEmpty()) {
            msg.visibility = View.GONE
        } else {
            msg.text = t
            msg.visibility = View.VISIBLE
        }
    }

    private fun reload() {
        stopCheck()
        val url = Settings.m3uUrl
        loadedUrl = url
        allItems.clear()
        items.clear()
        status.clear()
        adapter.notifyDataSetChanged()
        updateSummary()
        setMsg(null)
        swipe.isRefreshing = true
        Api.background {
            try {
                val text = Api.httpGet(url)
                val groups = M3u.parse(text)
                Api.post {
                    swipe.isRefreshing = false
                    if (loadedUrl != url) return@post
                    for ((g, chans) in groups) {
                        allItems.add(Item.Header(g))
                        for (c in chans) allItems.add(Item.Chan(c))
                    }
                    rebuildVisible()
                    if (groups.isEmpty()) setMsg("Không đọc được kênh nào từ link M3U")
                }
            } catch (e: Exception) {
                Api.post {
                    swipe.isRefreshing = false
                    setMsg((e.message ?: "Lỗi tải dữ liệu") + "\nKéo xuống để thử lại")
                }
            }
        }
    }

    /** Dựng lại danh sách hiển thị; khi bật "Chỉ kênh sống" thì ẩn kênh đỏ/chưa kiểm tra và nhóm rỗng */
    private fun rebuildVisible() {
        items.clear()
        if (!liveOnly) {
            items.addAll(allItems)
        } else {
            var header: Item.Header? = null
            for (it in allItems) {
                if (it is Item.Header) {
                    header = it
                } else if (it is Item.Chan && status[it.channel.url] == OK) {
                    if (header != null) {
                        items.add(header)
                        header = null
                    }
                    items.add(it)
                }
            }
        }
        adapter.notifyDataSetChanged()
        updateSummary()
        if (allItems.isNotEmpty() && items.isEmpty() && liveOnly) setMsg("Chưa có kênh nào xác nhận xem được.\nBấm \"Kiểm tra kênh\" trước.")
        else if (items.isNotEmpty()) setMsg(null)
    }

    private fun channels(): List<Channel> = allItems.filterIsInstance<Item.Chan>().map { it.channel }

    private fun updateSummary() {
        val chans = channels()
        var ok = 0
        var bad = 0
        for (c in chans) when (status[c.url]) {
            OK -> ok++
            BAD -> bad++
        }
        val rest = chans.size - ok - bad
        if (chans.isEmpty()) {
            summary.text = ""
        } else {
            // Dùng chấm "●" tô màu thay vì emoji để máy Android cũ vẫn hiển thị đúng
            val sb = android.text.SpannableStringBuilder()
            fun dot(color: Int, text: String) {
                val st = sb.length
                sb.append("●")
                sb.setSpan(android.text.style.ForegroundColorSpan(color), st, st + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.append(" ").append(text).append("   ")
            }
            dot(GREEN, "$ok")
            dot(RED, "$bad")
            dot(GREY, "$rest chưa kiểm tra")
            sb.append("• ${chans.size} kênh")
            summary.text = sb
        }
        checkBtn.text = if (checking) "Dừng" else "Kiểm tra kênh"
        styleButton(checkBtn, true)
    }

    private fun startCheck() {
        val todo = channels().filter { status[it.url] != OK && status[it.url] != BAD }
        // Kiểm tra lại cả kênh đỏ nếu tất cả đã có kết quả
        val list = if (todo.isEmpty()) channels().filter { status[it.url] == BAD } else todo
        if (list.isEmpty()) return
        checking = true
        val my = ++checkToken
        val seen = HashSet<String>()
        for (c in list) {
            if (!seen.add(c.url)) continue
            status[c.url] = CHECKING
            checker.execute {
                if (my != checkToken) return@execute
                val ok = Api.probeChannel(c.url)
                Api.post {
                    if (my != checkToken) return@post
                    status[c.url] = if (ok) OK else BAD
                    onResult(my)
                }
            }
        }
        adapter.notifyDataSetChanged()
        updateSummary()
    }

    private var pendingRefresh = false

    private fun onResult(my: Int) {
        // Gom cập nhật giao diện để không giật khi hàng trăm kênh trả về cùng lúc
        if (!pendingRefresh) {
            pendingRefresh = true
            postDelayed({
                pendingRefresh = false
                if (liveOnly) rebuildVisible() else {
                    adapter.notifyDataSetChanged()
                    updateSummary()
                }
            }, 400)
        }
        if (status.values.none { it == CHECKING }) {
            checking = false
            if (liveOnly) rebuildVisible() else {
                adapter.notifyDataSetChanged()
                updateSummary()
            }
        }
    }

    private fun stopCheck() {
        if (!checking) return
        checking = false
        checkToken++
        for (k in status.keys.toList()) if (status[k] == CHECKING) status[k] = UNKNOWN
        adapter.notifyDataSetChanged()
        updateSummary()
    }

    /** Kiểm tra lại riêng một kênh (chạm vào chấm tròn) */
    private fun checkOne(c: Channel) {
        if (status[c.url] == CHECKING) return
        status[c.url] = CHECKING
        adapter.notifyDataSetChanged()
        val my = checkToken
        checker.execute {
            val ok = Api.probeChannel(c.url)
            Api.post {
                if (my != checkToken && checking) return@post
                status[c.url] = if (ok) OK else BAD
                if (liveOnly) rebuildVisible() else {
                    adapter.notifyDataSetChanged()
                    updateSummary()
                }
            }
        }
    }

    private inner class ChannelAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount(): Int = items.size
        override fun getItemViewType(position: Int): Int = if (items[position] is Item.Header) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val c = parent.context
            if (viewType == 0) {
                val t = c.label("", 13f, Colors.ACCENT, true)
                t.setPadding(c.dp(8), c.dp(16), c.dp(8), c.dp(6))
                t.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                return object : RecyclerView.ViewHolder(t) {}
            }
            // Thẻ kênh: [logo] [tên (tối đa 2 dòng)] [chấm trạng thái]
            val card = LinearLayout(c)
            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.CENTER_VERTICAL
            card.background = roundRect(Colors.SURFACE, c.dp(10).toFloat())
            card.setPadding(c.dp(8), c.dp(8), c.dp(4), c.dp(8))
            val lp = RecyclerView.LayoutParams(MATCH, c.dp(60))
            lp.setMargins(c.dp(3), c.dp(3), c.dp(3), c.dp(3))
            card.layoutParams = lp
            val logo = ImageView(c)
            logo.scaleType = ImageView.ScaleType.FIT_CENTER
            logo.background = roundRect(Colors.SURFACE2, c.dp(6).toFloat())
            logo.setPadding(c.dp(3), c.dp(3), c.dp(3), c.dp(3))
            card.addView(logo, LinearLayout.LayoutParams(c.dp(40), c.dp(40)))
            val name = c.label("", 13f, Colors.TEXT)
            name.setPadding(c.dp(8), 0, c.dp(2), 0)
            name.maxLines = 2
            name.ellipsize = android.text.TextUtils.TruncateAt.END
            card.addView(name, LinearLayout.LayoutParams(0, WRAP, 1f))
            // Vùng chạm rộng quanh chấm để dễ bấm kiểm tra lại
            val dotBox = FrameLayout(c)
            val dot = View(c)
            dotBox.addView(dot, FrameLayout.LayoutParams(c.dp(12), c.dp(12), Gravity.CENTER))
            card.addView(dotBox, LinearLayout.LayoutParams(c.dp(32), c.dp(40)))
            return object : RecyclerView.ViewHolder(card) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = items[position]
            if (item is Item.Header) {
                (holder.itemView as TextView).text = item.title.uppercase()
            } else if (item is Item.Chan) {
                val card = holder.itemView as LinearLayout
                val ch = item.channel
                ImageLoader.load(ch.logo, card.getChildAt(0) as ImageView)
                (card.getChildAt(1) as TextView).text = ch.name
                val dotBox = card.getChildAt(2) as FrameLayout
                val color = when (status[ch.url]) {
                    OK -> GREEN
                    BAD -> RED
                    CHECKING -> AMBER
                    else -> GREY
                }
                dotBox.getChildAt(0).background = circle(color)
                dotBox.setOnClickListener { checkOne(ch) }
                card.setOnClickListener {
                    val act = context as? android.app.Activity
                    if (act != null) EpisodePlayer.launchStream(act, ch.url, null, ch.name, false, null, null)
                }
            }
        }
    }
}
