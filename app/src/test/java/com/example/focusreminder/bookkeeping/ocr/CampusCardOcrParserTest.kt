package com.example.focusreminder.bookkeeping.ocr

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class CampusCardOcrParserTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun parsesCampusCardReceipt() {
        val text = """
            西湖大学校园卡
            交易商户：云谷校区C18食堂二层档口
            交易类型：消费
            交易金额：-17.00元
            交易时间：2026-10-25 12:40:53
            交易流水号：22399731
            支付方式：校园卡余额
        """.trimIndent()

        val result = CampusCardOcrParser.parse(text, zone = zone)

        assertEquals(1700L, result.amountCents)
        assertEquals("云谷校区C18食堂二层档口", result.merchant)
        assertEquals("22399731", result.serial)
        assertEquals("EXPENSE", result.typeHint)
        assertEquals("餐饮", result.categoryName)
        val expected = LocalDateTime.of(2026, 10, 25, 12, 40, 53)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expected, result.occurredAt)
    }

    @Test
    fun detectsRefundAndTimeWithoutSeconds() {
        val text = """
            交易商户：云谷超市
            交易金额：¥8.50
            交易时间：2026-10-26 09:15
            交易流水号：R12345
            退款
        """.trimIndent()

        val result = CampusCardOcrParser.parse(text, zone = zone)

        assertEquals(850L, result.amountCents)
        assertEquals("REFUND", result.typeHint)
        assertEquals("退款", result.categoryName)
        val expected = LocalDateTime.of(2026, 10, 26, 9, 15)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expected, result.occurredAt)
    }

    @Test
    fun detectsRechargeAsTransfer() {
        val text = """
            校园卡充值
            交易金额：100.00元
            交易时间：2026-10-27 08:00:00
        """.trimIndent()

        val result = CampusCardOcrParser.parse(text, zone = zone)

        assertEquals("TRANSFER", result.typeHint)
        assertEquals(10_000L, result.amountCents)
    }
}
