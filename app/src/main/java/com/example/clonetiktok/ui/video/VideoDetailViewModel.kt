package com.example.clonetiktok.ui.video

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.clonetiktok.data.repositories.ApiService
import com.example.clonetiktok.data.repositories.VideoResponse
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject

data class VideoPlayerState(
    val isLoading: Boolean = true,
    val currentVideoInfo: String = "Initializing...",
    val error: String? = null,
    val isPlaying: Boolean = true,
    val isDownloading: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val aspectRatio: Float = 0f, // 视频宽高比
    val isPortrait: Boolean = true, // true为竖版，false为横版
    val isFullscreen: Boolean = false // 是否全屏显示
)

@UnstableApi
@HiltViewModel
class VideoDetailViewModel @Inject constructor(
    val videoPlayer: ExoPlayer,
    private val injectedApiService: ApiService
): ViewModel() {

    private var currentBaseUrl: String = ""
    private lateinit var apiService: ApiService
    private var isInitialized = false
    private var savedContext: Context? = null
    private var cacheDir: File? = null

    private val _uiState = MutableStateFlow(VideoPlayerState())
    val uiState = _uiState.asStateFlow()

    fun initialize(context: Context) {
        if (isInitialized) return
        savedContext = context
        cacheDir = File(context.cacheDir, "videos")
        if (!cacheDir!!.exists()) {
            cacheDir!!.mkdirs()
        }
        val savedUrl = getSavedUrl(context)
        if (createApiService(savedUrl)) {
            // 初始化播放器
            videoPlayer.repeatMode = Player.REPEAT_MODE_OFF
            videoPlayer.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
                }
                
                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    Log.d("VideoViewModel", "Video size changed: ${videoSize.width} x ${videoSize.height}")
                    val isPortrait = videoSize.height > videoSize.width
                    val aspectRatio = if (videoSize.height > 0) {
                        videoSize.width.toFloat() / videoSize.height.toFloat()
                    } else {
                        0f
                    }
                    _uiState.value = _uiState.value.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height,
                        aspectRatio = aspectRatio,
                        isPortrait = isPortrait
                    )
                    Log.d("VideoViewModel", "Video orientation: ${if (isPortrait) "Portrait" else "Landscape"}, aspect ratio: $aspectRatio")
                }
            })
        }
        isInitialized = true
    }

    fun getPlayer(context: Context): ExoPlayer {
        if (!isInitialized) {
            initialize(context)
        }
        return videoPlayer
    }

    fun loadAndPlayVideo() {
        Log.d("VideoViewModel", "loadAndPlayVideo called")
        if (!::apiService.isInitialized) {
            Log.e("VideoViewModel", "ApiService not initialized")
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "API服务未初始化"
            )
            return
        }
        
        Log.d("VideoViewModel", "Making API request to: $currentBaseUrl")
        _uiState.value = _uiState.value.copy(isLoading = true, error = null)
        
        apiService.getNextVideo().enqueue(object : Callback<VideoResponse> {
            override fun onResponse(call: Call<VideoResponse>, response: Response<VideoResponse>) {
                Log.d("VideoViewModel", "API Response: ${response.code()}, Body: ${response.body()}")
                if (response.isSuccessful) {
                    response.body()?.path?.let { path ->
                        Log.d("VideoViewModel", "Got video path: $path")
                        downloadAndPlayVideo(path)
                    } ?: run {
                        Log.e("VideoViewModel", "Response body is null or path is null")
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            error = "无法获取视频路径 - 响应为空"
                        )
                    }
                } else {
                    Log.e("VideoViewModel", "API request failed with code: ${response.code()}")
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = "API请求失败: ${response.code()} ${response.message()}"
                    )
                }
            }

            override fun onFailure(call: Call<VideoResponse>, t: Throwable) {
                Log.e("VideoViewModel", "API request failed", t)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = "网络请求失败: ${t.message}"
                )
            }
        })
    }

    private fun downloadAndPlayVideo(videoPath: String) {
        viewModelScope.launch {
            try {
                // 创建安全的文件名（替换特殊字符）
                val safeFileName = videoPath.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
                val cachedFile = File(cacheDir, safeFileName)

                Log.d("VideoViewModel", "Original path: $videoPath")
                Log.d("VideoViewModel", "Safe filename: $safeFileName")
                Log.d("VideoViewModel", "Cache file path: ${cachedFile.absolutePath}")

                if (cachedFile.exists()) {
                    Log.d("VideoViewModel", "File already cached, playing directly")
                    // 如果文件已缓存，直接播放
                    playLocalVideo(cachedFile)
                } else {
                    Log.d("VideoViewModel", "File not cached, starting streaming playback...")
                    // 边下边播：先开始播放网络流，同时下载到本地
                    startStreamingAndDownload(videoPath, cachedFile)
                }
            } catch (e: Exception) {
                Log.e("VideoViewModel", "Error in downloadAndPlayVideo", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isDownloading = false,
                    error = "播放失败: ${e.message}"
                )
            }
        }
    }

    private fun startStreamingAndDownload(videoPath: String, cachedFile: File) {
        try {
            val videoUrl = "$currentBaseUrl/videos/$videoPath"
            Log.d("VideoViewModel", "Starting streaming playback for: $videoUrl")
            
            // 立即开始播放网络流
            val mediaItem = MediaItem.fromUri(videoUrl)
            videoPlayer.setMediaItem(mediaItem)
            videoPlayer.prepare()
            videoPlayer.playWhenReady = true
            
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isDownloading = true,
                currentVideoInfo = videoPath,
                error = null
            )
            
            // 同时在后台下载到本地缓存
            viewModelScope.launch {
                downloadVideoToCache(videoPath, cachedFile, isBackgroundDownload = true)
            }
            
        } catch (e: Exception) {
            Log.e("VideoViewModel", "Failed to start streaming", e)
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isDownloading = false,
                error = "播放失败: ${e.message}"
            )
        }
    }

    private suspend fun downloadVideoToCache(videoPath: String, cachedFile: File, isBackgroundDownload: Boolean = false) = withContext(Dispatchers.IO) {
        try {
            if (!isBackgroundDownload) {
                _uiState.value = _uiState.value.copy(isDownloading = true)
            }

            val videoUrl = "$currentBaseUrl/videos/$videoPath"
            Log.d("VideoViewModel", "Downloading from: $videoUrl")
            
            val url = URL(videoUrl)
            val connection = url.openConnection() as HttpURLConnection
            connection.connect()

            val input: InputStream = connection.inputStream
            val output = FileOutputStream(cachedFile)

            val buffer = ByteArray(4096)
            var count: Int

            while (input.read(buffer).also { count = it } != -1) {
                output.write(buffer, 0, count)
            }

            output.flush()
            output.close()
            input.close()
            connection.disconnect()

            Log.d("VideoViewModel", "Download completed: ${cachedFile.absolutePath}")

            // 如果是前台下载（非边下边播），下载完成后播放本地文件
            if (!isBackgroundDownload) {
                withContext(Dispatchers.Main) {
                    playLocalVideo(cachedFile)
                }
            } else {
                // 后台下载完成，更新状态但不切换播放源
                withContext(Dispatchers.Main) {
                    _uiState.value = _uiState.value.copy(isDownloading = false)
                    Log.d("VideoViewModel", "Background download completed")
                }
            }

        } catch (e: Exception) {
            Log.e("VideoViewModel", "Download failed", e)
            if (!isBackgroundDownload) {
                withContext(Dispatchers.Main) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        isDownloading = false,
                        error = "下载失败: ${e.message}"
                    )
                }
            } else {
                // 后台下载失败，只记录日志，不影响当前播放
                Log.w("VideoViewModel", "Background download failed, but streaming continues")
                withContext(Dispatchers.Main) {
                    _uiState.value = _uiState.value.copy(isDownloading = false)
                }
            }
        }
    }

    private fun playLocalVideo(videoFile: File) {
        try {
            val mediaItem = MediaItem.fromUri(videoFile.toURI().toString())
            videoPlayer.setMediaItem(mediaItem)
            videoPlayer.prepare()
            videoPlayer.playWhenReady = true

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isDownloading = false,
                currentVideoInfo = videoFile.name,
                error = null
            )
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isDownloading = false,
                error = "播放失败: ${e.message}"
            )
        }
    }

    fun togglePlayPause() {
        if (videoPlayer.isPlaying) {
            videoPlayer.pause()
        } else {
            videoPlayer.play()
        }
    }

    fun playNextVideo() {
        loadAndPlayVideo()
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            cacheDir?.listFiles()?.forEach { file ->
                file.delete()
            }
        }
    }

    fun getCacheSize(): Long {
        return cacheDir?.listFiles()?.sumOf { it.length() } ?: 0L
    }

    private fun createApiService(baseUrl: String): Boolean {
        return try {
            // 确保URL以/结尾
            currentBaseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
            Log.d("VideoViewModel", "Creating API service with base URL: $currentBaseUrl")

            val retrofit = Retrofit.Builder()
                .baseUrl(currentBaseUrl)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
            apiService = retrofit.create(ApiService::class.java)

            Log.d("VideoViewModel", "API service created successfully")
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = null,
                currentVideoInfo = "API服务已初始化"
            )
            true
        } catch (e: Exception) {
            Log.e("VideoViewModel", "Failed to create API service", e)
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                error = "API服务初始化失败: ${e.message}",
                currentVideoInfo = "请检查服务器地址设置"
            )
            false
        }
    }

    private fun getSavedUrl(context: Context): String {
        val sharedPreferences = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        return sharedPreferences.getString("base_url", "http://192.168.100.16:3000/") ?: "http://192.168.100.16:3000/"
    }

    // 保留原有的方法以保持兼容性
    fun handleAction(action: VideoDetailAction) {
        when (action) {
            is VideoDetailAction.LoadData -> {
                Log.d("VideoViewModel", "HandleAction LoadData called")
                loadAndPlayVideo()
            }
            is VideoDetailAction.ToggleVideo -> {
                togglePlayPause()
            }
            is VideoDetailAction.ToggleFullscreen -> {
                toggleFullscreen()
            }
        }
    }
    
    private fun toggleFullscreen() {
        _uiState.value = _uiState.value.copy(
            isFullscreen = !_uiState.value.isFullscreen
        )
    }

    // 添加一个方法来测试API连接
    fun testApiConnection() {
        Log.d("VideoViewModel", "Testing API connection...")
        loadAndPlayVideo()
    }

    fun playVideo() {
        videoPlayer.playWhenReady = true
        videoPlayer.volume = 1f // ✅ 启用音频
    }

    fun pauseVideo() {
        videoPlayer.playWhenReady = false
        videoPlayer.volume = 0f // ✅ 禁用音频
    }

    override fun onCleared() {
        super.onCleared()
        videoPlayer.release()
    }
}

// MVVM
sealed interface VideoDetailUiState {
    object Default: VideoDetailUiState
    object Loading: VideoDetailUiState
    object Success: VideoDetailUiState
    data class Error(val msg: String): VideoDetailUiState
}

sealed class VideoDetailAction {
    data class LoadData(val id: Int): VideoDetailAction()
    object ToggleVideo: VideoDetailAction()
    object ToggleFullscreen: VideoDetailAction()
}
