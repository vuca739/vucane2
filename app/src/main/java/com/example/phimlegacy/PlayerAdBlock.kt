package com.example.phimlegacy

import android.util.Base64
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/** Danh sách domain quảng cáo / popup (tương đương WKContentRuleList của bản iOS) */
object PlayerAdBlock {
    val domains: List<String> = listOf(
        "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "propellerads.com", "propellerclick.com", "trafficjunky.com",
        "highperformanceformat.com", "effectivegatecpm.com", "profitablecpmrate.com",
        "doubleclick.net", "popads.net", "popcash.net", "exoclick.com", "exosrv.com",
        "realsrv.com", "juicyads.com", "adsterra.com", "onclickads.net", "clickadu.com",
        "hilltopads.net", "adcash.com", "admaven.com", "a-ads.com", "adnxs.com",
        "taboola.com", "outbrain.com", "mgid.com", "revcontent.com", "adskeeper.com",
        "monetag.com", "tsyndicate.com", "bidgear.com", "acscdn.com",
        "magsrv.com", "exdynsrv.com", "onclickmega.com", "onclasrv.com", "richpartners.com",
        "yllix.com", "zeropark.com", "ad-maven.com", "pushnami.com", "evadav.com",
        "adsrvr.org", "amazon-adsystem.com", "criteo.com", "pubmatic.com", "rubiconproject.com",
        "adsco.re", "popin.cc", "ad-delivery.net", "adskeeper.com", "lentainform.com",
        "tpmedia.com", "trafficstars.com", "plugrush.com", "ero-advertising.com", "clickaine.com",
        // Thêm từ nhật ký host của trình phát embed1.streamc.xyz:
        "hihihoho1.top",            // máy chủ quảng cáo video (aninnn.hihihoho1.top)
        "prd.jwpltx.com",           // JW Player analytics/ads ping
        "raw.githubusercontent.com" // nguồn cấu hình/quảng cáo mà trang embed tải về
        // KHÔNG chặn: embed1.streamc.xyz, ssl.p.jwpcdn.com, entitlements.jwplayer.com (cần để player chạy)
    )

    // Đường dẫn đặc trưng của quảng cáo/popunder (chặn cả khi domain lạ không có trong danh sách)
    private val pathRe = Regex("(?i)(/popunder|/popads|/pop\\.js|adsbygoogle|/adserver|/ad-?banner|prebid|/pop-?under)")

    fun isBlockedUrl(url: String?): Boolean {
        if (url.isNullOrEmpty()) return false
        return pathRe.containsMatchIn(url)
    }

    // Host quảng cáo đổi số liên tục: hihihoho1.top, hihihoho4.top, jps14.hihihoho4.top, ...
    private val hostRe = Regex("(^|\\.)hihihoho\\d*\\.top$")

    fun isBlocked(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        val h = host.lowercase()
        // jpsNN.hihihohoN.top là máy chủ phát luồng video của một số phim (chặn nó thì phim đứng ở vòng xoay "Đang tải")
        if (Regex("^jps\\d*\\.").containsMatchIn(h) && hostRe.containsMatchIn(h)) return false
        if (hostRe.containsMatchIn(h)) return true
        for (d in domains) {
            if (h == d || h.endsWith(".$d")) return true
        }
        return false
    }

    private val GIF_1PX = Base64.decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7", Base64.DEFAULT)

    /**
     * Trả về phản hồi "thành công nhưng rỗng" cho request bị chặn.
     * Có header CORS để fetch/XHR từ trang embed không bị lỗi mạng (lỗi mạng sẽ làm trang
     * hiện bảng "không tải được quảng cáo"); với VAST thì trả VAST rỗng = "không có quảng cáo".
     */
    fun blockedResponse(url: String?): WebResourceResponse {
        val path = (url ?: "").substringBefore('?').substringBefore('#').lowercase()
        var mime = "text/plain"
        var body: ByteArray = ByteArray(0)
        when {
            path.endsWith(".xml") || path.contains("vast") || path.contains("vmap") -> {
                mime = "text/xml"
                body = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><VAST version=\"3.0\"></VAST>".toByteArray()
            }
            path.endsWith(".json") -> { mime = "application/json"; body = "{}".toByteArray() }
            path.endsWith(".js") -> { mime = "application/javascript"; body = "/* blocked */".toByteArray() }
            path.endsWith(".css") -> mime = "text/css"
            path.endsWith(".gif") || path.endsWith(".png") || path.endsWith(".jpg") ||
                path.endsWith(".jpeg") || path.endsWith(".webp") -> { mime = "image/gif"; body = GIF_1PX }
        }
        val headers = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Access-Control-Allow-Headers" to "*",
            "Cache-Control" to "no-store"
        )
        return WebResourceResponse(mime, "utf-8", 200, "OK", headers, ByteArrayInputStream(body))
    }
}
