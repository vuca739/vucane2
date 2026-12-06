package com.example.phimlegacy

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

object Settings {
    const val DEFAULT_API = "https://phim.nguonc.com/api"

    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.applicationContext.getSharedPreferences("phimlegacy", Context.MODE_PRIVATE)
    }

    var apiBase: String
        get() {
            val v = sp.getString("apiBase", null)?.trim().orEmpty()
            return if (v.isEmpty()) DEFAULT_API else v
        }
        set(value) {
            sp.edit().putString("apiBase", value.trim()).apply()
        }

    var m3uUrl: String
        get() = sp.getString("m3u", "")?.trim().orEmpty()
        set(value) {
            sp.edit().putString("m3u", value.trim()).apply()
        }

    var jpgProxy: Boolean
        get() = sp.getBoolean("jpg", false)
        set(value) {
            sp.edit().putBoolean("jpg", value).apply()
        }

    private fun loadFilms(key: String): MutableList<Film> {
        val out = ArrayList<Film>()
        try {
            val a = JSONArray(sp.getString(key, "[]"))
            for (i in 0 until a.length()) out.add(Film.fromJson(a.getJSONObject(i)))
        } catch (e: Exception) {
        }
        return out
    }

    private fun saveFilms(key: String, list: List<Film>) {
        val a = JSONArray()
        for (f in list) a.put(f.toJson())
        sp.edit().putString(key, a.toString()).apply()
    }

    fun follows(): List<Film> = loadFilms("follows")

    fun isFollowing(slug: String): Boolean = follows().any { it.slug == slug }

    /** @return true nếu sau khi bấm là "đang theo dõi" */
    fun toggleFollow(f: Film): Boolean {
        val l = loadFilms("follows")
        val idx = l.indexOfFirst { it.slug == f.slug }
        return if (idx >= 0) {
            l.removeAt(idx)
            saveFilms("follows", l)
            false
        } else {
            l.add(0, f)
            saveFilms("follows", l)
            true
        }
    }

    private fun watchedSet(): MutableSet<String> {
        val s = sp.getStringSet("watched", null)
        return if (s == null) HashSet() else HashSet(s)
    }

    fun isWatched(filmSlug: String, epSlug: String): Boolean = watchedSet().contains("$filmSlug|$epSlug")

    fun hasWatched(filmSlug: String): Boolean {
        val prefix = "$filmSlug|"
        return watchedSet().any { it.startsWith(prefix) }
    }

    fun markWatched(f: Film, epSlug: String) {
        val s = watchedSet()
        s.add("${f.slug}|$epSlug")
        sp.edit().putStringSet("watched", s).apply()
        val h = loadFilms("history")
        h.removeAll { it.slug == f.slug }
        h.add(0, f)
        saveFilms("history", h.take(200))
    }

    fun history(): List<Film> = loadFilms("history")
}
