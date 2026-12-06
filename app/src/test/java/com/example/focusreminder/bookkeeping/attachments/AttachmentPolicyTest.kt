package com.example.focusreminder.bookkeeping.attachments

import com.example.focusreminder.core.database.BookTransactionAttachmentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 记账附件纯逻辑：上限 / mime 分型 / 采样与文件名 / ZIP 条目名映射。 */
class AttachmentPolicyTest {

    @Test
    fun `上限判定 0 到 8 可加 9 及以上拒绝`() {
        // 0~8 可加，第 10 个（当前已 9）拒绝
        assertTrue(AttachmentPolicy.canAdd(0))
        assertTrue(AttachmentPolicy.canAdd(8))
        assertFalse(AttachmentPolicy.canAdd(9))
        assertFalse(AttachmentPolicy.canAdd(10))
        assertEquals(9, AttachmentPolicy.MAX_PER_TRANSACTION)
    }

    @Test
    fun `mime 分型——图片视频 Recognize 其余拒收`() {
        assertEquals(
            BookTransactionAttachmentEntity.KIND_IMAGE,
            AttachmentPolicy.kindOf("image/jpeg")
        )
        assertEquals(
            BookTransactionAttachmentEntity.KIND_IMAGE,
            AttachmentPolicy.kindOf("image/png")
        )
        assertEquals(
            BookTransactionAttachmentEntity.KIND_VIDEO,
            AttachmentPolicy.kindOf("video/mp4")
        )
        assertNull(AttachmentPolicy.kindOf(null))
        assertNull(AttachmentPolicy.kindOf("application/pdf"))
        assertNull(AttachmentPolicy.kindOf("audio/mpeg"))
    }

    @Test
    fun `采样取 2 的幂且解码长边不小于目标`() {
        // 4000px、目标 1600：sample=2（解码 2000px，再精确缩）
        assertEquals(2, AttachmentPolicy.sampleSizeFor(4000, 3000, 1600))
        // 3200px、目标 1600：3200/4=800 <1600，停在 sample=2? 3200/2=1600>=1600 → 2；4→800 不够 → 2
        assertEquals(2, AttachmentPolicy.sampleSizeFor(3200, 2400, 1600))
        // 小图不采样
        assertEquals(1, AttachmentPolicy.sampleSizeFor(1080, 1920, 1600))
        assertEquals(1, AttachmentPolicy.sampleSizeFor(800, 600, 1600))
        // 超大图也不越级：8192 → 2(4096) → 4(2048) → 8(1024<1600) 停在 4
        assertEquals(4, AttachmentPolicy.sampleSizeFor(8192, 8192, 1600))
    }

    @Test
    fun `文件名 uuid 加按 mime 推断的扩展名`() {
        val jpg = AttachmentPolicy.fileNameFor("image/jpeg")
        assertTrue(jpg.endsWith(".jpg"))
        val mp4 = AttachmentPolicy.fileNameFor("video/mp4")
        assertTrue(mp4.endsWith(".mp4"))
        assertEquals("bin", AttachmentPolicy.extOf("application/octet-stream"))
        // UUID 文件名不重复（抽样）
        val a = AttachmentPolicy.fileNameFor("image/jpeg")
        val b = AttachmentPolicy.fileNameFor("image/jpeg")
        assertTrue(a != b)
    }

    @Test
    fun `ZIP 附件条目名映射往返一致且拒绝嵌套`() {
        val entry = AttachmentPolicy.backupEntryNameFor("abc.jpg")
        assertEquals("attachments/abc.jpg", entry)
        assertTrue(AttachmentPolicy.isBackupAttachmentEntry(entry))
        assertEquals("abc.jpg", AttachmentPolicy.attachmentFileNameFromEntry(entry))
        // 目录项与嵌套路径不当作附件文件
        assertFalse(AttachmentPolicy.isBackupAttachmentEntry("attachments/"))
        assertNull(AttachmentPolicy.attachmentFileNameFromEntry("attachments/sub/x.jpg"))
        // 非附件条目
        assertFalse(AttachmentPolicy.isBackupAttachmentEntry("focusbook-backup.json"))
        assertFalse(AttachmentPolicy.isBackupAttachmentEntry("transactions.csv"))
    }
}
