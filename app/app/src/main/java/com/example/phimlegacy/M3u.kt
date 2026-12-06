package com.example.phimlegacy

object M3u {
    private val groupRe = Regex("group-title=\"([^\"]*)\"")
    private val logoRe = Regex("tvg-logo=\"([^\"]*)\"")

    /** Trả về danh sách (tên nhóm -> kênh), giữ thứ tự xuất hiện */
    fun parse(text: String): List<Pair<String, List<Channel>>> {
        val groups = LinkedHashMap<String, MutableList<Channel>>()
        var name = ""
        var logo = ""
        var group = ""
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF")) {
                val comma = line.lastIndexOf(',')
                name = if (comma >= 0) line.substring(comma + 1).trim() else ""
                group = groupRe.find(line)?.groupValues?.get(1)?.trim().orEmpty()
                logo = logoRe.find(line)?.groupValues?.get(1)?.trim().orEmpty()
            } else if (line.startsWith("#EXTGRP:")) {
                group = line.substring(8).trim()
            } else if (!line.startsWith("#")) {
                val g = if (group.isEmpty()) "Khác" else group
                val list = groups.getOrPut(g) { ArrayList() }
                list.add(Channel(if (name.isEmpty()) line else name, line, logo, g))
                name = ""
                logo = ""
            }
        }
        return groups.map { Pair(it.key, it.value as List<Channel>) }
    }
}
