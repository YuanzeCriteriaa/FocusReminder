package com.example.focusreminder.bookkeeping.importing

import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

object BillParser {

    private val TIME_FORMATS = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy/MM/dd HH:mm:ss",
        "yyyy/MM/dd HH:mm",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd",
        "yyyy/MM/dd"
    ).map { DateTimeFormatter.ofPattern(it, Locale.getDefault()) }

    fun parse(
        table: List<List<String>>,
        fileName: String,
        fileType: BillFileType,
        zone: ZoneId = ZoneId.systemDefault()
    ): BillParseResult {
        if (table.isEmpty()) throw ImportFormatException("文件内容为空")

        val source = detectSource(table)
        val headerIndex = table.indexOfFirst { row -> isHeaderRow(row) }
        if (headerIndex < 0) {
            throw ImportFormatException("未找到账单表头，请确认是微信或支付宝导出的 CSV/XLSX 账单")
        }
        val headers = table[headerIndex].map(::normalizeHeader)

        fun column(vararg candidates: String): Int? {
            val normalized = candidates.map(::normalizeHeader)
            normalized.forEach { candidate ->
                val exact = headers.indexOfFirst { it == candidate }
                if (exact >= 0) return exact
            }
            normalized.forEach { candidate ->
                val partial = headers.indexOfFirst { it.contains(candidate) }
                if (partial >= 0) return partial
            }
            return null
        }

        val timeCol = column("交易时间", "付款时间", "交易创建时间")
        val amountCol = column("金额(元)", "金额", "金额（元）")
        val directionCol = column("收/支", "收支")
        if (timeCol == null || amountCol == null || directionCol == null) {
            throw ImportFormatException("账单缺少必要列：交易时间、金额或收/支")
        }

        val typeCol = column("交易类型", "类型")
        val counterpartyCol = column("交易对方", "对方")
        val productCol = column("商品名称", "商品")
        val statusCol = column("当前状态", "交易状态", "资金状态")
        val externalIdCol = column("交易单号", "交易号")
        val merchantOrderCol = column("商户单号", "商家订单号")
        val noteCol = column("备注")
        val paymentCol = column("支付方式", "交易来源地", "付款方式")
        val refundCol = column("成功退款(元)", "成功退款")

        val rows = mutableListOf<ParsedBillRow>()
        val issues = mutableListOf<BillParseIssue>()
        val skippedSamples = mutableListOf<BillSkipSample>()
        var skipped = 0
        var invalid = 0

        fun skipRow(rowIndex: Int, reason: String, row: List<String>) {
            skipped++
            if (skippedSamples.size < 30) {
                skippedSamples += BillSkipSample(rowIndex + 1, reason, rawLine(row))
            }
        }

        for (rowIndex in (headerIndex + 1) until table.size) {
            val row = table[rowIndex]
            fun cell(index: Int?): String = index?.let { row.getOrNull(it)?.trim().orEmpty() } ?: ""

            val timeRaw = cell(timeCol)
            val amountRaw = cell(amountCol)
            val directionRaw = cell(directionCol)
            if (timeRaw.isBlank() && amountRaw.isBlank() && directionRaw.isBlank()) continue

            val normalizedDirection = directionRaw.replace(" ", "")
            val direction = when {
                normalizedDirection.contains("支出") -> "EXPENSE"
                normalizedDirection.contains("收入") -> "INCOME"
                normalizedDirection.contains("不计") || normalizedDirection == "其他" -> null
                else -> null
            }
            if (direction == null) {
                skipRow(
                    rowIndex,
                    if (directionRaw.isBlank()) "收/支为空" else "不计收支：$directionRaw",
                    row
                )
                continue
            }

            val status = cell(statusCol)
            if (isClosedStatus(status)) {
                skipRow(rowIndex, "交易状态：$status", row)
                continue
            }

            val occurredAt = parseTime(timeRaw, zone)
            if (occurredAt == null) {
                invalid++
                issues += BillParseIssue(
                    rowIndex + 1,
                    "无法解析交易时间：$timeRaw",
                    rawLine(row)
                )
                continue
            }

            var amountCents = parseAmountCents(amountRaw)
            if (amountCents == null || amountCents <= 0L) {
                invalid++
                issues += BillParseIssue(
                    rowIndex + 1,
                    "无法解析金额：$amountRaw",
                    rawLine(row)
                )
                continue
            }

            val typeName = cell(typeCol)
            val merchant = cell(counterpartyCol).ifBlank { "未知商户" }
            val description = cell(productCol).ifBlank { null }
            val note = cell(noteCol).ifBlank { null }
            val externalId = cell(externalIdCol).ifBlank { null }
            val merchantOrderNo = cell(merchantOrderCol).ifBlank { null }
            val payment = cell(paymentCol)
            val refundCents = parseAmountCents(cell(refundCol)) ?: 0L

            if (direction == "EXPENSE" && refundCents > 0L) {
                amountCents -= refundCents
                if (amountCents <= 0L) {
                    skipRow(rowIndex, "已全额退款", row)
                    continue
                }
            }

            val isRefund = typeName.contains("退款") ||
                (direction == "INCOME" &&
                    (merchant.contains("退款") || description?.contains("退款") == true))

            val categoryName = CategoryGuesser.guess(
                type = direction,
                merchant = merchant,
                description = description,
                typeName = typeName,
                isRefund = isRefund
            )
            val accountType = guessAccountType(source, payment)

            rows += ParsedBillRow(
                occurredAt = occurredAt,
                type = direction,
                amountCents = amountCents,
                merchant = merchant,
                description = description,
                note = note?.let { if (refundCents > 0L) "$it（含退款）" else it },
                externalId = externalId,
                merchantOrderNo = merchantOrderNo,
                accountType = accountType,
                categoryName = categoryName,
                isRefund = isRefund,
                dedupKey = buildDedupKey(source, externalId, occurredAt, amountCents, direction, merchant),
                rawJson = buildRawJson(
                    source = source,
                    time = timeRaw,
                    typeName = typeName,
                    merchant = merchant,
                    description = description,
                    direction = directionRaw,
                    amount = amountRaw,
                    status = status,
                    externalId = externalId,
                    merchantOrderNo = merchantOrderNo
                )
            )
        }

        if (rows.isEmpty() && issues.isEmpty()) {
            throw ImportFormatException("没有找到可导入的收支记录")
        }

        return BillParseResult(
            source = source,
            fileType = fileType,
            fileName = fileName,
            rows = rows,
            skippedCount = skipped,
            invalidCount = invalid,
            issues = issues.take(30),
            skippedSamples = skippedSamples
        )
    }

    private fun detectSource(table: List<List<String>>): BillSource {
        val probe = table.take(25).flatten().joinToString(" ")
        return when {
            probe.contains("微信支付") || probe.contains("微信账单") -> BillSource.WECHAT
            probe.contains("支付宝") -> BillSource.ALIPAY
            probe.contains("交易单号") -> BillSource.WECHAT
            probe.contains("商家订单号") -> BillSource.ALIPAY
            else -> BillSource.UNKNOWN
        }
    }

    private fun isHeaderRow(row: List<String>): Boolean {
        val normalized = row.map(::normalizeHeader)
        if (normalized.any { it == "交易时间" }) return true
        return normalized.any { it.contains("交易号") } &&
            normalized.any { it.contains("金额") } &&
            normalized.any { it.contains("收/支") || it.contains("收支") }
    }

    private fun isClosedStatus(status: String): Boolean {
        if (status.isBlank()) return false
        return listOf("关闭", "失败", "取消", "撤销", "未支付", "过期", "等待付款")
            .any { status.contains(it) }
    }

    private fun normalizeHeader(value: String): String =
        value.trim()
            .replace("（", "(")
            .replace("）", ")")
            .replace(" ", "")
            .lowercase(Locale.ROOT)

    private fun rawLine(row: List<String>): String =
        row.joinToString(" | ").take(300)

    fun parseAmountCents(raw: String): Long? {
        val cleaned = raw
            .replace("¥", "")
            .replace("￥", "")
            .replace(",", "")
            .replace("，", "")
            .replace("元", "")
            .trim()
        if (cleaned.isBlank()) return null
        val value = cleaned.toBigDecimalOrNull() ?: return null
        return runCatching {
            value.abs().movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }.getOrNull()
    }

    fun parseTime(raw: String, zone: ZoneId): Long? {
        val cleaned = raw.trim().removeSurrounding("[", "]")
        if (cleaned.isBlank()) return null
        TIME_FORMATS.forEach { formatter ->
            runCatching {
                val temporal = formatter.parseBest(
                    cleaned,
                    LocalDateTime::from,
                    LocalDate::from
                )
                return when (temporal) {
                    is LocalDateTime -> temporal.atZone(zone).toInstant().toEpochMilli()
                    is LocalDate -> temporal.atStartOfDay(zone).toInstant().toEpochMilli()
                    else -> null
                }
            }
        }
        val excelSerial = cleaned.toDoubleOrNull()
        if (excelSerial != null && excelSerial in 20_000.0..80_000.0) {
            val days = excelSerial.toLong()
            val fraction = excelSerial - days
            val date = LocalDate.of(1899, 12, 30).plusDays(days)
            return date.atStartOfDay(zone).toInstant().toEpochMilli() +
                (fraction * 86_400_000L).toLong()
        }
        return null
    }

    private fun guessAccountType(source: BillSource, payment: String): String {
        return when (source) {
            BillSource.WECHAT -> when {
                payment.contains("校园") -> "CAMPUS_CARD"
                payment.contains("银行") -> "BANK"
                else -> "WECHAT"
            }

            BillSource.ALIPAY -> when {
                payment.contains("校园") -> "CAMPUS_CARD"
                payment.contains("银行") -> "BANK"
                else -> "ALIPAY"
            }

            BillSource.UNKNOWN -> when {
                payment.contains("支付宝") -> "ALIPAY"
                payment.contains("微信") -> "WECHAT"
                payment.contains("校园") -> "CAMPUS_CARD"
                else -> "WECHAT"
            }
        }
    }

    private fun buildDedupKey(
        source: BillSource,
        externalId: String?,
        occurredAt: Long,
        amountCents: Long,
        type: String,
        merchant: String
    ): String {
        if (!externalId.isNullOrBlank()) return "${source.name}:$externalId"
        val payload = "$occurredAt|$amountCents|$type|$merchant"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "${source.name}:$digest"
    }

    private fun buildRawJson(
        source: BillSource,
        time: String,
        typeName: String,
        merchant: String,
        description: String?,
        direction: String,
        amount: String,
        status: String,
        externalId: String?,
        merchantOrderNo: String?
    ): String = JSONObject().apply {
        put("source", source.name)
        put("time", time)
        put("type", typeName)
        put("merchant", merchant)
        put("description", description ?: "")
        put("direction", direction)
        put("amount", amount)
        put("status", status)
        put("externalId", externalId ?: "")
        put("merchantOrderNo", merchantOrderNo ?: "")
    }.toString()
}

