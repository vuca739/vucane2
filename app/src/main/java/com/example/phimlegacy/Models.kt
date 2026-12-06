package com.example.phimlegacy

import org.json.JSONObject

data class Film(
    val slug: String,
    val name: String,
    val original: String,
    val thumb: String,
    val quality: String,
    val current: String,
    val language: String
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("slug", slug)
        o.put("name", name)
        o.put("original", original)
        o.put("thumb", thumb)
        o.put("quality", quality)
        o.put("current", current)
        o.put("language", language)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Film = Film(
            o.optString("slug"),
            o.optString("name"),
            o.optString("original"),
            o.optString("thumb"),
            o.optString("quality"),
            o.optString("current"),
            o.optString("language")
        )
    }
}

data class Episode(val name: String, val slug: String, val embed: String, val m3u8: String)

data class Server(val name: String, val episodes: List<Episode>)

data class FilmDetail(
    val film: Film,
    val poster: String,
    val desc: String,
    val meta: String,
    val servers: List<Server>
)

data class PageResult(val films: List<Film>, val totalPages: Int)

data class Channel(val name: String, val url: String, val logo: String, val group: String)
