package com.example.focusreminder.bookkeeping.ocr

import com.example.focusreminder.bookkeeping.importing.BillParser
import com.example.focusreminder.bookkeeping.importing.CategoryGuesser
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CampusCardOcrResult(
    val amountCents: Long,
    val merchant: String,
    val typeHint: String,
    val occurredAt: Long,
    val serial: String?,
    val categoryName: String?,
    val rawText: String
)

object CampusCardOcrParser {

    private val FULL_TIME_REGEX = Regex(
        "(20\\d{2}[-/年]\\d{1,2}[-/月]\\d{1,2}日?\\s*\\d{1,2}[:：]\\d{2}(?:[:：]\\d{2})?)"
    )
    private val DATE_REGEX = Regex("(20\\d{2}[-/年]\\d{1,2}[-/月]\\d{1,2}日?)")
    private val TIME_OF_DAY_REGEX = Regex("(\\d{1,2}[:：]\\d{2}(?:[:：]\\d{2})?)")
    private val SHORT_TIME_REGEX = Regex(
        "(\\d{1,2}-\\d{1,2}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)"
    )

    private val AMOUNT_WITH_UNIT = Regex("([0-9]+(?:[.,][0-9]{1,2})?)\\s*元")
    private val AMOUNT_WITH_YEN = Regex("[¥￥]\\s*([0-9]+(?:[.,][0-9]{1,2})?)")
    private val AMOUNT_AFTER_LABEL = Regex("([0-9]+(?:[.,][0-9]{1,2})?)")
    private val NEGATIVE_AMOUNT = Regex("-\\s*[¥￥]?\\s*([0-9]+(?:[.,][0-9]{1,2})?)")

    private val SERIAL_REGEX = Regex(
        "(?:交易流水号|流水号|交易单号|订单号|交易号)[:：\\s]*([A-Za-z0-9]{5,})"
    )

    fun parse(
        text: String,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): CampusCardOcrResult {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        val joined = lines.joinToString("\n")
        val amountCents = parseAmount(lines) ?: 0L
        val merchant = parseMerchant(lines)
        val serial = SERIAL_REGEX.find(joined)?.groupValues?.getOrNull(1)
        val occurredAt = parseTime(joined, now, zone)
        val typeHint = when {
            joined.contains("退款") || joined.contains("退回") -> "REFUND"
            joined.contains("充值") -> "TRANSFER"
            else -> "EXPENSE"
        }
        val categoryName = when (typeHint) {
            "REFUND" -> "退款"
            "TRANSFER" -> null
            else -> CategoryGuesser.guess(
                type = "EXPENSE",
                merchant = merchant,
                description = null,
                typeName = joined,
                isRefund = false
            )
        }
        return CampusCardOcrResult(
            amountCents = amountCents,
            merchant = merchant,
            typeHint = typeHint,
            occurredAt = occurredAt,
            serial = serial,
            categoryName = categoryName,
            rawText = text.take(2000)
        )
    }

    private fun parseAmount(lines: List<String>): Long? {
        val focused = lines.filter { line ->
            line.contains("金额") || line.contains("消费") || line.contains("交易")
        }
        (focused + lines).forEach { line ->
            if (line.contains("流水") || line.contains("订单号")) return@forEach
            val candidates = listOf(
                AMOUNT_WITH_UNIT.find(line),
                AMOUNT_WITH_YEN.find(line),
                NEGATIVE_AMOUNT.find(line),
                if (line.contains("金额")) AMOUNT_AFTER_LABEL.find(line) else null
            )
            candidates.forEach { match ->
                val value = match?.groupValues?.getOrNull(1) ?: return@forEach
                val cents = BillParser.parseAmountCents(value) ?: return@forEach
                if (cents > 0L) return cents
            }
        }
        return null
    }

    private fun parseMerchant(lines: List<String>): String {
        lines.forEach { line ->
            if (line.contains("商户") || line.contains("商家")) {
                val value = line.substringAfter("：", line.substringAfter(":"))
                    .trim()
                    .trim('-', ' ')
                if (value.length >= 2) return value.take(80)
            }
        }
        val merchantWords = listOf("食堂", "档口", "超市", "餐厅", "咖啡", "便利店", "书店", "校园")
        lines.forEach { line ->
            if (merchantWords.any { line.contains(it) } &&
                !line.contains("金额") &&
                !line.contains("流水") &&
                !line.contains("时间")
            ) {
                return line.take(80)
            }
        }
        return "校园卡消费"
    }

    private fun parseTime(text: String, now: Long, zone: ZoneId): Long {
        FULL_TIME_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { value ->
            val normalized = value.replace("年", "-").replace("月", "-").replace("日", "")
                .replace("/", "-").replace("：", ":")
            BillParser.parseTime(normalized, zone)?.let { return it }
        }
        DATE_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { dateValue ->
            val timeValue = TIME_OF_DAY_REGEX.find(text)?.value ?: "00:00:00"
            val normalizedDate = dateValue
                .replace("年", "-").replace("月", "-").replace("日", "")
                .replace("/", "-")
            val normalizedTime = timeValue.replace("：", ":")
            runCatching {
                LocalDate.parse(normalizedDate)
                    .atTime(LocalTime.parse(normalizedTime))
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()?.let { return it }
        }
        SHORT_TIME_REGEX.find(text)?.groupValues?.getOrNull(1)?.let { value ->
            val year = LocalDate.now(zone).year
            runCatching {
                val cleaned = value.replace('/', '-').replace("：", ":")
                val parts = cleaned.split(' ')
                val dateParts = parts[0].split('-')
                val timeParts = parts[1].split(':')
                LocalDate.of(year, dateParts[0].toInt(), dateParts[1].toInt())
                    .atTime(
                        LocalTime.of(
                            timeParts[0].toInt(),
                            timeParts[1].toInt(),
                            timeParts.getOrNull(2)?.toIntOrNull() ?: 0
                        )
                    )
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()?.let { return it }
        }
        return now
    }

    fun formatTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        java.time.Instant.ofEpochMilli(epochMillis)
            .atZone(zone)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.getDefault()))
}
