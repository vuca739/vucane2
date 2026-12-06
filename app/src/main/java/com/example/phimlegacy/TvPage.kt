package com.example.phimlegacy

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

class TvPage(ctx: Context) : TabPage(ctx) {
    private sealed class Item {
        class Header(val title: String) : Item()
        class Chan(val channel: Channel) : Item()
    }

    private val items = ArrayList<Item>()
    private val swipe = SwipeRefreshLayout(ctx)
    private val rv = RecyclerView(ctx)
    private val status = ctx.label("", 14f, Colors.SUB)
    private var loadedUrl: String? = null
    private val adapter = ChannelAdapter()

    init {
        setBackgroundColor(Colors.BG)
        rv.layoutManager = LinearLayoutManager(ctx)
        rv.adapter = adapter
        swipe.setColorSchemeColors(Colors.ACCENT)
        swipe.setProgressBackgroundColorSchemeColor(Colors.SURFACE)
        swipe.setOnRefreshListener { reload() }
        swipe.addView(rv, MATCH, MATCH)
        addView(swipe, MATCH, MATCH)
        status.gravity = Gravity.CENTER
        status.setPadding(ctx.dp(24), 0, ctx.dp(24), 0)
        status.visibility = View.GONE
        addView(status, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
    }

    override fun onShow() {
        if (loadedUrl != Settings.m3uUrl) reload()
    }

    private fun setStatus(t: String?) {
        if (t.isNullOrEmpty()) {
            status.visibility = View.GONE
        } else {
            status.text = t
            status.visibility = View.VISIBLE
        }
    }

    private fun reload() {
        val url = Settings.m3uUrl
        loadedUrl = url
        items.clear()
        adapter.notifyDataSetChanged()
        if (url.isEmpty()) {
            swipe.isRefreshing = false
            setStatus("Chưa có nguồn TV.\nVào Cài đặt và dán link M3U của bạn.")
            return
        }
        setStatus(null)
        swipe.isRefreshing = true
        Api.background {
            try {
                val text = Api.httpGet(url)
                val groups = M3u.parse(text)
                Api.post {
                    swipe.isRefreshing = false
                    if (loadedUrl != url) return@post
                    for ((g, chans) in groups) {
                        items.add(Item.Header(g))
                        for (c in chans) items.add(Item.Chan(c))
                    }
                    adapter.notifyDataSetChanged()
                    if (groups.isEmpty()) setStatus("Không đọc được kênh nào từ link M3U")
                }
            } catch (e: Exception) {
                Api.post {
                    swipe.isRefreshing = false
                    setStatus((e.message ?: "Lỗi tải dữ liệu") + "\nKéo xuống để thử lại")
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
                t.setPadding(c.dp(16), c.dp(16), c.dp(16), c.dp(6))
                t.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                return object : RecyclerView.ViewHolder(t) {}
            }
            val row = LinearLayout(c)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(c.dp(16), c.dp(8), c.dp(16), c.dp(8))
            row.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
            val logo = ImageView(c)
            logo.scaleType = ImageView.ScaleType.FIT_CENTER
            logo.background = roundRect(Colors.SURFACE, c.dp(8).toFloat())
            logo.setPadding(c.dp(4), c.dp(4), c.dp(4), c.dp(4))
            row.addView(logo, LinearLayout.LayoutParams(c.dp(44), c.dp(44)))
            val name = c.label("", 15f, Colors.TEXT)
            name.setPadding(c.dp(12), 0, 0, 0)
            name.maxLines = 2
            row.addView(name, LinearLayout.LayoutParams(0, WRAP, 1f))
            return object : RecyclerView.ViewHolder(row) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = items[position]
            if (item is Item.Header) {
                (holder.itemView as TextView).text = item.title.uppercase()
            } else if (item is Item.Chan) {
                val row = holder.itemView as LinearLayout
                ImageLoader.load(item.channel.logo, row.getChildAt(0) as ImageView)
                (row.getChildAt(1) as TextView).text = item.channel.name
                row.setOnClickListener {
                    val ch = item.channel
                    if (ch != null) {
                        val act = context as? android.app.Activity
                        if (act != null) EpisodePlayer.launchStream(act, ch.url, null, ch.name, false, null, null)
                    }
                }
            }
        }
    }
}
