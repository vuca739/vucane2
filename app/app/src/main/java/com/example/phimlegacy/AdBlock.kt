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
        "monetag.com", "tsyndicate.com", "bidgear.com", "acscdn.com"
    )

    fun isBlocked(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        val h = host.lowercase()
        for (d in domains) {
            if (h == d || h.endsWith(".$d")) return true
        }
        return false
    }
}
