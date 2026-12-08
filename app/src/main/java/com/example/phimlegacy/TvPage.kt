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

/**
 * Tab Truyền hình.
 * - Tự kiểm tra các kênh đang hiện trên màn hình (cộng thêm một đoạn phía dưới), kéo tới đâu kiểm tra tới đó.
 * - Nút "Kiểm tra tất cả" mới quét toàn bộ danh sách.
 * - Kết quả được nhớ 6 giờ để lần sau vào app là có màu sẵn.
 */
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
        const val TTL_MS = 6L * 60 * 60 * 1000
        const val AHEAD = 18   // số mục kiểm tra trước phía dưới màn hình
        const val BEHIND = 6   // số mục phía trên
        val GREEN = 0xFF3DDC84.toInt()
        val RED = 0xFFFF5252.toInt()
        val AMBER = 0xFFFFC107.toInt()
        val GREY = 0xFF5A607A.toInt()
    }

    private val allItems = ArrayList<Item>()   // toàn bộ (kèm tiêu đề nhóm)
    private val items = ArrayList<Item>()      // đang hiển thị
    private val status = HashMap<String, Int>() // url -> trạng thái
    private val stamp = HashMap<String, Long>() // url -> lúc kiểm tra xong
    private val dirty = HashSet<String>()

    @Volatile private var urlIndex: Map<String, Int> = HashMap()
    @Volatile private var winFirst = 0
    @Volatile private var winLast = 0

    private val swipe = SwipeRefreshLayout(ctx)
    private val rv = RecyclerView(ctx)
    private val lm = GridLayoutManager(ctx, spanFor())
    private val msg = ctx.label("", 14f, Colors.SUB)
    private val summary = ctx.label("", 12.5f, Colors.SUB)
    private val checkBtn = ctx.label("Kiểm tra tất cả", 13f, Colors.BG, true)
    private val hideBtn = ctx.label("Ẩn kênh lỗi", 13f, Colors.TEXT, true)
    private var loadedUrl: String? = null
    private var hideBad = Settings.tvHideBad
    private var fullChecking = false
    private var fullRemaining = 0
    private var fullTotal = 0
    private var fullToken = 0
    private var loadToken = 0
    private var flushScheduled = false
    private var lazyScheduled = false
    private var lastPersist = 0L
    private val adapter = ChannelAdapter()
    private val fullPool = Executors.newFixedThreadPool(8)
    private val lazyPool = Executors.newFixedThreadPool(4)

    init {
        setBackgroundColor(Colors.BG)
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(4))
        summary.maxLines = 2
        bar.addView(summary, LinearLayout.LayoutParams(0, WRAP, 1f))
        hideBtn.setOnClickListener {
            hideBad = !hideBad
            Settings.tvHideBad = hideBad
            styleButtons()
            rebuildVisible()
            scheduleLazy()
        }
        val lp1 = LinearLayout.LayoutParams(WRAP, WRAP)
        lp1.rightMargin = ctx.dp(8)
        bar.addView(hideBtn, lp1)
        checkBtn.setOnClickListener { if (fullChecking) stopFull() else startFull() }
        bar.addView(checkBtn, LinearLayout.LayoutParams(WRAP, WRAP))
        col.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        lm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (items[position] is Item.Header) lm.spanCount else 1
        }
        rv.layoutManager = lm
        rv.adapter = adapter
        rv.itemAnimator = null
        rv.setPadding(ctx.dp(8), 0, ctx.dp(8), ctx.dp(12))
        rv.clipToPadding = false
        // Kéo tới đâu kiểm tra tới đó
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) scheduleLazy()
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) scheduleLazy()
            }
        })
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
        styleButtons()
        updateSummary()
    }

    /** 2 cột trên điện thoại dọc, 3–4 cột khi xoay ngang/máy tính bảng */
    private fun spanFor(): Int {
        val dm = resources.displayMetrics
        val w = dm.widthPixels / dm.density
        return (w / 170f).toInt().coerceIn(2, 4)
    }

    private fun styleButtons() {
        val c = context
        checkBtn.setPadding(c.dp(12), c.dp(7), c.dp(12), c.dp(7))
        checkBtn.background = roundRect(if (fullChecking) RED else Colors.ACCENT, c.dp(16).toFloat())
        checkBtn.setTextColor(if (fullChecking) Colors.TEXT else Colors.BG)
        checkBtn.text = if (fullChecking) "Dừng ($fullRemaining)" else "Kiểm tra tất cả"
        hideBtn.setPadding(c.dp(12), c.dp(7), c.dp(12), c.dp(7))
        hideBtn.background = if (hideBad) roundRect(Colors.SURFACE2, c.dp(16).toFloat(), Colors.ACCENT, c.dp(1))
        else roundRect(Colors.SURFACE2, c.dp(16).toFloat())
        hideBtn.setTextColor(if (hideBad) Colors.ACCENT else Colors.TEXT)
    }

    override fun onShow() {
        if (loadedUrl != Settings.m3uUrl) reload() else {
            if (allItems.isNotEmpty()) rebuildVisible() // cập nhật mục "Vừa xem" sau khi xem xong
            syncFromDisk()
            scheduleLazy()
        }
    }

    /** Lấy kết quả mới hơn đã lưu (ví dụ vừa xem một kênh đỏ mà phát được thì chuyển thành xanh) */
    private fun syncFromDisk() {
        val my = loadToken
        Api.background {
            val disk = Settings.tvStatus()
            Api.post {
                if (my != loadToken) return@post
                var changed = false
                for (c in channels()) {
                    val d = disk[c.url] ?: continue
                    if (d.second > (stamp[c.url] ?: 0L)) {
                        status[c.url] = if (d.first) OK else BAD
                        stamp[c.url] = d.second
                        changed = true
                    }
                }
                if (changed) rebuildVisible()
            }
        }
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
        stopFull()
        val url = Settings.m3uUrl
        loadedUrl = url
        val my = ++loadToken
        allItems.clear()
        items.clear()
        status.clear()
        stamp.clear()
        dirty.clear()
        urlIndex = HashMap()
        adapter.notifyDataSetChanged()
        updateSummary()
        setMsg(null)
        swipe.isRefreshing = true
        Api.background {
            try {
                val text = Api.httpGet(url)
                val groups = M3u.parse(text)
                val cached = Settings.tvStatus()
                Api.post {
                    swipe.isRefreshing = false
                    if (my != loadToken) return@post
                    val now = System.currentTimeMillis()
                    for ((g, chans) in groups) {
                        allItems.add(Item.Header(g))
                        for (c in chans) {
                            allItems.add(Item.Chan(c))
                            // Dùng lại kết quả kiểm tra còn mới (dưới 6 giờ)
                            val old = cached[c.url]
                            if (old != null && now - old.second < TTL_MS) {
                                status[c.url] = if (old.first) OK else BAD
                                stamp[c.url] = old.second
                            }
                        }
                    }
                    rebuildVisible()
                    if (groups.isEmpty()) setMsg("Không đọc được kênh nào từ link M3U")
                    // Vừa vào là kiểm tra luôn các kênh đang hiện
                    rv.postDelayed({ lazyCheck() }, 300)
                }
            } catch (e: Exception) {
                Api.post {
                    swipe.isRefreshing = false
                    if (my != loadToken) return@post
                    setMsg((e.message ?: "Lỗi tải dữ liệu") + "\nKéo xuống để thử lại")
                }
            }
        }
    }

    /** Dựng lại danh sách hiển thị; khi bật "Ẩn kênh lỗi" thì bỏ kênh đỏ và nhóm rỗng */
    private fun rebuildVisible() {
        items.clear()
        // Mục "Vừa xem" ở đầu danh sách
        val recent = Settings.tvRecent().filter { !hideBad || status[it.url] != BAD }
        if (recent.isNotEmpty()) {
            items.add(Item.Header("Vừa xem"))
            for (r in recent) items.add(Item.Chan(r))
        }
        if (!hideBad) {
            items.addAll(allItems)
        } else {
            var header: Item.Header? = null
            for (it in allItems) {
                if (it is Item.Header) {
                    header = it
                } else if (it is Item.Chan && status[it.channel.url] != BAD) {
                    if (header != null) {
                        items.add(header)
                        header = null
                    }
                    items.add(it)
                }
            }
        }
        val idx = HashMap<String, Int>()
        for ((i, it) in items.withIndex()) if (it is Item.Chan && !idx.containsKey(it.channel.url)) idx[it.channel.url] = i
        urlIndex = idx
        adapter.notifyDataSetChanged()
        updateSummary()
        if (allItems.isNotEmpty() && items.isEmpty()) setMsg("Tất cả kênh đều lỗi.\nTắt \"Ẩn kênh lỗi\" để xem lại danh sách.")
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
        styleButtons()
    }

    // ---------- Kiểm tra theo màn hình (tự động) ----------

    private fun scheduleLazy() {
        if (lazyScheduled) return
        lazyScheduled = true
        postDelayed({
            lazyScheduled = false
            lazyCheck()
        }, 150)
    }

    /** Kiểm tra các kênh chưa có kết quả trong vùng đang nhìn thấy (+ một đoạn phía dưới) */
    private fun lazyCheck() {
        if (items.isEmpty()) return
        val first = lm.findFirstVisibleItemPosition()
        val last = lm.findLastVisibleItemPosition()
        if (first < 0 || last < 0) {
            rv.postDelayed({ lazyCheck() }, 300) // danh sách chưa dựng xong
            return
        }
        val from = Math.max(0, first - BEHIND)
        val to = Math.min(items.size - 1, last + AHEAD)
        winFirst = from
        winLast = to
        val my = loadToken
        for (pos in from..to) {
            val it = items[pos] as? Item.Chan ?: continue
            val url = it.channel.url
            val st = status[url] ?: UNKNOWN
            if (st != UNKNOWN) continue
            status[url] = CHECKING
            adapter.notifyItemChanged(pos, "dot")
            lazyPool.execute {
                // Đã cuộn đi chỗ khác trước khi tới lượt thì bỏ qua, khi nào cuộn lại sẽ kiểm tra sau
                val idx = urlIndex[url]
                if (idx == null || idx < winFirst || idx > winLast) {
                    Api.post {
                        if (my == loadToken && status[url] == CHECKING) {
                            status[url] = UNKNOWN
                            markDirty(url)
                        }
                    }
                    return@execute
                }
                val ok = Api.probeChannel(url)
                Api.post {
                    if (my != loadToken) return@post
                    setResult(url, ok)
                }
            }
        }
    }

    private fun setResult(url: String, ok: Boolean) {
        status[url] = if (ok) OK else BAD
        stamp[url] = System.currentTimeMillis()
        markDirty(url)
    }

    private fun markDirty(url: String) {
        dirty.add(url)
        if (flushScheduled) return
        flushScheduled = true
        // Gom cập nhật giao diện để không giật khi nhiều kênh trả kết quả cùng lúc
        postDelayed({
            flushScheduled = false
            flush()
        }, 350)
    }

    private fun flush() {
        val urls = ArrayList(dirty)
        dirty.clear()
        if (hideBad) {
            rebuildVisible()
        } else {
            for (u in urls) {
                val i = urlIndex[u] ?: continue
                adapter.notifyItemChanged(i, "dot")
            }
            updateSummary()
        }
        maybePersist(false)
    }

    private fun maybePersist(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPersist < 4000) return
        lastPersist = now
        val snap = HashMap<String, Pair<Boolean, Long>>()
        for ((u, st) in status) {
            if (st == OK || st == BAD) snap[u] = Pair(st == OK, stamp[u] ?: now)
        }
        Api.background {
            // Gộp với dữ liệu trên đĩa: bản nào mới hơn thì thắng (tránh ghi đè kết quả vừa xem kênh)
            val disk = Settings.tvStatus()
            val merged = HashMap<String, Pair<Boolean, Long>>()
            for ((u, d) in disk) if (now - d.second < TTL_MS) merged[u] = d
            for ((u, v) in snap) {
                val d = merged[u]
                if (d == null || v.second >= d.second) merged[u] = v
            }
            Settings.saveTvStatus(merged)
        }
    }

    // ---------- Kiểm tra toàn bộ (bấm nút) ----------

    private fun startFull() {
        val seen = HashSet<String>()
        val list = channels().filter { seen.add(it.url) }
        if (list.isEmpty()) return
        fullChecking = true
        val my = ++fullToken
        fullTotal = list.size
        fullRemaining = list.size
        val myLoad = loadToken
        for (c in list) {
            // Kênh đã có màu thì giữ màu cũ cho tới khi có kết quả mới
            if ((status[c.url] ?: UNKNOWN) == UNKNOWN) status[c.url] = CHECKING
            fullPool.execute {
                if (my != fullToken) return@execute
                val ok = Api.probeChannel(c.url)
                Api.post {
                    if (my != fullToken || myLoad != loadToken) return@post
                    setResult(c.url, ok)
                    fullRemaining -= 1
                    if (fullRemaining <= 0) {
                        fullChecking = false
                        maybePersist(true)
                    }
                    styleButtons()
                }
            }
        }
        adapter.notifyDataSetChanged()
        updateSummary()
    }

    private fun stopFull() {
        if (!fullChecking) return
        fullChecking = false
        fullToken++
        for (k in status.keys.toList()) if (status[k] == CHECKING) status[k] = UNKNOWN
        maybePersist(true)
        adapter.notifyDataSetChanged()
        updateSummary()
        scheduleLazy()
    }

    /** Kiểm tra lại riêng một kênh (chạm vào chấm tròn) */
    private fun checkOne(c: Channel) {
        if (status[c.url] == CHECKING) return
        status[c.url] = CHECKING
        markDirty(c.url)
        val my = loadToken
        lazyPool.execute {
            val ok = Api.probeChannel(c.url)
            Api.post {
                if (my != loadToken) return@post
                setResult(c.url, ok)
            }
        }
    }

    private fun dotColor(url: String): Int = when (status[url]) {
        OK -> GREEN
        BAD -> RED
        CHECKING -> AMBER
        else -> GREY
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
                bindDot(card, ch)
                card.setOnClickListener {
                    val act = context as? android.app.Activity
                    if (act != null) {
                        TvNav.list = channels().filter { status[it.url] != BAD }.let { l ->
                            if (l.any { it.url == ch.url }) l else l + ch
                        }
                        Settings.addTvRecent(ch)
                        EpisodePlayer.launchStream(act, ch.url, null, ch.name, false, null, null)
                    }
                }
            }
        }

        // Chỉ đổi màu chấm, không tải lại logo (tránh nháy hình khi có kết quả kiểm tra)
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) {
                onBindViewHolder(holder, position)
                return
            }
            val item = items.getOrNull(position)
            if (item is Item.Chan) bindDot(holder.itemView as LinearLayout, item.channel)
        }

        private fun bindDot(card: LinearLayout, ch: Channel) {
            val dotBox = card.getChildAt(2) as FrameLayout
            dotBox.getChildAt(0).background = circle(dotColor(ch.url))
            dotBox.setOnClickListener { checkOne(ch) }
        }
    }
}
