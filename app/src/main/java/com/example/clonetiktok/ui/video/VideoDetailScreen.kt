package com.example.clonetiktok.ui.video

import android.provider.MediaStore.Video
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.Text
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.constraintlayout.compose.Dimension
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import com.example.clonetiktok.designsystem.TiktokVideoPlayer
import com.example.clonetiktok.ui.video.composables.SideBarView
import com.example.clonetiktok.ui.video.composables.VideoInfoArea

@UnstableApi
@Composable
fun VideoDetailScreen(
    videoId: Int,
    viewModel: VideoDetailViewModel = hiltViewModel(),
    isActive: Boolean, // ✅ Nhận trạng thái active từ VerticalPager
    onShowComment: (Int) -> Unit
) {
    val uiState = viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var isAppInForeground by remember { mutableStateOf(true) } // ✅ Thêm biến kiểm soát app

    // 获取当前Context
    val context = androidx.compose.ui.platform.LocalContext.current
    
    // 初始化ViewModel并自动加载视频
    LaunchedEffect(Unit) {
        viewModel.initialize(context)
        // 自动加载第一个视频
        viewModel.loadAndPlayVideo()
    }

    // ✅ Lắng nghe sự kiện Lifecycle của app
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isAppInForeground = event == Lifecycle.Event.ON_RESUME
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 获取播放器实例
    val player = remember(context) { viewModel.getPlayer(context) }

    // ✅ Kiểm soát phát/dừng video và âm lượng
    LaunchedEffect(isActive, isAppInForeground) {
        if (isActive && isAppInForeground) {
            viewModel.playVideo()
        } else {
            viewModel.pauseVideo()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.pauseVideo()
        }
    }

    VideoDetailScreen(
        uiState = uiState.value,
        player = player,
        onShowComment = {
            onShowComment(videoId)
        }
    ) { action -> viewModel.handleAction(action) }

    Log.d("VideoPlayer", "Player State: ${player.playWhenReady}")
}

@UnstableApi
@Composable
fun VideoDetailScreen(
    uiState: VideoPlayerState,
    player: Player,
    onShowComment: () -> Unit,
    handleAction: (VideoDetailAction) -> Unit
) {
    when {
        uiState.isLoading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(androidx.compose.ui.graphics.Color.Black),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.CircularProgressIndicator(
                    color = androidx.compose.ui.graphics.Color.White
                )
            }
        }
        uiState.error != null -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("错误: ${uiState.error}")
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
                    androidx.compose.material3.Button(
                        onClick = { handleAction(VideoDetailAction.LoadData(0)) }
                    ) {
                        Text("重试")
                    }
                }
            }
        }
        else -> {
            // 显示视频播放界面
            Box(modifier = Modifier.fillMaxSize()) {
                VideoPlayerLayout(
                    player = player, 
                    handleAction = handleAction, 
                    onShowComment = onShowComment,
                    uiState = uiState
                )
                
                // 如果正在下载，显示转圈指示器
                if (uiState.isDownloading) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                    ) {
                        androidx.compose.foundation.layout.Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = androidx.compose.ui.graphics.Color.White
                            )
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "缓存中",
                                color = androidx.compose.ui.graphics.Color.White,
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                
//                // 添加调试信息和测试按钮
//                androidx.compose.foundation.layout.Column(
//                    modifier = Modifier
//                        .align(Alignment.TopStart)
//                        .padding(16.dp)
//                ) {
//                    Text(
//                        text = "状态: ${uiState.currentVideoInfo}",
//                        color = androidx.compose.ui.graphics.Color.White,
//                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall
//                    )
//                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
//                    androidx.compose.material3.Button(
//                        onClick = { handleAction(VideoDetailAction.LoadData(0)) }
//                    ) {
//                        Text("加载视频")
//                    }
//                }
            }
        }
    }
}

