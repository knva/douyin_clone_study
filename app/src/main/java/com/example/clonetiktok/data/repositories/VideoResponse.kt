package com.example.clonetiktok.data.repositories

// 这个数据类用于匹配后端返回的 JSON 结构: { "path": "some/video.mp4" }
data class VideoResponse(
    val path: String?,
    val error: String?
)

