package com.example.phimlegacy

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

/** Trình phát native (HLS/m3u8, mp4, ...) — dùng cho tập phim có link m3u8 và cho kênh TV */
@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {
    private var player: ExoPlayer? = null
    private var series = false
    private var fallback: String? = null
    private var title = ""
    private var filmSlug = ""
    private var epSlug = ""
    private var epName = ""
    private var tvMarked = false
    private var curUrl = ""
    private var titleView: TextView? = null
    private var exo: ExoPlayer? = null
    private val isTv: Boolean get() = !series && filmSlug.isEmpty()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val saver = object : Runnable {
        override fun run() {
            saveProgress()
            handler.postDelayed(this, 5000)
        }
    }

    /** Lưu vị trí đang xem. Xem gần hết (>=95%) thì coi như xong và đặt lại về 0 */
    private fun saveProgress() {
        val p = player ?: return
        if (filmSlug.isEmpty() || epSlug.isEmpty()) return
        val dur = p.duration
        if (dur <= 0 || p.isCurrentMediaItemLive) return
        val pos = p.currentPosition
        val finished = pos >= dur * 0.95
        Settings.saveProgress(filmSlug, epSlug, epName, if (finished) 0L else pos, dur)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra("url")
        if (url.isNullOrEmpty()) {
            finish()
            return
        }
        val referer = intent.getStringExtra("referer")
        curUrl = url
        title = intent.getStringExtra("title") ?: ""
        series = intent.getBooleanExtra("series", false)
        fallback = intent.getStringExtra("fallback")
        filmSlug = intent.getStringExtra("filmSlug") ?: ""
        epSlug = intent.getStringExtra("epSlug") ?: ""
        epName = intent.getStringExtra("epName") ?: ""

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val ctl = WindowCompat.getInsetsController(window, window.decorView)
        ctl.hide(WindowInsetsCompat.Type.systemBars())
        ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        val pv = PlayerView(this)
        root.addView(pv, FrameLayout.LayoutParams(MATCH, MATCH))

        // Thanh trên: quay lại / tên / tập tiếp
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(0x66000000)
        bar.setPadding(dp(4), dp(2), dp(10), dp(2))
        val back = label("‹", 28f, Color.WHITE)
        back.gravity = Gravity.CENTER
        back.setOnClickListener { finish() }
        bar.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        val t = label(title, 14f, Color.WHITE)
        t.maxLines = 1
        t.ellipsize = android.text.TextUtils.TruncateAt.END
        titleView = t
        bar.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (isTv) {
            // Nút chuyển kênh: kênh trước / kênh sau / danh sách kênh / kênh vừa xem
            fun btn(text: String, onClick: () -> Unit) {
                val b = label(text, 15f, Colors.ACCENT, true)
                b.gravity = Gravity.CENTER
                b.setPadding(dp(10), dp(8), dp(10), dp(8))
                b.setOnClickListener { onClick() }
                bar.addView(b, LinearLayout.LayoutParams(WRAP, WRAP))
            }
            btn("‹ Kênh") { switchBy(-1) }
            btn("Kênh ›") { switchBy(1) }
            btn("☰") { showChannelList(false) }
            btn("Vừa xem") { showChannelList(true) }
        }
        if (series && EpisodePlayer.hasNext()) {
            val next = label("Tập tiếp ›", 14f, Colors.ACCENT, true)
            next.setPadding(dp(10), dp(8), dp(10), dp(8))
            next.setOnClickListener { EpisodePlayer.next(this) }
            bar.addView(next, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        root.addView(bar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        setContentView(root)

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Api.UA)
            .setAllowCrossProtocolRedirects(true)
        if (!referer.isNullOrEmpty()) {
            http.setDefaultRequestProperties(mapOf("Referer" to referer))
        }
        val p = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build()
        player = p
        exo = p
        pv.player = p
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                // Kênh TV phát được thật thì ghi xanh, dù lần kiểm tra trước báo đỏ
                if (playbackState == Player.STATE_READY && isTv && !tvMarked) {
                    tvMarked = true
                    val u = curUrl
                    Api.background { Settings.setTvResult(u, true) }
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (filmSlug.isNotEmpty() && epSlug.isNotEmpty()) {
                        val d = p.duration
                        if (d > 0) Settings.saveProgress(filmSlug, epSlug, epName, 0L, d)
                    }
                    if (series && EpisodePlayer.hasNext()) EpisodePlayer.next(this@PlayerActivity)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (isTv && !tvMarked) {
                    tvMarked = true
                    val u = curUrl
                    Api.background { Settings.setTvResult(u, false) }
                }
                val fb = fallback
                if (fb != null) {
                    EpisodePlayer.launchWeb(this@PlayerActivity, fb, title, this@PlayerActivity, filmSlug, epSlug, epName)
                } else {
                    Toast.makeText(this@PlayerActivity, "Không phát được video", Toast.LENGTH_SHORT).show()
                }
            }
        })
        p.setMediaItem(MediaItem.fromUri(url))
        // Tiếp tục từ chỗ đang xem dở (bỏ qua nếu mới xem dưới 10 giây)
        val saved = if (filmSlug.isNotEmpty()) Settings.getProgress(filmSlug, epSlug) else null
        if (saved != null && saved.pos > 10_000 && saved.dur > 0 && saved.pos < saved.dur * 0.95) {
            p.seekTo(saved.pos)
            Toast.makeText(this, "Tiếp tục từ " + fmtTime(saved.pos), Toast.LENGTH_SHORT).show()
        }
        p.prepare()
        p.playWhenReady = true
        handler.postDelayed(saver, 5000)
        if (isTv) Settings.addTvRecent(Channel(title, url, TvNav.list.firstOrNull { it.url == url }?.logo ?: "", TvNav.list.firstOrNull { it.url == url }?.group ?: ""))
    }

    /** Chuyển sang kênh khác ngay trong trình phát (không thoát ra danh sách) */
    private fun playChannel(ch: Channel) {
        val p = exo ?: return
        curUrl = ch.url
        title = ch.name
        titleView?.text = ch.name
        tvMarked = false
        Settings.addTvRecent(ch)
        p.setMediaItem(MediaItem.fromUri(ch.url))
        p.prepare()
        p.playWhenReady = true
        Toast.makeText(this, ch.name, Toast.LENGTH_SHORT).show()
    }

    private fun switchBy(d: Int) {
        val l = TvNav.list
        if (l.isEmpty()) {
            Toast.makeText(this, "Không có danh sách kênh để chuyển", Toast.LENGTH_SHORT).show()
            return
        }
        val i = l.indexOfFirst { it.url == curUrl }
        val n = if (i < 0) 0 else ((i + d) % l.size + l.size) % l.size
        playChannel(l[n])
    }

    private fun showChannelList(recentOnly: Boolean) {
        val l: List<Channel> = if (recentOnly) Settings.tvRecent() else TvNav.list
        if (l.isEmpty()) {
            Toast.makeText(this, if (recentOnly) "Chưa có kênh nào vừa xem" else "Không có danh sách kênh", Toast.LENGTH_SHORT).show()
            return
        }
        val names = Array(l.size) { l[it].name }
        val cur = l.indexOfFirst { it.url == curUrl }
        val b = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(if (recentOnly) "Kênh vừa xem" else "Chọn kênh")
            .setSingleChoiceItems(names, cur) { dlg, which ->
                dlg.dismiss()
                playChannel(l[which])
            }
            .setNegativeButton("Đóng", null)
        if (recentOnly) b.setNeutralButton("Xoá lịch sử") { _, _ -> Settings.clearTvRecent() }
        val dlg = b.create()
        dlg.show()
        if (cur > 0) dlg.listView?.setSelection(cur)
    }

    override fun onStop() {
        super.onStop()
        saveProgress()
        player?.pause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        saveProgress()
        player?.release()
        player = null
        exo = null
        super.onDestroy()
    }
}
