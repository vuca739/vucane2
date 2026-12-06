package com.example.phimlegacy

/** Danh sách domain quảng cáo / popup (tương đương WKContentRuleList của bản iOS) */
object AdBlock {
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
        "tpmedia.com", "trafficstars.com", "plugrush.com", "ero-advertising.com", "clickaine.com"
    )

    // Đường dẫn đặc trưng của quảng cáo/popunder (chặn cả khi domain lạ không có trong danh sách)
    private val pathRe = Regex("(?i)(/popunder|/popads|/pop\\.js|adsbygoogle|/adserver|/ad-?banner|prebid|/pop-?under)")

    fun isBlockedUrl(url: String?): Boolean {
        if (url.isNullOrEmpty()) return false
        return pathRe.containsMatchIn(url)
    }

    fun isBlocked(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        val h = host.lowercase()
        for (d in domains) {
            if (h == d || h.endsWith(".$d")) return true
        }
        return false
    }
}
