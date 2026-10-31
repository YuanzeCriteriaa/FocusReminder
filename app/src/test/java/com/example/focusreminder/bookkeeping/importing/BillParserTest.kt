package com.example.focusreminder.bookkeeping.importing

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BillParserTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun parsesWechatCsvWithQuotesAndYen() {
        val csv = """
            微信支付账单明细
            微信昵称：[Test]
            起始时间：[2026-10-01 00:00:00]

            ----------------------微信支付账单明细列表--------------------
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-10-01 12:00:00,商户消费,"云谷,食堂",午餐,支出,¥17.00,零钱,支付成功,4200001,M001,
            2026-10-02 08:00:00,转账,张三,红包,收入,￥8.88,零钱,已收钱,4200002,M002,
            2026-10-03 09:00:00,商户消费,滴滴,打车,支出,¥30.00,银行卡,支付成功,4200003,M003,
            2026-10-04 10:00:00,退款,滴滴,退款,收入,¥30.00,银行卡,已退款,4200004,M003,
            2026-10-05 11:00:00,零钱提现,提现,提现,不计收支,¥100.00,零钱,提现成功,4200005,,
            2026-10-06 12:00:00,商户消费,关闭商户,商品,支出,¥5.00,零钱,已关闭,4200006,M006,
        """.trimIndent()

        val result = BillParser.parse(
            table = CsvParser.parse(csv),
            fileName = "wechat.csv",
            fileType = BillFileType.CSV,
            zone = zone
        )

        assertEquals(BillSource.WECHAT, result.source)
        assertEquals(4, result.rows.size)
        assertEquals(2, result.skippedCount)
        assertEquals(0, result.invalidCount)

        val lunch = result.rows[0]
        assertEquals("EXPENSE", lunch.type)
        assertEquals(1700L, lunch.amountCents)
        assertEquals("云谷,食堂", lunch.merchant)
        assertEquals("餐饮", lunch.categoryName)
        assertEquals("WECHAT", lunch.accountType)

        val redPacket = result.rows[1]
        assertEquals("INCOME", redPacket.type)
        assertEquals(888L, redPacket.amountCents)

        val refund = result.rows[3]
        assertTrue(refund.isRefund)
        assertEquals("退款", refund.categoryName)
        assertEquals("INCOME", refund.type)
    }

    @Test
    fun parsesAlipayGbkCsvAndSkipsFullyRefunded() {
        val csv = """
            支付宝交易明细
            账号：test@example.com
            交易号,商家订单号,交易创建时间,付款时间,最近修改时间,交易来源地,类型,交易对方,商品名称,金额（元）,收/支,交易状态,服务费（元）,成功退款（元）,备注,资金状态
            2026100122001,ALI001,2026-10-01 10:00:00,2026-10-01 10:00:05,2026-10-01 10:00:05,其他,即时到账交易,肯德基,早餐,15.00,支出,交易成功,0.00,0.00,,已支出
            2026100222002,ALI002,2026-10-02 11:00:00,2026-10-02 11:00:05,2026-10-02 11:00:05,其他,即时到账交易,商家,商品,20.00,支出,交易成功,0.00,20.00,,已支出
        """.trimIndent()

        val gbkBytes = csv.toByteArray(Charset.forName("GB18030"))
        val decoded = TextDecoder.decode(gbkBytes)
        val result = BillParser.parse(
            table = CsvParser.parse(decoded),
            fileName = "alipay.csv",
            fileType = BillFileType.CSV,
            zone = zone
        )

        assertEquals(BillSource.ALIPAY, result.source)
        assertEquals(1, result.rows.size)
        assertEquals(1, result.skippedCount)
        assertEquals(1500L, result.rows[0].amountCents)
        assertEquals("餐饮", result.rows[0].categoryName)
        assertEquals("ALIPAY", result.rows[0].accountType)
    }

    @Test
    fun amountAndTimeParsingHandlesCommonVariants() {
        assertEquals(123_456L, BillParser.parseAmountCents("¥1,234.56"))
        assertEquals(888L, BillParser.parseAmountCents("￥8.88"))
        assertEquals(100L, BillParser.parseAmountCents("1.00元"))
        assertNotNull(BillParser.parseTime("2026-10-31 14:30:00", zone))
        assertNotNull(BillParser.parseTime("2026/10/31 14:30", zone))
        assertNotNull(BillParser.parseTime("2026-10-31", zone))
    }

    @Test
    fun dedupKeyIsStableForSameTransaction() {
        val csv = """
            微信支付账单明细列表
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-10-01 12:00:00,商户消费,食堂,午餐,支出,¥17.00,零钱,支付成功,4200001,M001,
        """.trimIndent()
        val first = BillParser.parse(CsvParser.parse(csv), "a.csv", BillFileType.CSV, zone)
        val second = BillParser.parse(CsvParser.parse(csv), "b.csv", BillFileType.CSV, zone)
        assertEquals(first.rows[0].dedupKey, second.rows[0].dedupKey)
    }

    @Test
    fun readsMinimalXlsx() {
        val bytes = buildXlsx()
        val table = XlsxParser.read(bytes)
        val result = BillParser.parse(table, "bill.xlsx", BillFileType.XLSX, zone)

        assertEquals(BillSource.WECHAT, result.source)
        assertEquals(1, result.rows.size)
        assertEquals("早餐", result.rows[0].description)
        assertEquals(1200L, result.rows[0].amountCents)
    }

    private fun buildXlsx(): ByteArray {
        val sharedStrings = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>交易时间</t></si>
              <si><t>交易类型</t></si>
              <si><t>交易对方</t></si>
              <si><t>商品</t></si>
              <si><t>收/支</t></si>
              <si><t>金额(元)</t></si>
              <si><t>当前状态</t></si>
              <si><t>交易单号</t></si>
              <si><t>2026-10-01 08:00:00</t></si>
              <si><t>商户消费</t></si>
              <si><t>食堂</t></si>
              <si><t>早餐</t></si>
              <si><t>支出</t></si>
              <si><t>12.00</t></si>
              <si><t>支付成功</t></si>
              <si><t>X001</t></si>
            </sst>
        """.trimIndent()

        val sheet = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c>
                  <c r="D1" t="s"><v>3</v></c>
                  <c r="E1" t="s"><v>4</v></c>
                  <c r="F1" t="s"><v>5</v></c>
                  <c r="G1" t="s"><v>6</v></c>
                  <c r="H1" t="s"><v>7</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>8</v></c>
                  <c r="B2" t="s"><v>9</v></c>
                  <c r="C2" t="s"><v>10</v></c>
                  <c r="D2" t="s"><v>11</v></c>
                  <c r="E2" t="s"><v>12</v></c>
                  <c r="F2" t="s"><v>13</v></c>
                  <c r="G2" t="s"><v>14</v></c>
                  <c r="H2" t="s"><v>15</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(sharedStrings.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(sheet.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return output.toByteArray()
    }
}