object CategoryGuesser {

    private val expenseRules = listOf(
        "餐饮" to listOf(
            "餐", "饭", "食堂", "外卖", "美团", "饿了么", "麦当劳", "肯德基", "星巴克",
            "咖啡", "奶茶", "小吃", "烧烤", "火锅", "面馆", "早餐", "午餐", "晚餐"
        ),
        "交通" to listOf(
            "地铁", "公交", "打车", "滴滴", "高德", "出租车", "火车", "高铁", "机票",
            "航空", "加油", "停车", "单车", "骑行", "通行费"
        ),
        "购物" to listOf(
            "淘宝", "天猫", "京东", "拼多多", "商城", "超市", "便利店", "盒马",
            "沃尔玛", "商场", "优衣库", "专卖店", "旗舰店"
        ),
        "居住" to listOf("房租", "租金", "物业", "公寓", "水费", "电费", "燃气", "宽带"),
        "生活缴费" to listOf("缴费", "话费", "流量", "充值", "供暖", "垃圾处理"),
        "娱乐" to listOf(
            "电影", "游戏", "腾讯视频", "爱奇艺", "哔哩哔哩", "网易云", "音乐",
            "KTV", "演出", "会员", "视频"
        ),
        "医疗" to listOf("医院", "药房", "药店", "诊所", "体检", "挂号", "医疗"),
        "教育" to listOf("学费", "课程", "书店", "培训", "考试", "教育", "文具"),
        "数码" to listOf("数码", "手机", "电脑", "耳机", "相机", "键盘", "显示器"),
        "旅行" to listOf("酒店", "民宿", "旅游", "景区", "门票", "旅行", "度假"),
        "人情" to listOf("红包", "礼金", "礼物", "随礼")
    )

    private val incomeRules = listOf(
        "工资" to listOf("工资", "薪资", "薪酬", "劳务"),
        "奖金" to listOf("奖金", "绩效", "补贴", "津贴"),
        "理财" to listOf("理财", "收益", "利息", "余额宝", "基金", "分红"),
        "红包" to listOf("红包", "礼金"),
        "退款" to listOf("退款", "退货", "赔付")
    )

    fun guess(
        type: String,
        merchant: String,
        description: String?,
        typeName: String,
        isRefund: Boolean
    ): String? {
        if (isRefund) return if (type == "INCOME") "退款" else null
        val text = "$merchant ${description.orEmpty()} $typeName".lowercase(Locale.getDefault())
        if (type == "INCOME") {
            incomeRules.forEach { (category, keywords) ->
                if (keywords.any { text.contains(it) }) return category
            }
            return "其他"
        }
        expenseRules.forEach { (category, keywords) ->
            if (keywords.any { text.contains(it) }) return category
        }
        return null
    }
}
