package com.example.clonetiktok.data.repositories

import retrofit2.Call
import retrofit2.http.GET

// Retrofit 接口，定义如何调用后端的 API
interface ApiService {

    @GET("/api/video/next")
    fun getNextVideo(): Call<VideoResponse>

    @GET("/api/video/previous")
    fun getPreviousVideo(): Call<VideoResponse>
}

