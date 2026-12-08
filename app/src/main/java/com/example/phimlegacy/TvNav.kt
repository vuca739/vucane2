package com.example.phimlegacy

/** Danh sách kênh đang xem theo (để nút chuyển kênh trong trình phát biết kênh trước/sau) */
object TvNav {
    @Volatile var list: List<Channel> = emptyList()
}
