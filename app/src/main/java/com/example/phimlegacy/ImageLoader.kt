package com.example.phimlegacy

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

object ImageLoader {
    private val cache = object : LruCache<String, Bitmap>(
        Math.min(Runtime.getRuntime().maxMemory() / 8, 64L * 1024 * 1024).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val io = Executors.newFixedThreadPool(4)
    private val ui = Handler(Looper.getMainLooper())

    fun load(url: String?, iv: ImageView) {
        iv.setImageDrawable(null)
        if (url.isNullOrBlank()) {
            iv.tag = null
            return
        }
        val src: String = url
        val target: String = if (Settings.jpgProxy) {
            "https://wsrv.nl/?url=" + URLEncoder.encode(src, "UTF-8") + "&output=jpg&w=360"
        } else src
        iv.tag = target
        val hit = cache.get(target)
        if (hit != null) {
            iv.setImageBitmap(hit)
            return
        }
        io.execute {
            val bmp = try {
                download(target)
            } catch (e: Exception) {
                null
            }
            if (bmp != null) {
                cache.put(target, bmp)
                ui.post {
                    if (iv.tag == target) iv.setImageBitmap(bmp)
                }
            }
        }
    }

    private fun download(u: String): Bitmap? {
        val conn = URL(u).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.setRequestProperty("User-Agent", Api.UA)
        try {
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 540) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } finally {
            conn.disconnect()
        }
    }
}