@UnstableApi
@Composable
fun VideoPlayerLayout(
    player: Player,
    handleAction: (VideoDetailAction) -> Unit,
    onShowComment: () -> Unit,
    uiState: VideoPlayerState
) {

    ConstraintLayout(modifier = Modifier
        .fillMaxSize()
        .clickable(
            onClick = {
                handleAction(VideoDetailAction.ToggleVideo)
            }
        )
        // 为横屏视频添加黑色背景
        .let { modifier ->
            if (!uiState.isPortrait && !uiState.isFullscreen) {
                modifier.background(androidx.compose.ui.graphics.Color.Black)
            } else {
                modifier
            }
        }) {
        val (videoPlayer, sideBar, videoInfo, fullscreenButton) = createRefs()

        TiktokVideoPlayer(
            player = player,
            isPortrait = uiState.isPortrait, // 保持原始视频方向
            aspectRatio = uiState.aspectRatio,
            isFullscreen = uiState.isFullscreen,
            modifier = Modifier.constrainAs(videoPlayer) {
                if (uiState.isPortrait || (uiState.isFullscreen && uiState.isPortrait)) {
                    // 竖版视频或竖版全屏模式：全屏显示
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                    start.linkTo(parent.start)
                    end.linkTo(parent.end)
                    width = Dimension.matchParent
                    height = Dimension.matchParent
                } else if (!uiState.isPortrait && uiState.isFullscreen) {
                    // 横版视频全屏模式：横屏全屏显示
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                    start.linkTo(parent.start)
                    end.linkTo(parent.end)
                    width = Dimension.matchParent
                    height = Dimension.matchParent
                } else {
                    // 横版视频：横向占满屏幕宽度，垂直居中，黑色背景
                    top.linkTo(parent.top)
                    bottom.linkTo(parent.bottom)
                    start.linkTo(parent.start)
                    end.linkTo(parent.end)
                    width = Dimension.matchParent
                    // 横版视频高度：根据宽高比计算，如果没有宽高比则使用16:9
                    if (uiState.aspectRatio > 0) {
                        height = Dimension.ratio("${uiState.aspectRatio}:1")
                    } else {
                        height = Dimension.ratio("16:9") // 默认16:9比例
                    }
                }
            }
        )

        SideBarView(
            onAvatarClick = {},
            onLikeClick = {},
            onChatClick = onShowComment,
            onSaveClick = {},
            onShareClick = {},
            modifier = Modifier.constrainAs(sideBar) {
                end.linkTo(parent.end, margin = 16.dp)
                bottom.linkTo(parent.bottom, margin = 24.dp)
            }
        )

        VideoInfoArea(
            accountName = "AnhQuocs",
            videoName = "Hoang Sa and Truong Sa belong to Vietnam",
            hashtag = listOf(
                "#jetpack_compose",
                "#android",
                "#tiktok"
            ),
            songName = "Tràn bộ nhớ (ATSH)",
            modifier = Modifier.constrainAs(videoInfo) {
                start.linkTo(parent.start, margin = 16.dp)
                bottom.linkTo(sideBar.bottom)
                end.linkTo(sideBar.start, margin = 40.dp)
                width = Dimension.fillToConstraints
            }
        )

        // 全屏按钮 - 只在横屏且非全屏状态时显示，放在视频正下方
        if (!uiState.isPortrait && !uiState.isFullscreen) {
            androidx.compose.material3.FloatingActionButton(
                onClick = { handleAction(VideoDetailAction.ToggleFullscreen) },
                modifier = Modifier.constrainAs(fullscreenButton) {
                    top.linkTo(videoPlayer.bottom, margin = 16.dp)
                    start.linkTo(parent.start)
                    end.linkTo(parent.end)
                },
                containerColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)
            ) {
                androidx.compose.material3.Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.Fullscreen,
                    contentDescription = "全屏播放",
                    tint = androidx.compose.ui.graphics.Color.White
                )
            }
        }

        // 退出全屏按钮 - 只在横屏全屏状态时显示
        if (!uiState.isPortrait && uiState.isFullscreen) {
            androidx.compose.material3.FloatingActionButton(
                onClick = { handleAction(VideoDetailAction.ToggleFullscreen) },
                modifier = Modifier.constrainAs(fullscreenButton) {
                    top.linkTo(parent.top, margin = 16.dp)
                    end.linkTo(parent.end, margin = 16.dp)
                },
                containerColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)
            ) {
                androidx.compose.material3.Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.FullscreenExit,
                    contentDescription = "退出全屏",
                    tint = androidx.compose.ui.graphics.Color.White
                )
            }
        }
    }
}