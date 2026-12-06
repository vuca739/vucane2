package com.example.phimlegacy

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object EmbedResolver {
    private val m3u8Re = Regex("https?://[^\"'\\s<>\\\\]+?\\.m3u8[^\"'\\s<>\\\\]*")

    /** Link m3u8 nằm ngay trong query của link embed (?url=...m3u8) */
    fun m3u8InQuery(url: String): String? {
        return try {
            val u = Uri.parse(url)
            for (name in u.queryParameterNames) {
                val v = u.getQueryParameter(name)
                if (v != null && v.contains(".m3u8")) return v
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    fun resolve(embed: String, cb: (String?) -> Unit) {
        val q = m3u8InQuery(embed)
        if (q != null) {
            cb(q)
            return
        }
        Api.background {
            val html = try {
                Api.httpGet(embed, EpisodePlayer.REFERER)
            } catch (e: Exception) {
                ""
            }
            val found = m3u8Re.find(html.replace("\\/", "/"))?.value
            Api.post { cb(found) }
        }
    }
}

object EpisodePlayer {
    const val REFERER = "https://phim.nguonc.com/"

    var film: Film? = null
    var episodes: List<Episode> = emptyList()
    var index = 0
    private var token = 0

    fun start(host: Activity, film: Film, eps: List<Episode>, idx: Int) {
        this.film = film
        this.episodes = eps
        this.index = idx
        play(host, null)
    }

    fun hasNext(): Boolean = index + 1 < episodes.size

    /** Sang tập tiếp theo; [host] sẽ được đóng sau khi trình phát mới mở. */
    fun next(host: Activity) {
        if (!hasNext()) return
        index += 1
        play(host, host)
    }

    private fun originOf(url: String): String {
        return try {
            val u = Uri.parse(url)
            if (u.scheme != null && u.host != null) u.scheme + "://" + u.host + "/" else REFERER
        } catch (e: Exception) {
            REFERER
        }
    }

    private fun play(host: Activity, closeAfter: Activity?) {
        if (index !in episodes.indices) return
        val ep = episodes[index]
        film?.let { Settings.markWatched(it, ep.slug) }
        val my = ++token
        val title = (film?.name ?: "") + " - " + ep.name
        val filmSlug = film?.slug ?: ""

        if (ep.m3u8.isNotBlank()) {
            launchStream(host, ep.m3u8, originOf(ep.embed.ifBlank { ep.m3u8 }), title, true, null, closeAfter, filmSlug, ep.slug, ep.name)
            return
        }
        if (ep.embed.isBlank()) {
            Toast.makeText(host, "Không có link phát", Toast.LENGTH_SHORT).show()
            return
        }
        EmbedResolver.resolve(ep.embed) { m3u8 ->
            if (my != token || host.isFinishing) return@resolve
            if (m3u8 != null) {
                launchStream(host, m3u8, originOf(ep.embed), title, true, ep.embed, closeAfter, filmSlug, ep.slug, ep.name)
            } else {
                launchWeb(host, ep.embed, title, closeAfter, filmSlug, ep.slug, ep.name)
            }
        }
    }

    fun launchStream(
        host: Activity, url: String, referer: String?, title: String,
        series: Boolean, webFallback: String?, closeAfter: Activity?,
        filmSlug: String = "", epSlug: String = "", epName: String = ""
    ) {
        val i = Intent(host, PlayerActivity::class.java)
        i.putExtra("url", url)
        i.putExtra("referer", referer)
        i.putExtra("title", title)
        i.putExtra("series", series)
        i.putExtra("fallback", webFallback)
        i.putExtra("filmSlug", filmSlug)
        i.putExtra("epSlug", epSlug)
        i.putExtra("epName", epName)
        host.startActivity(i)
        closeAfter?.finish()
    }

    fun launchWeb(
        host: Activity, embed: String, title: String, closeAfter: Activity?,
        filmSlug: String = "", epSlug: String = "", epName: String = ""
    ) {
        val i = Intent(host, WebPlayerActivity::class.java)
        i.putExtra("url", embed)
        i.putExtra("title", title)
        i.putExtra("filmSlug", filmSlug)
        i.putExtra("epSlug", epSlug)
        i.putExtra("epName", epName)
        host.startActivity(i)
        closeAfter?.finish()
    }
}
