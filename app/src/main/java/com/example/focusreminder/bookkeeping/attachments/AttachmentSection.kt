package com.example.focusreminder.bookkeeping.attachments

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.core.database.BookTransactionAttachmentEntity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 记账附件 UI（v2.9.17）：编辑弹窗的附件条 + 全屏看图。
 * 视频不进应用内播放器，直接调系统播放（授权 FileProvider 读权限）。
 */

private val ChipSize = 64.dp

@Composable
fun AttachmentEditorSection(
    savedRows: List<BookTransactionAttachmentEntity>,
    removedIds: Set<Long>,
    pending: List<BookkeepingAttachmentStore.StagedAttachment>,
    store: BookkeepingAttachmentStore,
    canAdd: Boolean,
    onAdd: () -> Unit,
    onRemoveSaved: (BookTransactionAttachmentEntity) -> Unit,
    onRemovePending: (BookkeepingAttachmentStore.StagedAttachment) -> Unit,
    onOpen: (File, String, String) -> Unit
) {
    val activeSaved = savedRows.filter { it.id !in removedIds }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("附件", style = MaterialTheme.typography.titleSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(activeSaved, key = { "saved-${it.id}" }) { row ->
                AttachmentChip(
                    file = store.fileFor(row.fileName),
                    kind = row.kind,
                    store = store,
                    onClick = { onOpen(store.fileFor(row.fileName), row.kind, row.mime) },
                    onRemove = { onRemoveSaved(row) }
                )
            }
            items(pending, key = { "pending-${it.file.name}" }) { staged ->
                AttachmentChip(
                    file = staged.file,
                    kind = staged.kind,
                    store = store,
                    onClick = { onOpen(staged.file, staged.kind, staged.mime) },
                    onRemove = { onRemovePending(staged) }
                )
            }
            item(key = "add") {
                Box(
                    modifier = Modifier
                        .size(ChipSize)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = canAdd, onClick = onAdd),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = "添加附件",
                        tint = if (canAdd) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }
            }
        }
        Text(
            "图片自动压缩、视频原样保存；最多 ${AttachmentPolicy.MAX_PER_TRANSACTION} 个。视频点开用系统播放器。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AttachmentChip(
    file: File,
    kind: String,
    store: BookkeepingAttachmentStore,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    Box(modifier = Modifier.size(ChipSize)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onClick)
        ) {
            AttachmentThumbnail(
                file = file,
                kind = kind,
                store = store,
                modifier = Modifier.fillMaxSize()
            )
            if (kind == BookTransactionAttachmentEntity.KIND_VIDEO) {
                Icon(
                    Icons.Outlined.PlayCircle,
                    contentDescription = "视频",
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(24.dp)
                )
            }
        }
        // 右上角删除叉：盖在缩略图上
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(2.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = "移除附件",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun AttachmentThumbnail(
    file: File,
    kind: String,
    store: BookkeepingAttachmentStore,
    modifier: Modifier
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = file.path) {
        value = withContext(Dispatchers.IO) {
            store.decodeBitmap(file, kind, AttachmentPolicy.THUMB_LONG_EDGE)
        }
    }
    val current = bitmap
    Box(modifier, contentAlignment = Alignment.Center) {
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Outlined.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 全屏看图（视频走系统播放器，不进这个弹窗）。 */
@Composable
fun AttachmentViewerDialog(
    file: File,
    store: BookkeepingAttachmentStore,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
        ) {
            val bitmap by produceState<Bitmap?>(initialValue = null, key1 = file.path) {
                value = withContext(Dispatchers.IO) {
                    store.decodeBitmap(
                        file,
                        BookTransactionAttachmentEntity.KIND_IMAGE,
                        AttachmentPolicy.VIEWER_LONG_EDGE
                    )
                }
            }
            val current = bitmap
            if (current != null) {
                Image(
                    bitmap = current.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("图片加载失败", color = Color.White)
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
                    .clickable(onClick = onDismiss)
            ) {
                Icon(
                    Icons.Outlined.Close,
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

/** 视频交给系统播放器；返回 false 表示没有可用的播放应用（调用方负责提示）。 */
fun openVideoWithSystemPlayer(
    context: Context,
    store: BookkeepingAttachmentStore,
    file: File,
    mime: String
): Boolean = runCatching {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(store.contentUriFor(file), mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent)
    true
}.getOrDefault(false)
