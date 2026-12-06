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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra("url")
        if (url.isNullOrEmpty()) {
            finish()
            return
        }
        val referer = intent.getStringExtra("referer")
        title = intent.getStringExtra("title") ?: ""
        series = intent.getBooleanExtra("series", false)
        fallback = intent.getStringExtra("fallback")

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
        bar.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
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
        pv.player = p
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && series && EpisodePlayer.hasNext()) {
                    EpisodePlayer.next(this@PlayerActivity)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val fb = fallback
                if (fb != null) {
                    EpisodePlayer.launchWeb(this@PlayerActivity, fb, title, this@PlayerActivity)
                } else {
                    Toast.makeText(this@PlayerActivity, "Không phát được video", Toast.LENGTH_SHORT).show()
                }
            }
        })
        p.setMediaItem(MediaItem.fromUri(url))
        p.prepare()
        p.playWhenReady = true
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }
}
