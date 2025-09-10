package com.example.clonetiktok.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

@UnstableApi
@Composable
fun TiktokVideoPlayer(
    modifier: Modifier = Modifier,
    player: Player,
    isPortrait: Boolean = true,
    aspectRatio: Float = 0f,
    isFullscreen: Boolean = false
) {
    AndroidView(
        factory = { context ->
            PlayerView(context).also {
                it.player = player
                it.useController = false
                // 根据视频方向和全屏状态设置缩放模式
                it.resizeMode = when {
                    isPortrait -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM // 竖版视频全屏缩放
                    !isPortrait && isFullscreen -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM // 横版全屏时也使用缩放
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT // 横版窗口模式适应屏幕
                }
            }
        },
        modifier = modifier,
        update = { playerView ->
            // 当视频属性变化时更新缩放模式
            playerView.resizeMode = when {
                isPortrait -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                !isPortrait && isFullscreen -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        }
    )
}