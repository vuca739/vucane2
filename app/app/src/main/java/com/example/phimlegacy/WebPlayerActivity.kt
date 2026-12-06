package com.example.phimlegacy

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.content.pm.ActivityInfo
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.util.Collections

/**
 * Trình phát dạng web (khi không lấy được link m3u8): nhúng iframe của trang embed,
 * chặn quảng cáo/popup, tự bỏ qua quảng cáo video, ẩn bảng "stream-guard-message", tự phát,
 * báo hết tập để mở tập kế tiếp.
 */
class WebPlayerActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private lateinit var bar: LinearLayout
    private lateinit var cover: FrameLayout
    private var coverGone = false
    private val hosts: MutableSet<String> = Collections.synchronizedSet(LinkedHashSet<String>())
    private val reqLog: MutableList<String> = Collections.synchronizedList(ArrayList<String>())
    private val handler = Handler(Looper.getMainLooper())
    private var ticks = 0
    private var endedHandled = false
    private var injectOnFinish = false
    private var script = ""
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var embedUrl = ""
    private var filmSlug = ""
    private var epSlug = ""
    private var epName = ""

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (ticks < 40) {
                ticks += 1
                // Gửi lệnh "phát" tới iframe (giống autoPlayTick của bản iOS)
                web.evaluateJavascript(PLAY_JS, null)
                handler.postDelayed(this, 1000)
            }
        }
    }

    companion object {
        private const val PLAY_JS =
            "(function(){var f=document.querySelectorAll('iframe');for(var i=0;i<f.length;i++){try{f[i].contentWindow.postMessage('__plplay','*');}catch(e){}}return f.length;})();"

        // Cầu nối: window.webkit.messageHandlers.X.postMessage(v) -> PLBridge.post('X', v)
        private const val SHIM =
            "(function(){try{if(!window.webkit){window.webkit={messageHandlers:{}};}['ended','hosts','played','progress'].forEach(function(n){window.webkit.messageHandlers[n]={postMessage:function(v){try{PLBridge.post(n,String(v));}catch(e){}}};});}catch(e){}})();\n"
    }

    inner class Bridge {
        @JavascriptInterface
        fun post(name: String, value: String) {
            runOnUiThread {
                when (name) {
                    "ended" -> if (!endedHandled) {
                        endedHandled = true
                        goNext()
                    }
                    "hosts" -> if (value.isNotEmpty()) hosts.add(value)
                    // Vị trí đang xem (giây|tổng giây) -> lưu vào lịch sử
                    "progress" -> saveWebProgress(value)
                    // Phim thật đã chạy (không còn quảng cáo) -> bỏ lớp che
                    "played" -> { hideCover(); handler.removeCallbacks(tickRunnable) }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        embedUrl = intent.getStringExtra("url") ?: ""
        filmSlug = intent.getStringExtra("filmSlug") ?: ""
        epSlug = intent.getStringExtra("epSlug") ?: ""
        epName = intent.getStringExtra("epName") ?: ""
        val title = intent.getStringExtra("title") ?: ""
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.userAgentString = Api.UA
        s.javaScriptCanOpenWindowsAutomatically = false
        s.setSupportMultipleWindows(true)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        web.addJavascriptInterface(Bridge(), "PLBridge")

        script = SHIM + assets.open("inject.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, script, setOf("*"))
        } else {
            injectOnFinish = true
        }

        web.webChromeClient = object : WebChromeClient() {
            // Chặn popup / cửa sổ mới
            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean = false

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                customView = view
                customCallback = callback
                hideCover()
                web.visibility = View.GONE
                bar.visibility = View.GONE
                root.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
                setFullscreenMode(true)
            }

            override fun onHideCustomView() {
                hideCustom()
            }
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val h = request?.url?.host
                if (h != null) hosts.add(h)
                val blocked = PlayerAdBlock.isBlocked(h) || PlayerAdBlock.isBlockedUrl(request?.url?.toString())
                val ru = request?.url
                if (ru != null && h != null && !h.endsWith("nguonc.com")) {
                    val line = (if (blocked) "[CHẶN] " else "[qua] ") + h + (ru.path ?: "").let { if (it.length > 60) it.take(60) + "…" else it }
                    synchronized(reqLog) { if (reqLog.size < 80) reqLog.add(line) }
                }
                if (blocked) {
                    return PlayerAdBlock.blockedResponse(request?.url?.toString())
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                if (request == null) return true
                val u = request.url
                if (PlayerAdBlock.isBlocked(u.host) || PlayerAdBlock.isBlockedUrl(u.toString())) return true
                // Trang chỉ nên ở yên: chặn mọi lần chuyển trang cấp cao nhất (quảng cáo redirect)
                if (request.isForMainFrame) return true
                val sc = u.scheme ?: ""
                return !(sc == "http" || sc == "https" || sc == "about" || sc == "data" || sc == "blob")
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (injectOnFinish) view?.evaluateJavascript(script, null)
            }

            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                finish()
                return true
            }
        }
        root.addView(web, FrameLayout.LayoutParams(MATCH, MATCH))

        // Không dùng lớp che đen nữa (không có tác dụng với khung xám lúc đầu)
        cover = FrameLayout(this)
        coverGone = true

        // Thanh công cụ phía trên
        bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(0x66000000)
        bar.setPadding(dp(4), dp(2), dp(8), dp(2))
        val back = label("‹", 28f, Color.WHITE)
        back.gravity = Gravity.CENTER
        back.setOnClickListener { finish() }
        bar.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        val t = label(title, 14f, Color.WHITE)
        t.maxLines = 1
        t.ellipsize = android.text.TextUtils.TruncateAt.END
        bar.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        bar.addView(barButton("Hosts") { showHosts() })
        if (EpisodePlayer.hasNext()) bar.addView(barButton("Tập tiếp ›") { goNext() })
        root.addView(bar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        setContentView(root)

        val safe = embedUrl.replace("\"", "&quot;")
        val html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>" +
            "<body style='margin:0;background:#000'><iframe src=\"" + safe + "\" " +
            "style='position:absolute;top:0;left:0;width:100%;height:100%;border:0' " +
            "allowfullscreen allow='autoplay; fullscreen; encrypted-media'></iframe></body></html>"
        web.loadDataWithBaseURL(EpisodePlayer.REFERER, html, "text/html", "utf-8", null)
        handler.postDelayed(tickRunnable, 1000)
    }

    private fun barButton(text: String, onClick: () -> Unit): TextView {
        val b = label(text, 13f, Colors.ACCENT, true)
        b.setPadding(dp(10), dp(8), dp(10), dp(8))
        b.setOnClickListener { onClick() }
        return b
    }

    /** value = "giây đang xem|tổng giây". Xem gần hết (>=95%) thì coi như xong, đặt về 0 (giống trình phát native). */
    private fun saveWebProgress(value: String) {
        if (filmSlug.isEmpty() || epSlug.isEmpty()) return
        val parts = value.split("|")
        if (parts.size != 2) return
        val pos = (parts[0].toLongOrNull() ?: return) * 1000L
        val dur = (parts[1].toLongOrNull() ?: return) * 1000L
        if (dur <= 0) return
        Settings.saveProgress(filmSlug, epSlug, epName, if (pos >= dur * 0.95) 0L else pos, dur)
    }

    private fun hideCover() {
        if (coverGone) return
        coverGone = true
        cover.visibility = View.GONE
    }

    private fun goNext() {
        if (EpisodePlayer.hasNext()) EpisodePlayer.next(this)
    }

    private fun showHosts() {
        val list = synchronized(hosts) { hosts.toList() }
        val reqs = synchronized(reqLog) { reqLog.toList() }
        val text = "--- YÊU CẦU (bản v3, " + reqs.size + " dòng) ---\n" + reqs.joinToString("\n") + "\n\n--- HOST ---\n" + (if (list.isEmpty()) "(chưa có)" else list.joinToString("\n"))
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("hosts", text))
        AlertDialog.Builder(this)
            .setTitle("Hosts v3 (đã copy)")
            .setMessage(text)
            .setPositiveButton("OK", null)
            .show()
    }

    /** Full màn hình: tự xoay ngang (theo cảm biến, xoay được cả 2 chiều ngang) + ẩn thanh hệ thống; thoát thì trả lại. */
    private fun setFullscreenMode(on: Boolean) {
        requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        WindowCompat.setDecorFitsSystemWindows(window, !on)
        val ctl = WindowInsetsControllerCompat(window, window.decorView)
        if (on) {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            ctl.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun hideCustom() {
        val v = customView ?: return
        root.removeView(v)
        customView = null
        customCallback?.onCustomViewHidden()
        customCallback = null
        setFullscreenMode(false)
        web.visibility = View.VISIBLE
        bar.visibility = View.VISIBLE
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (customView != null) hideCustom() else super.onBackPressed()
    }

    override fun onPause() {
        super.onPause()
        web.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        (web.parent as? ViewGroup)?.removeView(web)
        web.stopLoading()
        web.destroy()
        super.onDestroy()
    }
}
