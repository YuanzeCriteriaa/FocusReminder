package com.example.focusreminder.ai

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * AI 对话图片缩略图（输入栏预览条与用户消息气泡共用）。
 */
@Composable
internal fun AiImageThumbnail(
    fileName: String,
    imageStore: AiImageStore,
    modifier: Modifier = Modifier
) {
    val bitmapState by produceState<Pair<Boolean, Bitmap?>>(
        initialValue = false to null,
        key1 = fileName
    ) {
        val decoded = withContext(Dispatchers.IO) {
            imageStore.decodeBitmap(fileName, AiImagePolicy.THUMB_LONG_EDGE)
        }
        value = true to decoded
    }

    val (loaded, bitmap) = bitmapState
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        when {
            bitmap != null -> {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "图片缩略图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            loaded -> {
                Icon(
                    imageVector = Icons.Outlined.BrokenImage,
                    contentDescription = "图片不可用",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            else -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
            }
        }
    }
}

/**
 * AI 对话多图全屏查看器（v2.14.0）：支持左右滑动切换、计数角标与点击关闭。
 */
@Composable
fun AiImageViewerDialog(
    fileNames: List<String>,
    initialIndex: Int,
    imageStore: AiImageStore,
    onDismiss: () -> Unit
) {
    if (fileNames.isEmpty()) return
    val safeInitial = initialIndex.coerceIn(0, fileNames.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = safeInitial,
        pageCount = { fileNames.size }
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val name = fileNames[page]
                val bitmapState by produceState<Pair<Boolean, Bitmap?>>(
                    initialValue = false to null,
                    key1 = name
                ) {
                    val decoded = withContext(Dispatchers.IO) {
                        imageStore.decodeBitmap(name, AiImagePolicy.VIEWER_LONG_EDGE)
                    }
                    value = true to decoded
                }
                val (loaded, bitmap) = bitmapState
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        bitmap != null -> {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "原图预览",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        loaded -> {
                            Text(
                                text = "图片加载失败",
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        else -> {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                }
            }

            if (fileNames.size > 1) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 16.dp)
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${fileNames.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
                    .clickable(onClick = onDismiss)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "关闭",
                    tint = Color.White,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(22.dp)
                )
            }
        }
    }
}
