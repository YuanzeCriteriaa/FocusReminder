package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 记账流水附件（v2.9.17）：备注可挂图片/视频。
 * 文件实体存 filesDir/attachments/，表里只记文件名；跟随全库惯例不用外键，
 * 删流水时由 BookkeepingRepository 手动清行+删文件。
 */
@Entity(
    tableName = "book_transaction_attachment",
    indices = [Index("transactionId")]
)
data class BookTransactionAttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val transactionId: Long,
    /** filesDir/attachments/ 下的文件名（UUID 扩展名），不含路径。 */
    val fileName: String,
    /** IMAGE / VIDEO。 */
    val kind: String,
    val mime: String,
    val sizeBytes: Long = 0L,
    /** 同一流水内的展示顺序。 */
    val displayOrder: Int = 0,
    val createdAt: Long = 0L
) {
    companion object {
        const val KIND_IMAGE = "IMAGE"
        const val KIND_VIDEO = "VIDEO"
    }
}
